@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SheetSessionTest {
    private inner class Sheet(private val test: TestScope) {
        val posted = mutableListOf<JsonObject>()
        val desk = CardDesk()
        val write = NoteTool("write_note", Effect.WRITE)
        private var epochs = 0
        val session = SheetSession(
            system = "You narrate.",
            tools = ToolHost(listOf(write), GrantStore({ test.currentTime }), MemoryReceiptStore(), desk),
            scope = test.backgroundScope,
            post = { posted += Json.parseToJsonElement(it).jsonObject },
            now = { test.currentTime },
            newEpoch = { "e${++epochs}" },
        )
        val epoch get() = "e$epochs"

        fun open() {
            session.opening()
            session.channelReady()
            send(PageMessage.State(epoch, "connected", account = "openrouter"))
        }

        fun send(message: PageMessage) {
            session.receive(message.toWire())
            test.runCurrent()
        }

        fun toolCall(id: Long, call: ToolCall, epoch: String = this.epoch) =
            send(PageMessage.ToolRequest(epoch, id, call.turnId, call.callId, call.name, call.args))

        fun answer(approved: Boolean) {
            desk.answer(assertNotNull(desk.open.value), approved)
            test.runCurrent()
        }

        fun replies() = posted.filter { it["type"]?.jsonPrimitive?.content == "reply" }
        fun lastError() = replies().last()["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
    }

    private val call = callOf("write_note", turn = "s1")

    @Test
    fun channel_starts_with_init_holding_the_system_and_tools() = runTest {
        val sheet = Sheet(this)
        sheet.session.opening()
        assertEquals(SheetState.Opening, sheet.session.state.value)

        sheet.session.channelReady()

        val init = sheet.posted.single()
        assertEquals("init", init["type"]?.jsonPrimitive?.content)
        assertEquals("You narrate.", init["system"]?.jsonPrimitive?.content)
        assertEquals(1, init["tools"]?.jsonArray?.size)
    }

    @Test
    fun page_state_opens_the_sheet() = runTest {
        val sheet = Sheet(this)
        sheet.open()
        assertEquals(SheetState.Open("openrouter", null), sheet.session.state.value)

        sheet.send(PageMessage.State(sheet.epoch, "connected", walletHost = "local"))

        assertEquals(SheetState.Open(null, "local"), sheet.session.state.value)
    }

    @Test
    fun silent_page_loses_the_channel_after_10_seconds() = runTest {
        val sheet = Sheet(this)
        sheet.session.opening()
        sheet.session.channelReady()

        advanceTimeBy(10_001)

        assertEquals(SheetState.Lost("channel_lost"), sheet.session.state.value)
    }

    @Test
    fun approved_sheet_call_runs_and_replies() = runTest {
        val sheet = Sheet(this)
        sheet.open()

        sheet.toolCall(1, call)
        sheet.answer(approved = true)

        assertEquals("\"wrote 1\"", sheet.replies().single()["value"]?.jsonPrimitive?.content)
    }

    @Test
    fun forged_sheet_call_writes_nothing() = runTest {
        val sheet = Sheet(this)
        sheet.open()

        sheet.toolCall(1, call)

        assertNotNull(sheet.desk.open.value)
        assertTrue(sheet.write.written.isEmpty())
        assertTrue(sheet.replies().isEmpty())
    }

    @Test
    fun declined_sheet_call_tells_model() = runTest {
        val sheet = Sheet(this)
        sheet.open()

        sheet.toolCall(1, call)
        sheet.answer(approved = false)

        assertEquals("declined", sheet.lastError())
        assertTrue(sheet.write.written.isEmpty())
    }

    @Test
    fun card_hidden_counts_as_declined() = runTest {
        val sheet = Sheet(this)
        sheet.open()
        sheet.toolCall(1, call)

        sheet.desk.dismiss()
        runCurrent()

        assertEquals("declined", sheet.lastError())
    }

    @Test
    fun sheet_navigated_away_loses_channel() = runTest {
        val sheet = Sheet(this)
        sheet.open()
        val old = sheet.epoch
        sheet.toolCall(1, call)

        sheet.session.lost("channel_lost")
        runCurrent()
        assertNull(sheet.desk.open.value)
        sheet.toolCall(2, call, epoch = old)

        assertEquals(SheetState.Lost("channel_lost"), sheet.session.state.value)
        assertNull(sheet.desk.open.value)
        assertTrue(sheet.replies().isEmpty())
    }

    @Test
    fun page_that_stops_a_call_closes_its_card() = runTest {
        val sheet = Sheet(this)
        sheet.open()
        sheet.toolCall(1, call)

        sheet.send(PageMessage.Cancel(sheet.epoch, 1))

        assertNull(sheet.desk.open.value)
        assertTrue(sheet.write.written.isEmpty())
    }

    @Test
    fun reused_ids_after_a_reload_are_a_new_call() = runTest {
        val sheet = Sheet(this)
        repeat(2) {
            sheet.open()
            sheet.toolCall(1, call)
            sheet.answer(approved = true)
        }

        assertEquals(2, sheet.write.written.size)
    }

    @Test
    fun five_bad_messages_lose_the_channel() = runTest {
        val sheet = Sheet(this)
        sheet.open()

        repeat(5) { sheet.session.receive("junk") }

        assertEquals(SheetState.Lost("bad_message"), sheet.session.state.value)
    }

    @Test
    fun closing_ends_the_open_call() = runTest {
        val sheet = Sheet(this)
        sheet.open()
        sheet.toolCall(1, call)

        sheet.session.closed()
        runCurrent()

        assertEquals(SheetState.Closed, sheet.session.state.value)
        assertNull(sheet.desk.open.value)
    }
}
