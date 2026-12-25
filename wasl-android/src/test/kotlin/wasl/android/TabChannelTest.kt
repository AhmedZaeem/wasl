@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
        var isAwake = true
        var onPost: (JsonObject) -> Unit = {}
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
            val message = Json.parseToJsonElement(text).jsonObject
            posted += message
            onPost(message)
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
        val isAppInFront = MutableStateFlow(false)
        var tabShows = 0
        var appShows = 0
        var sleeps = true
        var onShow: () -> Unit = { appears() }
        val channel = TabChannel(
            origin = ORIGIN,
            config = EngineConfig("free/model"),
            tools = ToolHost(listOf(note), GrantStore({ test.currentTime }), MemoryReceiptStore(), desk),
            browser = browser,
            scope = test.backgroundScope,
            now = { test.currentTime },
            onRejected = {},
            app = object : TabApp {
                override val isInFront = isAppInFront
                override val pageSleeps get() = sleeps

                override fun showTab(): Boolean {
                    tabShows++
                    onShow()
                    return true
                }

                override fun showApp() {
                    appShows++
                    hide()
                }
            },
        )
        val asks get() = browser.posted.count { it.text("type") == "ask" }
        val state get() = channel.engine.state.value
        val epoch get() = browser.posted.last { it.text("type") == "init" }.text("epoch").orEmpty()

        init {
            browser.onPost = { message ->
                if (message.text("type") == "ping" && browser.isAwake) {
                    val pong = """{"v":1,"type":"pong","epoch":"${message.text("epoch")}","id":${message.text("id")}}"""
                    test.backgroundScope.launch { channel.message(pong, ORIGIN) }
                }
            }
        }

        fun hide() {
            isAppInFront.value = true
            channel.navigated(SheetEvent.HIDDEN)
        }

        fun appears() {
            isAppInFront.value = false
            browser.isAwake = true
            channel.navigated(SheetEvent.SHOWN)
        }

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
                channel.ask(TurnRequest(TurnId("t1"), "", emptyList(), "Hi")).toList(events)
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

    @Test
    fun a_question_soon_after_hiding_goes_straight_to_the_page() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        advanceTimeBy(30_000)

        tab.ask()

        assertEquals(1, tab.asks)
        assertEquals(0, tab.tabShows)
    }

    @Test
    fun a_question_after_a_long_hide_shows_the_tab_and_is_sent_once() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.browser.isAwake = false
        advanceTimeBy(50_000)

        tab.ask()
        advanceTimeBy(5_000)

        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.appShows)
        assertEquals(1, tab.asks)
        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_page_that_stopped_early_is_shown_before_the_question_is_sent() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.browser.isAwake = false
        advanceTimeBy(20_000)

        tab.ask()
        assertEquals(0, tab.asks)
        advanceTimeBy(5_000)

        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.asks)
    }

    @Test
    fun a_page_that_loads_again_gets_the_question_after_its_account_is_back() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.browser.isAwake = false
        tab.onShow = {
            tab.isAppInFront.value = false
            tab.channel.navigated(SheetEvent.SHOWN)
        }
        advanceTimeBy(60_000)
        tab.ask()

        tab.browser.takesMessages = false
        advanceTimeBy(1_000)
        tab.browser.takesMessages = true
        tab.channel.navigated(SheetEvent.FINISHED)
        tab.browser.isAwake = true
        tab.greeted()
        tab.say("state", """"status":"checking"""")
        advanceTimeBy(3_000)
        assertEquals(0, tab.asks)

        tab.say("state", """"status":"connected","provider":"TensorPass","account":"wallet"""")
        advanceTimeBy(3_000)

        assertEquals(1, tab.asks)
        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_tab_that_stays_silent_ends_the_question_unsent() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.browser.isAwake = false
        tab.onShow = {
            tab.isAppInFront.value = false
            tab.channel.navigated(SheetEvent.SHOWN)
        }
        advanceTimeBy(60_000)

        tab.ask()
        advanceTimeBy(20_001)

        assertEquals("page_silent", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(0, tab.asks)
        assertEquals(1, tab.appShows)
    }

    @Test
    fun closing_the_tab_while_it_wakes_says_so() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.onShow = {}
        advanceTimeBy(60_000)
        tab.ask()

        tab.channel.finished()
        advanceTimeBy(1_000)

        assertEquals("tab_closed", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(0, tab.asks)
        assertEquals(0, tab.appShows)
    }

    @Test
    fun a_second_question_while_the_tab_wakes_is_refused() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.onShow = {}
        advanceTimeBy(60_000)
        tab.ask()

        tab.ask()

        assertEquals("busy", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(1, tab.tabShows)
    }

    @Test
    fun a_slow_answer_from_a_page_that_answers_is_not_cut() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()

        advanceTimeBy(600_000)

        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_page_that_stops_during_an_answer_is_shown_and_the_answer_goes_on() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.browser.isAwake = false

        advanceTimeBy(17_000)

        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.appShows)
        assertEquals(1, tab.asks)
        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_page_that_keeps_stopping_is_shown_three_times_and_then_the_answer_ends() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()

        repeat(4) {
            tab.browser.isAwake = false
            advanceTimeBy(17_000)
        }

        assertEquals(3, tab.tabShows)
        assertEquals("page_silent", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals("stop", tab.browser.posted.last().text("type"))
        assertIs<EngineState.Ready>(tab.state)
    }

    @Test
    fun a_page_that_stays_silent_when_shown_ends_the_answer() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.browser.isAwake = false
        tab.onShow = {
            tab.isAppInFront.value = false
            tab.channel.navigated(SheetEvent.SHOWN)
        }

        advanceTimeBy(36_000)

        assertEquals("page_silent", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.appShows)
    }

    @Test
    fun an_answer_is_not_judged_while_the_wallet_is_in_front() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()

        tab.isAppInFront.value = false
        tab.browser.isAwake = false
        advanceTimeBy(300_000)
        tab.browser.isAwake = true
        tab.isAppInFront.value = true
        advanceTimeBy(30_000)

        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_sign_in_that_waits_for_the_person_is_not_cut() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.say("state", """"status":"signingIn","account":"openrouter"""")
        tab.hide()
        tab.browser.isAwake = false

        advanceTimeBy(600_000)

        assertIs<EngineState.SigningIn>(tab.state)
        assertEquals(0, tab.tabShows)
    }

    @Test
    fun an_origin_with_a_closing_slash_is_the_same_site_and_a_longer_one_is_not() = runTest {
        for ((from, inits) in mapOf("$ORIGIN/" to 1, "$ORIGIN//" to 0, "$ORIGIN.example/" to 0, "$ORIGIN/a" to 0)) {
            val tab = Tab(this)
            tab.loaded()
            tab.channel.channelReady()

            tab.send("""{"v":1,"type":"ready","sdk":"0.1.26","webview":"159"}""", from = from)

            assertEquals(inits, tab.browser.posted.size, from)
        }
    }

    @Test
    fun opening_while_the_tab_is_there_shows_it_and_a_broken_one_is_opened_again() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()

        tab.channel.open()
        assertEquals(1, tab.browser.opens)
        assertEquals(1, tab.tabShows)
        assertIs<EngineState.Ready>(tab.state)

        tab.channel.disconnected()
        tab.channel.open()
        assertEquals(2, tab.browser.opens)
    }

    private fun Tab.askForTheNote() =
        say("approvalAsk", """"id":2,"turnId":"t1","callId":"c2","name":"write_note","args":{}""")

    private fun Tab.replies() = browser.posted.filter { it.text("type") == "reply" }.map { it.text("value") }

    @Test
    fun a_card_that_is_read_slowly_keeps_the_answer_and_its_reply_wakes_the_tab() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.askForTheNote()
        tab.browser.isAwake = false

        advanceTimeBy(100_000)
        assertEquals(emptyList(), tab.events)
        assertEquals(0, tab.tabShows)

        tab.desk.answer(checkNotNull(tab.desk.open.value), approved = true)
        advanceTimeBy(5_000)

        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.appShows)
        assertEquals(listOf<String?>("approve"), tab.replies())
        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_quick_decision_is_sent_without_showing_the_tab() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.askForTheNote()

        tab.desk.answer(checkNotNull(tab.desk.open.value), approved = true)
        advanceTimeBy(1_000)

        assertEquals(0, tab.tabShows)
        assertEquals(listOf<String?>("approve"), tab.replies())
    }

    @Test
    fun a_decision_for_a_page_that_is_gone_ends_the_answer_without_a_reply() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.askForTheNote()
        tab.browser.isAwake = false
        tab.onShow = {
            tab.isAppInFront.value = false
            tab.channel.navigated(SheetEvent.SHOWN)
        }
        advanceTimeBy(120_000)

        tab.desk.answer(checkNotNull(tab.desk.open.value), approved = true)
        advanceTimeBy(21_000)

        assertEquals("page_silent", assertIs<TurnEvent.Failed>(tab.events.single()).code)
        assertEquals(emptyList(), tab.replies())
        assertEquals(0, tab.note.runs)
    }

    @Test
    fun silence_after_the_decision_still_ends_the_answer() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.ask()
        tab.askForTheNote()
        tab.desk.answer(checkNotNull(tab.desk.open.value), approved = true)
        runCurrent()
        tab.browser.isAwake = false
        tab.onShow = {}

        advanceTimeBy(36_000)

        assertEquals("page_silent", tab.events.filterIsInstance<TurnEvent.Failed>().single().code)
    }

    @Test
    fun a_page_that_answers_once_and_then_reconnects_gets_the_question_once_on_the_new_channel() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        tab.onShow = {
            tab.appears()
            backgroundScope.launch {
                delay(100)
                tab.browser.isAwake = false
                tab.browser.takesMessages = false
                delay(1_000)
                tab.browser.isAwake = true
                tab.browser.takesMessages = true
                tab.greeted()
                tab.say("state", """"status":"connected","provider":"TensorPass","account":"wallet"""")
            }
        }
        advanceTimeBy(60_000)
        val before = tab.epoch

        tab.ask()
        advanceTimeBy(10_000)

        assertEquals(1, tab.asks)
        assertEquals(tab.epoch, tab.browser.posted.last { it.text("type") == "ask" }.text("epoch"))
        assertEquals(false, before == tab.epoch)
        assertEquals(emptyList(), tab.events)
        assertIs<EngineState.Ready>(tab.state)
    }

    @Test
    fun an_app_that_comes_forward_on_every_ready_does_not_cut_the_wake_short() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.hide()
        backgroundScope.launch {
            tab.channel.engine.state.collect { if (it is EngineState.Ready) tab.channel.showApp() }
        }
        runCurrent()
        val before = tab.appShows
        tab.onShow = {
            tab.appears()
            tab.greeted()
            tab.say("state", """"status":"connected","provider":"TensorPass","account":"wallet"""")
        }
        advanceTimeBy(90_000)

        tab.ask()
        advanceTimeBy(5_000)

        assertEquals(1, tab.asks)
        assertEquals(before + 1, tab.appShows)
        assertEquals(emptyList(), tab.events)
    }

    @Test
    fun a_page_that_does_not_sleep_is_asked_without_showing_it() = runTest {
        val tab = Tab(this)
        tab.sleeps = false
        tab.connected()
        tab.hide()
        advanceTimeBy(180_000)

        tab.ask()
        advanceTimeBy(1_000)

        assertEquals(0, tab.tabShows)
        assertEquals(1, tab.asks)
    }

    @Test
    fun a_page_that_should_not_sleep_is_still_shown_when_it_is_silent() = runTest {
        val tab = Tab(this)
        tab.sleeps = false
        tab.connected()
        tab.hide()
        tab.browser.isAwake = false
        advanceTimeBy(180_000)

        tab.ask()
        advanceTimeBy(5_000)

        assertEquals(1, tab.tabShows)
        assertEquals(1, tab.asks)
    }

    @Test
    fun coming_back_to_the_app_pings_a_page_in_the_wallet_once() = runTest {
        val tab = Tab(this)
        tab.sleeps = false
        tab.connected()
        tab.browser.posted.clear()

        tab.isAppInFront.value = true
        advanceTimeBy(60_000)

        assertEquals(listOf<String?>("ping"), tab.browser.posted.map { it.text("type") })

        tab.isAppInFront.value = false
        runCurrent()
        tab.isAppInFront.value = true
        runCurrent()

        assertEquals(2, tab.browser.posted.size)
    }

    @Test
    fun coming_back_changes_nothing_when_the_page_is_silent_or_its_socket_is_away() = runTest {
        for (isAway in listOf(false, true)) {
            val tab = Tab(this)
            tab.sleeps = false
            tab.connected()
            tab.browser.isAwake = false
            tab.browser.takesMessages = !isAway

            tab.isAppInFront.value = true
            advanceTimeBy(60_000)

            assertIs<EngineState.Ready>(tab.state)
            assertEquals(0, tab.tabShows)
        }
    }

    @Test
    fun coming_back_does_not_ping_a_browser_tab() = runTest {
        val tab = Tab(this)
        tab.connected()
        tab.browser.posted.clear()

        tab.isAppInFront.value = true
        advanceTimeBy(60_000)

        assertEquals(emptyList(), tab.browser.posted)
    }
}
