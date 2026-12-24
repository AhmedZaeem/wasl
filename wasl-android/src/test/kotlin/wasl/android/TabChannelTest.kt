@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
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
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ToolHost
import wasl.core.ToolSpec
import wasl.core.TurnEvent
import wasl.core.TurnId
import wasl.core.TurnRequest

class TabChannelTest {
    private class FakeBrowser : SheetBrowser {
        var isPresent = true
        var takesMessages = true
        var opens = 0
        var requests = 0
        var closes = 0
        val posted = mutableListOf<JsonObject>()

        override fun open(events: SheetEvents): Boolean {
            opens++
            return isPresent
        }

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
        var runs = 0
        override val spec = ToolSpec("write_note", "Write", "Writes", JsonObject(emptyMap()), Effect.WRITE)

        override suspend fun preview(args: JsonObject) = ApprovalCard("Write", listOf(CardRow("Note", null, "x")))

        override suspend fun run(args: JsonObject): JsonElement = JsonPrimitive("wrote ${++runs}")
    }

    private inner class Tab(private val test: TestScope) {
        val browser = FakeBrowser()
        val desk = CardDesk()
        val note = NoteTool()
        val events = mutableListOf<TurnEvent>()
        val channel = TabChannel(
            origin = ORIGIN,
            config = EngineConfig("free/model"),
            tools = ToolHost(listOf(note), GrantStore({ test.currentTime }), MemoryReceiptStore(), desk),
            browser = browser,
            scope = test.backgroundScope,
            now = { test.currentTime },
            onRejected = {},
        )
        val state get() = channel.engine.state.value
        val epoch get() = browser.posted.last { it.text("type") == "init" }.text("epoch").orEmpty()

        fun loaded() {
            channel.open()
            channel.navigated(SheetEvent.STARTED)
            channel.navigated(SheetEvent.SHOWN)
            channel.verified(true)
            channel.navigated(SheetEvent.FINISHED)
        }

        fun greeted() {
            channel.channelReady()
            send("""{"v":1,"type":"ready","sdk":"0.1.26","webview":"159"}""")
        }

        fun connected() {
            loaded()
            greeted()
            say("state", """"status":"connected","provider":"TensorPass","account":"wallet"""")
        }

        fun say(type: String, fields: String) = send("""{"v":1,"type":"$type","epoch":"$epoch",$fields}""")

        fun send(raw: String, from: String? = ORIGIN) {
            channel.message(raw, from)
            test.runCurrent()
        }

        fun ask() {
            test.backgroundScope.launch {
                channel.engine.ask(TurnRequest(TurnId("t1"), "", emptyList(), "Hi")).toList(events)
            }
            test.runCurrent()
        }
    }

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull

    @Test
    fun the_channel_waits_for_the_verified_site_and_the_loaded_page() = runTest {
        for (verifiedFirst in listOf(true, false)) {
            val tab = Tab(this)
            tab.channel.open()

            if (verifiedFirst) tab.channel.verified(true) else tab.channel.navigated(SheetEvent.FINISHED)
            assertEquals(0, tab.browser.requests)
            if (verifiedFirst) tab.channel.navigated(SheetEvent.FINISHED) else tab.channel.verified(true)

            assertEquals(1, tab.browser.requests)
        }
    }

    @Test
    fun the_page_greets_and_the_engine_becomes_ready() = runTest {
        val tab = Tab(this)

        tab.connected()

        assertEquals(EngineState.Ready("TensorPass", null), tab.state)
    }

    @Test
    fun an_answer_keeps_arriving_while_the_tab_is_hidden() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.ask()

        tab.channel.navigated(SheetEvent.HIDDEN)
        advanceTimeBy(60_000)
        tab.say("delta", """"turnId":"t1","seq":0,"text":"Hello"""")

        assertEquals(false, tab.channel.isVisible.value)
        assertEquals(listOf<TurnEvent>(TurnEvent.Text("Hello")), tab.events)
        assertIs<EngineState.Ready>(tab.state)
    }

    @Test
    fun a_write_runs_only_after_the_card_is_approved_in_the_app() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.ask()
        val call = """"turnId":"t1","callId":"c1","name":"write_note","args":{}"""

        tab.say("toolCall", """"id":1,$call""")
        assertEquals(0, tab.note.runs)
        assertEquals("not_approved", tab.browser.posted.last()["error"]?.jsonObject?.text("code"))

        tab.say("approvalAsk", """"id":2,"turnId":"t1","callId":"c2","name":"write_note","args":{}""")
        tab.desk.answer(checkNotNull(tab.desk.open.value), approved = true)
        runCurrent()
        tab.say("toolCall", """"id":3,"turnId":"t1","callId":"c2","name":"write_note","args":{}""")
        assertEquals(1, tab.note.runs)
    }

    @Test
    fun a_message_from_another_origin_is_dropped() = runTest {
        val tab = Tab(this)
        tab.loaded()
        tab.channel.channelReady()

        tab.send("""{"v":1,"type":"ready","sdk":"0.1.26","webview":"159"}""", from = "https://other.example")

        assertEquals(0, tab.browser.posted.size)
    }

    @Test
    fun a_reload_connects_again_and_fails_the_running_answer() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.ask()
        val before = tab.epoch

        tab.channel.navigated(SheetEvent.STARTED)
        tab.channel.navigated(SheetEvent.FINISHED)
        tab.greeted()

        assertEquals(2, tab.browser.requests)
        assertEquals("engine_restarted", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(false, before == tab.epoch)
    }

    @Test
    fun leaving_for_the_wallet_keeps_the_page() = runTest {
        val tab = Tab(this)
        tab.connected()

        tab.channel.navigated(SheetEvent.STARTED)
        tab.channel.navigated(SheetEvent.HIDDEN)
        advanceTimeBy(60_000)

        assertIs<EngineState.Ready>(tab.state)
    }

    @Test
    fun each_problem_ends_the_answer_with_its_code_and_opens_no_tab() = runTest {
        val problems = mapOf<String, (TabChannel) -> Unit>(
            "site_not_linked" to { it.verified(false) },
            "page_failed" to { it.navigated(SheetEvent.FAILED) },
            "channel_lost" to { it.disconnected() },
            "browser_missing" to { it.refused() },
            "tab_closed" to { it.finished() },
        )
        for ((code, cause) in problems) {
            val tab = Tab(this)
            tab.connected()
            tab.ask()

            cause(tab.channel)
            runCurrent()

            assertEquals(EngineState.Broken(code), tab.state)
            assertEquals(code, assertIs<TurnEvent.Failed>(tab.events.single()).code)
            assertEquals(1, tab.browser.opens)
        }
    }

    @Test
    fun a_message_the_browser_refuses_ends_the_answer() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.browser.takesMessages = false

        tab.ask()

        assertEquals("channel_lost", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(EngineState.Broken("channel_lost"), tab.state)
    }

    @Test
    fun an_unlinked_site_gets_no_channel_even_after_a_reload() = runTest {
        val tab = Tab(this)
        tab.channel.open()
        tab.channel.verified(false)

        tab.channel.navigated(SheetEvent.FINISHED)

        assertEquals(0, tab.browser.requests)
        assertEquals(EngineState.Broken("site_not_linked"), tab.state)
    }

    @Test
    fun a_missing_browser_is_said_and_the_next_open_starts_clean() = runTest {
        val tab = Tab(this)
        tab.browser.isPresent = false
        tab.channel.open()
        assertEquals(EngineState.Broken("browser_missing"), tab.state)

        tab.browser.isPresent = true
        tab.connected()

        assertIs<EngineState.Ready>(tab.state)
    }

    @Test
    fun a_repeated_verification_keeps_the_open_channel() = runTest {
        val tab = Tab(this)
        tab.connected()

        tab.channel.verified(true)

        assertEquals(1, tab.browser.requests)
        assertIs<EngineState.Ready>(tab.state)
    }
}
