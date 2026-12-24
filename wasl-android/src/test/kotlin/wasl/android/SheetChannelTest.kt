@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import wasl.core.ApprovalCard
import wasl.core.CardDesk
import wasl.core.CardRow
import wasl.core.Effect
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.SheetState
import wasl.core.ToolCall
import wasl.core.ToolHost
import wasl.core.ToolSpec
import wasl.core.TurnId

class SheetChannelTest {
    private class FakeBrowser : SheetBrowser {
        var isPresent = true
        var takesMessages = true
        var requests = 0
        var closes = 0
        val posted = mutableListOf<JsonObject>()

        override fun open(events: SheetEvents) = isPresent

        override fun requestChannel(): Boolean {
            requests++
            return true
        }

        override fun post(text: String): Boolean {
            posted += Json.parseToJsonElement(text).jsonObject
            return takesMessages
        }

        override fun close() {
            closes++
        }
    }

    private class NoteTool : NativeTool {
        val written = mutableListOf<JsonObject>()
        override val spec = ToolSpec("write_note", "Write", "Writes", JsonObject(emptyMap()), Effect.WRITE)

        override suspend fun preview(args: JsonObject) = ApprovalCard("Write", listOf(CardRow("Note", null, "x")))

        override suspend fun run(args: JsonObject): JsonElement {
            written += args
            return JsonPrimitive("wrote")
        }
    }

    private inner class Sheet(private val test: TestScope) {
        val browser = FakeBrowser()
        val desk = CardDesk()
        val note = NoteTool()
        val channel = SheetChannel(
            origin = ORIGIN,
            system = "You review code.",
            tools = ToolHost(listOf(note), GrantStore({ test.currentTime }), MemoryReceiptStore(), desk),
            desk = desk,
            browser = browser,
            scope = test.backgroundScope,
            now = { test.currentTime },
        )
        val state get() = channel.state.value
        val epoch get() = browser.posted.last { it.text("type") == "init" }.text("epoch").orEmpty()
        val replies get() = browser.posted.filter { it.text("type") == "reply" }

        fun shown() {
            channel.hostStarted()
            channel.open()
            channel.navigated(SheetEvent.STARTED)
            channel.navigated(SheetEvent.SHOWN)
            channel.laidOut(height = 1_600, hasRoom = true)
        }

        fun ready() {
            shown()
            channel.verified(true)
            channel.navigated(SheetEvent.FINISHED)
            channel.channelReady()
            send("""{"v":1,"type":"state","epoch":"$epoch","status":"connected","account":"openrouter"}""")
        }

        fun send(raw: String, from: String? = ORIGIN) {
            channel.message(raw, from)
            test.runCurrent()
        }

        fun callTool(epoch: String = this.epoch, from: String? = ORIGIN) = send(
            """{"v":1,"type":"toolCall","epoch":"$epoch","id":1,"turnId":"s1","callId":"c1",""" +
                """"name":"write_note","args":{}}""",
            from,
        )
    }

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull

    private fun JsonObject.errorCode() = get("error")?.jsonObject?.text("code")

    @Test
    fun the_channel_is_asked_for_once_the_site_is_verified_and_the_page_loaded() = runTest {
        for (verifiedFirst in listOf(true, false)) {
            val sheet = Sheet(this)
            sheet.shown()
            assertEquals(SheetState.Opening, sheet.state)

            if (verifiedFirst) sheet.channel.verified(true) else sheet.channel.navigated(SheetEvent.FINISHED)
            assertEquals(0, sheet.browser.requests)
            if (verifiedFirst) sheet.channel.navigated(SheetEvent.FINISHED) else sheet.channel.verified(true)

            assertEquals(1, sheet.browser.requests)
        }
    }

    @Test
    fun the_page_state_opens_the_sheet() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        assertEquals(SheetState.Open("openrouter", null), sheet.state)
        assertEquals("You review code.", sheet.browser.posted.first().text("system"))
    }

    @Test
    fun unlinked_site_never_gets_a_channel() = runTest {
        val sheet = Sheet(this)
        sheet.shown()
        sheet.channel.verified(false)
        sheet.channel.navigated(SheetEvent.FINISHED)
        sheet.channel.navigated(SheetEvent.STARTED)
        sheet.channel.navigated(SheetEvent.FINISHED)

        assertEquals(SheetState.Lost("site_not_linked"), sheet.state)
        assertEquals(0, sheet.browser.requests)
        assertTrue(sheet.browser.posted.isEmpty())
    }

    @Test
    fun sheet_navigated_away_loses_channel() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        val before = sheet.epoch

        sheet.channel.navigated(SheetEvent.STARTED)
        assertEquals(SheetState.Lost("channel_lost"), sheet.state)
        sheet.callTool(before)
        assertNull(sheet.desk.open.value)

        sheet.channel.navigated(SheetEvent.FINISHED)
        assertEquals(2, sheet.browser.requests)
        assertEquals(SheetState.Opening, sheet.state)
        sheet.channel.channelReady()
        sheet.callTool(before)
        assertNull(sheet.desk.open.value)
    }

    @Test
    fun forged_sheet_call_writes_nothing() = runTest {
        val sheet = Sheet(this)
        sheet.shown()
        sheet.callTool("guess")
        sheet.channel.verified(true)
        sheet.channel.navigated(SheetEvent.FINISHED)
        sheet.callTool("guess")
        sheet.channel.channelReady()
        sheet.callTool("guess")
        sheet.callTool(from = "https://other.example")

        assertNull(sheet.desk.open.value)
        assertTrue(sheet.note.written.isEmpty())
        assertTrue(sheet.replies.isEmpty())
    }

    @Test
    fun approved_sheet_call_runs_once_and_answers_the_page() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.callTool()

        sheet.desk.answer(assertNotNull(sheet.desk.open.value), approved = true)
        runCurrent()

        assertEquals(1, sheet.note.written.size)
        assertNull(sheet.replies.single().errorCode())
    }

    @Test
    fun declined_sheet_call_tells_model() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.callTool()

        sheet.desk.answer(assertNotNull(sheet.desk.open.value), approved = false)
        runCurrent()

        assertEquals("declined", sheet.replies.single().errorCode())
        assertTrue(sheet.note.written.isEmpty())
    }

    @Test
    fun card_hidden_counts_as_declined() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.callTool()

        sheet.channel.hostStopped()
        runCurrent()

        assertEquals("declined", sheet.replies.single().errorCode())
        assertTrue(sheet.note.written.isEmpty())
    }

    @Test
    fun a_card_that_opens_while_the_app_is_hidden_is_declined() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.channel.hostStopped()

        sheet.callTool()

        assertEquals("declined", sheet.replies.single().errorCode())
        assertNull(sheet.desk.open.value)
    }

    @Test
    fun a_card_of_the_app_itself_is_left_alone_while_the_sheet_is_closed() = runTest {
        val sheet = Sheet(this)
        sheet.channel.hostStarted()
        val call = ToolCall(TurnId("t1"), "c1", "write_note", JsonObject(emptyMap()))
        backgroundScope.launch { sheet.desk.ask(call, ApprovalCard("Own", emptyList())) }
        runCurrent()

        sheet.channel.hostStopped()
        runCurrent()

        assertNotNull(sheet.desk.open.value)
    }

    @Test
    fun unsupported_browser_is_reported() = runTest {
        val missing = Sheet(this)
        missing.browser.isPresent = false
        missing.channel.open()
        assertEquals(SheetState.Lost("browser_missing"), missing.state)

        val fullScreen = Sheet(this)
        fullScreen.shown()
        fullScreen.channel.laidOut(height = 2_900, hasRoom = false)
        fullScreen.channel.verified(true)
        fullScreen.channel.navigated(SheetEvent.FINISHED)
        assertEquals(SheetState.Lost("sheet_not_partial"), fullScreen.state)
        assertEquals(0, fullScreen.browser.requests)
    }

    @Test
    fun a_tab_that_hides_the_whole_app_is_not_partial() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.channel.hostStopped()
        advanceTimeBy(1_001)

        assertEquals(SheetState.Lost("sheet_not_partial"), sheet.state)
    }

    @Test
    fun a_rotation_keeps_the_sheet() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.channel.hostStopped()
        advanceTimeBy(500)
        sheet.channel.hostStarted()
        advanceTimeBy(5_000)

        assertEquals(SheetState.Open("openrouter", null), sheet.state)
    }

    @Test
    fun leaving_the_app_closes_the_sheet_and_coming_back_asks_for_a_channel() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.channel.hostStopped()
        sheet.channel.navigated(SheetEvent.HIDDEN)
        advanceTimeBy(60_000)
        assertEquals(SheetState.Closed, sheet.state)
        assertEquals(0, sheet.channel.coveredHeight.value)

        sheet.channel.hostStarted()
        sheet.channel.navigated(SheetEvent.SHOWN)

        assertEquals(SheetState.Opening, sheet.state)
        assertEquals(2, sheet.browser.requests)
        assertEquals(1_600, sheet.channel.coveredHeight.value)
    }

    @Test
    fun the_sheet_works_again_once_there_is_room_for_the_app() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.channel.laidOut(height = 1_188, hasRoom = false)
        assertEquals(SheetState.Lost("sheet_not_partial"), sheet.state)

        sheet.channel.laidOut(height = 1_600, hasRoom = true)

        assertEquals(SheetState.Opening, sheet.state)
        assertEquals(2, sheet.browser.requests)
    }

    @Test
    fun an_unlinked_site_stays_unlinked_after_a_rotation() = runTest {
        val sheet = Sheet(this)
        sheet.shown()
        sheet.channel.verified(false)

        sheet.channel.laidOut(height = 1_188, hasRoom = false)
        sheet.channel.laidOut(height = 1_600, hasRoom = true)

        assertEquals(SheetState.Lost("site_not_linked"), sheet.state)
    }

    @Test
    fun closing_the_tab_closes_the_sheet() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        assertEquals(1_600, sheet.channel.coveredHeight.value)

        sheet.channel.finished()

        assertEquals(SheetState.Closed, sheet.state)
        assertEquals(0, sheet.channel.coveredHeight.value)
        assertEquals(1, sheet.browser.closes)
    }

    @Test
    fun a_browser_that_stops_loses_the_channel() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.channel.disconnected()

        assertEquals(SheetState.Lost("channel_lost"), sheet.state)
    }

    @Test
    fun a_refused_message_loses_the_channel() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.callTool()
        sheet.browser.takesMessages = false

        sheet.desk.answer(checkNotNull(sheet.desk.open.value), approved = false)
        runCurrent()

        assertEquals(SheetState.Lost("channel_lost"), sheet.state)
    }

    @Test
    fun a_silent_browser_does_not_leave_the_sheet_opening() = runTest {
        val neverOpened = Sheet(this)
        neverOpened.channel.hostStarted()
        neverOpened.channel.open()
        advanceTimeBy(10_001)
        assertEquals(SheetState.Lost("channel_lost"), neverOpened.state)

        val neverReady = Sheet(this)
        neverReady.shown()
        neverReady.channel.verified(true)
        neverReady.channel.navigated(SheetEvent.FINISHED)
        advanceTimeBy(10_001)
        assertEquals(SheetState.Lost("channel_lost"), neverReady.state)
    }

    @Test
    fun a_page_that_does_not_load_is_reported() = runTest {
        val sheet = Sheet(this)
        sheet.shown()
        sheet.channel.verified(true)

        sheet.channel.navigated(SheetEvent.FAILED)

        assertEquals(SheetState.Lost("page_failed"), sheet.state)
    }

    @Test
    fun a_repeated_verification_keeps_the_open_channel() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.channel.verified(true)

        assertEquals(1, sheet.browser.requests)
        assertEquals(SheetState.Open("openrouter", null), sheet.state)
    }

    @Test
    fun a_channel_that_is_not_usable_yet_waits_for_the_next_one() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        sheet.channel.navigated(SheetEvent.STARTED)
        sheet.channel.navigated(SheetEvent.FINISHED)

        sheet.browser.takesMessages = false
        sheet.channel.channelReady()
        assertEquals(SheetState.Opening, sheet.state)

        sheet.browser.takesMessages = true
        sheet.channel.channelReady()
        sheet.send("""{"v":1,"type":"state","epoch":"${sheet.epoch}","status":"noWallet"}""")
        assertEquals(SheetState.Open(null, null), sheet.state)
    }

    @Test
    fun a_channel_that_never_becomes_usable_is_lost() = runTest {
        val sheet = Sheet(this)
        sheet.shown()
        sheet.channel.verified(true)
        sheet.channel.navigated(SheetEvent.FINISHED)
        sheet.browser.takesMessages = false

        sheet.channel.channelReady()
        advanceTimeBy(10_001)

        assertEquals(SheetState.Lost("channel_lost"), sheet.state)
    }

    @Test
    fun a_second_port_gets_its_own_init() = runTest {
        val sheet = Sheet(this)
        sheet.ready()
        val first = sheet.epoch

        sheet.channel.channelReady()

        assertEquals(false, first == sheet.epoch)
        assertEquals(2, sheet.browser.posted.count { it.text("type") == "init" })
    }

    @Test
    fun an_origin_with_a_closing_slash_is_the_same_site() = runTest {
        val sheet = Sheet(this)
        sheet.ready()

        sheet.send("""{"v":1,"type":"state","epoch":"${sheet.epoch}","status":"noWallet"}""", from = "$ORIGIN/")

        assertEquals(SheetState.Open(null, null), sheet.state)
    }
}
