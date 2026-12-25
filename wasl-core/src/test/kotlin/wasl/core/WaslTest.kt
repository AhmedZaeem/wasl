@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.put

class WaslTest {
    private class FakeLink(private val tools: ToolHost) : WaslLink {
        val state = MutableStateFlow<EngineState>(EngineState.Loading)
        val asked = mutableListOf<TurnRequest>()
        val offered = mutableListOf<List<String>>()
        var answer: suspend (TurnRequest) -> List<TurnEvent> = { done("Hello") }
        var opens = 0
        var appShown = 0
        var signOuts = 0
        var isClosed = false
        override var isAvailable = true

        override val engine = object : AiEngine {
            override val state = this@FakeLink.state

            override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
                asked += request
                offered += tools.specs().map { it.name }
                answer(request).forEach { emit(it) }
            }

            override suspend fun signIn(account: String) = Unit
            override suspend fun cancelSignIn() = Unit
            override suspend fun signOut() {
                signOuts++
            }
        }

        fun done(text: String) = listOf(TurnEvent.Text(text), TurnEvent.Done(listOf(ChatMessage.Assistant(text))))

        override fun open() {
            opens++
        }

        override fun showApp() {
            appShown++
        }

        override fun close() {
            isClosed = true
        }
    }

    private class FakeStore(var saved: List<ChatMessage> = emptyList(), private val fails: Boolean = false) : ChatStore {
        override suspend fun load(): List<ChatMessage> = if (fails) error("no disk") else saved

        override suspend fun save(messages: List<ChatMessage>) {
            if (fails) error("no disk")
            saved = messages
        }
    }

    private lateinit var link: FakeLink

    private fun TestScope.wasl(configure: WaslBuilder.() -> Unit = {}): Wasl =
        Wasl(backgroundScope, configure) { FakeLink(it.tools).also { made -> link = made } }.also { runCurrent() }

    private fun TestScope.ready(state: EngineState = EngineState.Ready("ChatGPT", "gpt")) {
        link.state.value = state
        runCurrent()
    }

    private fun TestScope.send(wasl: Wasl, text: String) {
        wasl.send(text)
        runCurrent()
    }

    private fun talk(count: Int) =
        (1..count).flatMap { listOf(ChatMessage.User("q$it"), ChatMessage.Assistant("a$it")) }

    @Test
    fun the_connection_goes_from_off_to_connected_and_back() = runTest {
        val wasl = wasl()
        assertEquals(WaslConnection.Off, wasl.connection.value)

        wasl.connect()
        runCurrent()
        assertEquals(WaslConnection.Connecting, wasl.connection.value)
        assertEquals(1, link.opens)

        ready()
        assertEquals(WaslConnection.Connected("ChatGPT", "gpt"), wasl.connection.value)
        assertEquals(1, link.appShown)

        wasl.disconnect()
        runCurrent()
        assertEquals(WaslConnection.Off, wasl.connection.value)
        assertEquals(1, link.signOuts)
    }

    @Test
    fun failures_carry_their_code() = runTest {
        val wasl = wasl()
        wasl.connect()

        ready(EngineState.Broken("tab_closed"))
        assertEquals(WaslConnection.Failed("tab_closed"), wasl.connection.value)

        ready(EngineState.NeedsAccount("sign_in_failed"))
        assertEquals(WaslConnection.Failed("sign_in_failed"), wasl.connection.value)

        ready(EngineState.NeedsAccount())
        assertEquals(WaslConnection.Connecting, wasl.connection.value)
    }

    @Test
    fun without_the_wallet_nothing_opens_until_it_is_installed() = runTest {
        val wasl = wasl()
        link.isAvailable = false

        wasl.connect()
        runCurrent()
        assertEquals(WaslConnection.Unavailable, wasl.connection.value)
        assertEquals(0, link.opens)

        link.isAvailable = true
        wasl.refresh()
        runCurrent()
        assertEquals(WaslConnection.Off, wasl.connection.value)
    }

    @Test
    fun a_question_carries_the_instructions_and_the_last_questions() = runTest {
        val wasl = wasl {
            instructions = "Be brief."
            sentQuestions = 2
            store = FakeStore(talk(3))
        }

        send(wasl, "  q4 ")

        val request = link.asked.single()
        assertEquals("Be brief.", request.system)
        assertEquals("q4", request.userText)
        assertEquals(talk(3).drop(2), request.history)
        assertEquals("Hello", assertIs<ChatItem.Assistant>(wasl.chat.value.items.last()).text)
    }

    @Test
    fun instructions_can_be_written_for_each_question() = runTest {
        var day = 1
        val wasl = wasl { instructions { "Day ${day++}" } }

        send(wasl, "a")
        send(wasl, "b")

        assertEquals(listOf("Day 1", "Day 2"), link.asked.map { it.system })
        assertTrue(link.asked[0].turnId != link.asked[1].turnId)
    }

    @Test
    fun blank_text_and_a_second_question_are_ignored() = runTest {
        val wasl = wasl()
        link.answer = { awaitCancellation() }

        send(wasl, " ")
        assertEquals(0, link.asked.size)
        send(wasl, "one")
        send(wasl, "two")
        assertEquals(listOf("one"), link.asked.map { it.userText })

        wasl.stop()
        link.answer = { link.done("ok") }
        send(wasl, "three")
        assertEquals(listOf("one", "three"), link.asked.map { it.userText })
    }

    @Test
    fun retry_asks_the_same_question_once_more() = runTest {
        val wasl = wasl()
        link.answer = { listOf(TurnEvent.Failed("provider_down", "down")) }
        send(wasl, "one")
        assertEquals("provider_down", wasl.chat.value.failure?.code)

        link.answer = { link.done("ok") }
        wasl.retry()
        runCurrent()

        assertEquals(listOf(ChatItem.User("one"), ChatItem.Assistant("ok")), wasl.chat.value.items)
        assertNull(wasl.chat.value.failure)
    }

    @Test
    fun the_chat_is_saved_and_cleared() = runTest {
        val store = FakeStore(talk(1))
        val wasl = wasl {
            this.store = store
            keptQuestions = 2
        }
        assertEquals(2, wasl.chat.value.items.size)

        send(wasl, "q2")
        send(wasl, "q3")
        assertEquals(listOf("q2", "q3"), store.saved.filterIsInstance<ChatMessage.User>().map { it.content })

        wasl.clear()
        runCurrent()
        assertEquals(emptyList(), store.saved)
        assertEquals(ChatUi(), wasl.chat.value)
    }

    @Test
    fun a_store_that_fails_is_reported_and_the_chat_goes_on() = runTest {
        val errors = mutableListOf<String?>()
        val wasl = wasl {
            store = FakeStore(fails = true)
            onStoreError = { errors += it.message }
        }

        send(wasl, "hi")

        assertEquals(listOf<String?>("no disk", "no disk"), errors)
        assertEquals(2, wasl.chat.value.items.size)
    }

    @Test
    fun fixed_and_changing_tools_are_offered_together() = runTest {
        var extra = listOf(tool("b", "b") { run { } })
        val wasl = wasl {
            tool("a", "a") { run { } }
            tools { extra }
        }

        send(wasl, "one")
        extra = emptyList()
        send(wasl, "two")

        assertEquals(listOf(listOf("a", "b"), listOf("a")), link.offered)
    }

    @Test
    fun two_tools_with_one_name_fail_at_once() = runTest {
        assertFailsWith<IllegalArgumentException> {
            wasl {
                tool("a", "a") { run { } }
                tool("a", "a") { run { } }
            }
        }
    }

    @Test
    fun one_answer_without_the_chat() = runTest {
        val wasl = wasl { tool("a", "a") { run { } } }
        link.answer = { listOf(TurnEvent.Text("Sho"), TurnEvent.Text("rt"), TurnEvent.Done(emptyList())) }

        assertEquals("Short", wasl.ask("Summarize this", "One line."))

        assertEquals("One line.", link.asked.single().system)
        assertEquals(listOf(emptyList()), link.offered)
        assertEquals(ChatUi(), wasl.chat.value)
    }

    @Test
    fun one_answer_throws_what_went_wrong() = runTest {
        val wasl = wasl()
        link.answer = { listOf(TurnEvent.Failed("account_limit", "limit")) }
        assertEquals("account_limit", assertFailsWith<WaslException> { wasl.ask("a") }.code)

        link.answer = { emptyList() }
        assertEquals("answer_interrupted", assertFailsWith<WaslException> { wasl.ask("a") }.code)

        link.answer = { awaitCancellation() }
        send(wasl, "chat")
        assertEquals("busy", assertFailsWith<WaslException> { wasl.ask("a") }.code)
    }

    @Test
    fun a_chat_question_waits_for_a_single_answer_and_gets_the_tools() = runTest {
        val wasl = wasl { tool("a", "a") { run { } } }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        link.answer = {
            if (it.userText == "single") gate.await()
            link.done("ok")
        }
        val single = async { wasl.ask("single") }
        runCurrent()

        send(wasl, "chat")
        assertEquals(1, link.asked.size)
        gate.complete(Unit)
        runCurrent()

        assertEquals("ok", single.await())
        assertEquals(listOf(emptyList(), listOf("a")), link.offered)
    }

    @Test
    fun the_demo_runs_tools_and_waits_for_the_card() = runTest {
        var runs = 0
        val wasl = Wasl.demo(
            backgroundScope,
            demoScript {
                answer {
                    say("On it.")
                    call("save", args { put("text", "milk") }, ifDeclined = { say("Kept.") })
                    say("Saved.")
                }
                answer("Bye.")
            },
        ) {
            tool("save", "Saves a note.") {
                title = "Save a note"
                val text = text("text", "The note")
                run { args -> args[text].also { runs++ } }
            }
        }
        testScheduler.advanceTimeBy(1_000)
        assertIs<WaslConnection.Connected>(wasl.connection.value)

        wasl.send("save milk")
        testScheduler.advanceTimeBy(1_000)
        val card = assertNotNull(wasl.chat.value.card)
        assertEquals("Save a note", wasl.titleOf(card.call))
        assertEquals(0, runs)
        wasl.answerCard(card, approved = true)
        testScheduler.advanceTimeBy(1_000)

        assertEquals(1, runs)
        assertEquals("Saved.", assertIs<ChatItem.Assistant>(wasl.chat.value.items.last()).text)
        assertFalse(wasl.chat.value.isAnswering)
    }

    @Test
    fun closing_ends_the_link_and_the_answer() = runTest {
        val wasl = wasl()
        link.answer = { awaitCancellation() }
        send(wasl, "one")

        wasl.close()
        runCurrent()

        assertTrue(link.isClosed)
        assertFalse(wasl.chat.value.isAnswering)
    }
}
