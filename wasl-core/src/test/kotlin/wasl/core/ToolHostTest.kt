package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

class ToolHostTest {
    private val read = NoteTool("read_note", Effect.READ)
    private val silent = NoteTool("silent_note", Effect.SILENT_WRITE)
    private val write = NoteTool("write_note", Effect.WRITE)
    private val approver = RecordingApprover()
    private val host = ToolHost(listOf(read, silent, write), GrantStore({ 0 }), MemoryReceiptStore(), approver)

    private fun assertError(code: String, result: ToolResult) =
        assertEquals(code, assertIs<ToolResult.Error>(result).code)

    @Test
    fun read_runs_without_grant() = runTest {
        assertEquals(ToolResult.Ok("\"wrote 1\""), host.call(callOf("read_note")))
        assertTrue(approver.cards.isEmpty())
    }

    @Test
    fun the_tools_can_change_between_calls() = runTest {
        var offered = listOf<NativeTool>(read)
        val changing = ToolHost(GrantStore({ 0 }), MemoryReceiptStore(), approver) { offered }
        assertEquals(listOf("read_note"), changing.specs().map { it.name })

        offered = listOf(write)

        assertEquals(listOf("write_note"), changing.specs().map { it.name })
        assertError("unknown_tool", changing.call(callOf("read_note")))
        assertTrue(changing.authorize(callOf("write_note")))
        assertIs<ToolResult.Ok>(changing.call(callOf("write_note")))
    }

    @Test
    fun write_without_grant_returns_not_approved_and_writes_nothing() = runTest {
        assertError("not_approved", host.call(callOf("write_note")))
        assertTrue(write.written.isEmpty())
    }

    @Test
    fun silent_write_without_grant_writes_nothing() = runTest {
        assertError("not_approved", host.call(callOf("silent_note")))
        assertTrue(silent.written.isEmpty())
    }

    @Test
    fun silent_write_runs_without_card() = runTest {
        val call = callOf("silent_note")

        assertTrue(host.authorize(call))
        assertIs<ToolResult.Ok>(host.call(call))

        assertEquals(listOf("hello"), silent.written)
        assertTrue(approver.cards.isEmpty())
    }

    @Test
    fun approved_write_shows_the_preview_and_runs() = runTest {
        val call = callOf("write_note")

        assertTrue(host.authorize(call))
        assertIs<ToolResult.Ok>(host.call(call))

        assertEquals("hello", approver.cards.single().rows.single().after)
        assertEquals(listOf("hello"), write.written)
    }

    @Test
    fun declined_write_gets_no_grant() = runTest {
        approver.answer = false
        val call = callOf("write_note")

        assertFalse(host.authorize(call))
        assertError("not_approved", host.call(call))
        assertTrue(write.written.isEmpty())
    }

    @Test
    fun approval_does_not_cover_other_args() = runTest {
        assertTrue(host.authorize(callOf("write_note", "small")))

        assertError("not_approved", host.call(callOf("write_note", "huge")))
        assertTrue(write.written.isEmpty())
    }

    @Test
    fun same_call_twice_writes_once() = runTest {
        val call = callOf("write_note")
        host.authorize(call)

        val first = host.call(call)
        val second = host.call(call)

        assertEquals(first, second)
        assertEquals(listOf("hello"), write.written)
    }

    @Test
    fun used_call_id_with_other_args_is_not_approved() = runTest {
        host.authorize(callOf("write_note", "first"))
        host.call(callOf("write_note", "first"))

        assertError("not_approved", host.call(callOf("write_note", "second")))
        assertEquals(listOf("first"), write.written)
    }

    @Test
    fun same_callId_in_two_turns_writes_twice() = runTest {
        for (turn in listOf("t1", "t2")) {
            val call = callOf("write_note", turn = turn)
            host.authorize(call)
            assertIs<ToolResult.Ok>(host.call(call))
        }

        assertEquals(2, write.written.size)
    }

    @Test
    fun refused_call_can_run_once_it_is_approved() = runTest {
        val call = callOf("write_note")
        assertError("not_approved", host.call(call))

        host.authorize(call)

        assertIs<ToolResult.Ok>(host.call(call))
    }

    @Test
    fun unknown_tool_returns_error() = runTest {
        val call = callOf("no_such_tool")

        assertTrue(host.authorize(call))
        assertError("unknown_tool", host.call(call))
        assertTrue(approver.cards.isEmpty())
    }

    @Test
    fun invalid_args_reach_model_as_error_not_decline() = runTest {
        val call = callOf("write_note", text = null)

        assertTrue(host.authorize(call))
        assertEquals(ToolResult.Error("invalid_input", "text is missing"), host.call(call))
        assertTrue(approver.cards.isEmpty())
        assertTrue(write.written.isEmpty())
    }

    @Test
    fun invalid_silent_write_reaches_model_as_error() = runTest {
        val call = callOf("silent_note", text = null)

        assertTrue(host.authorize(call))
        assertError("invalid_input", host.call(call))
    }

    @Test
    fun read_that_claims_changes_shows_generic_card() = runTest {
        approver.answer = false

        assertFalse(host.authorize(callOf("read_note")))
        assertEquals(
            ApprovalCard("Title of read_note", listOf(CardRow("text", null, "hello"))),
            approver.cards.single(),
        )
    }

    @Test
    fun crash_in_tool_becomes_error_without_its_details() = runTest {
        val broken = NoteTool("read_note", Effect.READ) { error("secret path") }
        val result = ToolHost(listOf(broken), GrantStore({ 0 }), MemoryReceiptStore(), approver).call(callOf("read_note"))

        assertError("tool_failed", result)
        assertFalse((result as ToolResult.Error).message.contains("secret"))
    }

    @Test
    fun cancellation_passes_through_a_tool() = runTest {
        val slow = NoteTool("read_note", Effect.READ) { awaitCancellation() }
        val host = ToolHost(listOf(slow), GrantStore({ 0 }), MemoryReceiptStore(), approver)

        assertFailsWith<TimeoutCancellationException> { withTimeout(10) { host.call(callOf("read_note")) } }
    }

    @Test
    fun timeout_inside_a_tool_is_a_tool_failure() = runTest {
        val slow = NoteTool("read_note", Effect.READ) { withTimeout(10) { awaitCancellation() } }
        val host = ToolHost(listOf(slow), GrantStore({ 0 }), MemoryReceiptStore(), approver)

        assertError("tool_failed", host.call(callOf("read_note")))
    }

    @Test
    fun revoked_turn_cannot_write() = runTest {
        val call = callOf("write_note")
        host.authorize(call)

        host.revoke(call.turnId)

        assertError("not_approved", host.call(call))
    }

    @Test
    fun two_tools_with_one_name_are_refused() {
        assertFailsWith<IllegalArgumentException> {
            ToolHost(listOf(read, read), GrantStore({ 0 }), MemoryReceiptStore(), approver)
        }
    }

    @Test
    fun call_with_card_runs_an_approved_write() = runTest {
        assertIs<ToolResult.Ok>(host.callWithCard(callOf("write_note")))
        assertEquals(1, approver.cards.size)
    }

    @Test
    fun call_with_card_returns_declined() = runTest {
        approver.answer = false

        assertError("declined", host.callWithCard(callOf("write_note")))
        assertTrue(write.written.isEmpty())
    }

    @Test
    fun call_with_card_reads_without_card() = runTest {
        assertIs<ToolResult.Ok>(host.callWithCard(callOf("read_note")))
        assertTrue(approver.cards.isEmpty())
    }

    @Test
    fun repeated_call_with_card_does_not_ask_again() = runTest {
        host.callWithCard(callOf("write_note"))
        host.callWithCard(callOf("write_note"))

        assertEquals(1, write.written.size)
        assertEquals(1, approver.cards.size)
    }
}
