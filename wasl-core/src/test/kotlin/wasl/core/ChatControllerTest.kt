@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

private class ManualEngine : AiEngine {
    var events = Channel<TurnEvent>(Channel.UNLIMITED)
    val asked = mutableListOf<TurnRequest>()
    var stops = 0

    override val state = MutableStateFlow<EngineState>(EngineState.Ready("Test", "model"))

    override fun ask(request: TurnRequest): Flow<TurnEvent> {
        asked += request
        events = Channel(Channel.UNLIMITED)
        return events.consumeAsFlow().onCompletion { cause -> if (cause != null) stops++ }
    }

    override suspend fun signIn(account: String) = Unit
    override suspend fun cancelSignIn() = Unit
    override suspend fun signOut() = Unit
}

class ChatControllerTest {
    private val engine = ManualEngine()
    private val request = TurnRequest(TurnId("t1"), "system", emptyList(), "hi")

    private fun TestScope.controller() = ChatController(engine, backgroundScope)

    private fun TestScope.emit(vararg events: TurnEvent) {
        events.forEach { engine.events.trySend(it) }
        runCurrent()
    }

    private fun TestScope.start(controller: ChatController) {
        controller.send(request)
        runCurrent()
    }

    @Test
    fun text_deltas_join_in_order() = runTest {
        val controller = controller()
        start(controller)

        emit(TurnEvent.Text("one "), TurnEvent.Text("two "), TurnEvent.Text("three"))

        assertEquals(
            listOf(ChatItem.User("hi"), ChatItem.Assistant("one two three")),
            controller.ui.value.items,
        )
        assertTrue(controller.ui.value.isAnswering)
    }

    @Test
    fun tool_result_lands_on_its_call_and_text_after_it_is_a_new_item() = runTest {
        val controller = controller()
        val call = callOf("read_note")
        start(controller)

        emit(TurnEvent.Text("a"), TurnEvent.ToolStarted(call))
        assertEquals(ChatItem.Tool(call, null), controller.ui.value.items.last())
        emit(TurnEvent.ToolFinished(call, ToolResult.Ok("1")), TurnEvent.Text("b"))

        assertEquals(
            listOf(
                ChatItem.User("hi"),
                ChatItem.Assistant("a"),
                ChatItem.Tool(call, ToolResult.Ok("1")),
                ChatItem.Assistant("b"),
            ),
            controller.ui.value.items,
        )
    }

    @Test
    fun finished_turn_joins_the_transcript() = runTest {
        val controller = controller()
        start(controller)

        emit(TurnEvent.Text("yes"), TurnEvent.Done(listOf(ChatMessage.Assistant("yes"))))

        assertFalse(controller.ui.value.isAnswering)
        assertEquals(
            listOf(ChatMessage.User("hi"), ChatMessage.Assistant("yes")),
            controller.ui.value.transcript,
        )
    }

    @Test
    fun stop_cancels_flow_and_closes_card() = runTest {
        val controller = controller()
        start(controller)
        val card = ApprovalCard("Write", emptyList())
        val asking = CompletableDeferred<Boolean>()
        backgroundScope.launch { asking.complete(controller.ask(callOf("write_note"), card)) }
        runCurrent()
        assertNotNull(controller.ui.value.card)

        controller.stop()
        runCurrent()

        assertEquals(1, engine.stops)
        assertNull(controller.ui.value.card)
        assertFalse(controller.ui.value.isAnswering)
        assertFalse(asking.await())
    }

    @Test
    fun card_answer_resumes_ask() = runTest {
        val controller = controller()
        val asking = CompletableDeferred<Boolean>()
        backgroundScope.launch { asking.complete(controller.ask(callOf("write_note"), ApprovalCard("W", emptyList()))) }
        runCurrent()

        controller.answerCard(assertNotNull(controller.ui.value.card), approved = true)

        assertTrue(asking.await())
        runCurrent()
        assertNull(controller.ui.value.card)
    }

    @Test
    fun engine_restart_fails_open_turn() = runTest {
        val controller = controller()
        start(controller)

        emit(TurnEvent.Text("half"), TurnEvent.Failed("engine_restarted", "The engine restarted"))

        val ui = controller.ui.value
        assertEquals("engine_restarted", ui.failure?.code)
        assertFalse(ui.isAnswering)
        assertEquals(ChatItem.Assistant("half"), ui.items.last())
        assertTrue(ui.transcript.isEmpty())
    }

    @Test
    fun answer_that_ends_without_done_is_interrupted() = runTest {
        val controller = controller()
        start(controller)

        engine.events.close()
        runCurrent()

        assertEquals("answer_interrupted", controller.ui.value.failure?.code)
    }

    @Test
    fun second_send_during_an_answer_is_ignored() = runTest {
        val controller = controller()
        start(controller)

        controller.send(request.copy(turnId = TurnId("t2")))
        runCurrent()

        assertEquals(1, engine.asked.size)
        assertEquals(1, controller.ui.value.items.size)
    }

    @Test
    fun next_send_clears_the_failure() = runTest {
        val controller = controller()
        start(controller)
        emit(TurnEvent.Failed("provider_down", "down"))

        start(controller)

        assertNull(controller.ui.value.failure)
        assertIs<ChatItem.User>(controller.ui.value.items.last())
    }

    @Test
    fun retry_drops_the_broken_answer_and_shows_the_question_once() = runTest {
        val controller = controller()
        start(controller)
        emit(TurnEvent.Text("half an ans"), TurnEvent.Failed("answer_interrupted", "cut"))

        controller.retry(request)
        runCurrent()
        emit(TurnEvent.Text("whole"), TurnEvent.Done(listOf(ChatMessage.Assistant("whole"))))

        assertEquals(listOf(ChatItem.User("hi"), ChatItem.Assistant("whole")), controller.ui.value.items)
        assertNull(controller.ui.value.failure)
        assertEquals(2, controller.ui.value.transcript.size)
    }

    @Test
    fun late_end_of_a_finished_turn_leaves_the_next_one_alone() = runTest {
        val controller = controller()
        start(controller)
        emit(TurnEvent.Done(emptyList()))
        val finished = engine.events
        start(controller)

        finished.close()
        runCurrent()

        assertTrue(controller.ui.value.isAnswering)
        assertNull(controller.ui.value.failure)
    }

    @Test
    fun a_declined_call_keeps_the_text_around_it_apart() = runTest {
        val controller = controller()
        val call = ToolCall(TurnId("t1"), "c1", "write", JsonObject(emptyMap()))
        start(controller)

        emit(TurnEvent.Text("One."), TurnEvent.ToolFinished(call, ToolErrors.declined), TurnEvent.Text("Two."))

        assertEquals(
            listOf(
                ChatItem.User("hi"),
                ChatItem.Assistant("One."),
                ChatItem.Tool(call, ToolErrors.declined),
                ChatItem.Assistant("Two."),
            ),
            controller.ui.value.items,
        )
    }

    @Test
    fun an_earlier_chat_is_shown_without_its_tool_messages() = runTest {
        val history = listOf(
            ChatMessage.User("first"),
            ChatMessage.Assistant("", listOf(ModelToolCall("c1", "read", JsonObject(emptyMap())))),
            ChatMessage.Tool("c1", "read", "{}"),
            ChatMessage.Assistant("answer"),
        )

        val controller = ChatController(engine, backgroundScope, history = history)

        assertEquals(listOf(ChatItem.User("first"), ChatItem.Assistant("answer")), controller.ui.value.items)
        assertEquals(history, controller.ui.value.transcript)
    }
}
