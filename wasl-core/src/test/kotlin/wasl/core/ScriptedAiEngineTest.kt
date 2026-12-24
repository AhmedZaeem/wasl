@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class ScriptedAiEngineTest {
    private val write = NoteTool("write_note", Effect.WRITE)
    private val read = NoteTool("read_note", Effect.READ)
    private val approver = RecordingApprover()
    private val tools = ToolHost(listOf(read, write), GrantStore({ 0 }), MemoryReceiptStore(), approver)
    private val args = callOf("write_note").args

    private fun engine(vararg turns: List<ScriptStep>) = ScriptedAiEngine(tools, turns.toList(), wordDelayMs = 10)

    private fun request(turn: String = "t1") = TurnRequest(TurnId(turn), "s", emptyList(), "hi")

    private fun textOf(events: List<TurnEvent>) =
        events.filterIsInstance<TurnEvent.Text>().joinToString("") { it.delta }

    @Test
    fun text_streams_word_by_word() = runTest {
        val events = engine(listOf(ScriptStep.Say("one two three"))).ask(request()).toList()

        assertEquals(listOf("one ", "two ", "three"), events.filterIsInstance<TurnEvent.Text>().map { it.delta })
        assertEquals(TurnEvent.Done(listOf(ChatMessage.Assistant("one two three"))), events.last())
        assertEquals(30, currentTime)
    }

    @Test
    fun scripted_write_still_needs_card() = runTest {
        val events = engine(listOf(ScriptStep.Call("write_note", args))).ask(request()).toList()

        assertEquals(1, approver.cards.size)
        assertEquals(listOf("hello"), write.written)
        assertIs<TurnEvent.ToolStarted>(events[0])
        assertIs<ToolResult.Ok>(assertIs<TurnEvent.ToolFinished>(events[1]).result)
    }

    @Test
    fun declined_scripted_write_takes_the_other_path() = runTest {
        approver.answer = false
        val steps = listOf(
            ScriptStep.Call("write_note", args, ifDeclined = listOf(ScriptStep.Say("Another way?"))),
            ScriptStep.Say("Done."),
        )

        val events = engine(steps).ask(request()).toList()

        assertTrue(write.written.isEmpty())
        assertEquals("Another way?", textOf(events))
        assertTrue(events.none { it is TurnEvent.ToolStarted })
        assertEquals(ToolErrors.declined, assertIs<TurnEvent.ToolFinished>(events.first()).result)
    }

    @Test
    fun scripted_read_shows_no_card() = runTest {
        engine(listOf(ScriptStep.Call("read_note", args))).ask(request()).toList()

        assertTrue(approver.cards.isEmpty())
        assertEquals(1, read.written.size)
    }

    @Test
    fun waiting_takes_its_time() = runTest {
        engine(listOf(ScriptStep.Wait(500))).ask(request()).toList()

        assertEquals(500, currentTime)
    }

    @Test
    fun each_question_plays_the_next_turn_until_the_script_ends() = runTest {
        val engine = engine(listOf(ScriptStep.Say("first")), listOf(ScriptStep.Say("second")))

        assertEquals("first", textOf(engine.ask(request("t1")).toList()))
        assertEquals("second", textOf(engine.ask(request("t2")).toList()))
        assertEquals("script_ended", assertIs<TurnEvent.Failed>(engine.ask(request("t3")).toList().single()).code)
    }

    @Test
    fun done_carries_the_tool_calls_and_results() = runTest {
        val steps = listOf(ScriptStep.Say("Ok."), ScriptStep.Call("write_note", args), ScriptStep.Say("Saved."))

        val done = assertIs<TurnEvent.Done>(engine(steps).ask(request()).toList().last())

        assertEquals(
            listOf(
                ChatMessage.Assistant("Ok.", listOf(ModelToolCall("script_1", "write_note", args))),
                ChatMessage.Tool("script_1", "write_note", "\"wrote 1\""),
                ChatMessage.Assistant("Saved."),
            ),
            done.added,
        )
    }
}
