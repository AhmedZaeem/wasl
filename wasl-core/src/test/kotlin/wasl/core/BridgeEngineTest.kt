@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class BridgeEngineTest {
    private class FakePage : PageTransport {
        val posted = mutableListOf<JsonObject>()
        var loads = 0

        override fun load() {
            loads++
        }

        override fun post(message: String) {
            posted += Json.parseToJsonElement(message).jsonObject
        }

        fun last(type: String): JsonObject = posted.last { it["type"]?.jsonPrimitive?.content == type }
        fun count(type: String): Int = posted.count { it["type"]?.jsonPrimitive?.content == type }
    }

    private inner class Bridge(private val test: TestScope, slowRead: Boolean = false, restarts: Boolean = true) {
        val page = FakePage()
        val desk = CardDesk()
        val write = NoteTool("write_note", Effect.WRITE)
        val read = NoteTool("read_note", Effect.READ) { if (slowRead) awaitCancellation() }
        private val clock = { test.currentTime }
        private var epochs = 0
        val rejected = mutableListOf<Decoded.Rejected>()
        val engine = BridgeEngine(
            config = EngineConfig(model = "free/model", linkHosts = listOf("kotlinlang.org")),
            tools = ToolHost(listOf(read, write), GrantStore(clock), MemoryReceiptStore(), desk),
            scope = test.backgroundScope,
            transport = page,
            now = clock,
            newEpoch = { "e${++epochs}" },
            onRejected = { rejected += it },
            restarts = restarts,
        )
        val epoch get() = "e$epochs"
        val events = mutableListOf<TurnEvent>()

        fun send(message: PageMessage) {
            engine.receive(message.toWire())
            test.runCurrent()
        }

        fun connect() {
            engine.start()
            send(PageMessage.Ready("0.1.26", "149"))
            send(PageMessage.State(epoch, "connected", provider = "OpenRouter", model = "m", account = "openrouter"))
        }

        fun ask(turn: String = "t1", into: MutableList<TurnEvent> = events): Job = test.backgroundScope.launch {
            engine.ask(TurnRequest(TurnId(turn), "system", emptyList(), "hi")).collect { into += it }
        }.also { test.runCurrent() }

        fun approvalAsk(id: Long, call: ToolCall) =
            send(PageMessage.ApprovalAsk(epoch, id, call.turnId, call.callId, call.name, call.args))

        fun toolCall(id: Long, call: ToolCall) =
            send(PageMessage.ToolRequest(epoch, id, call.turnId, call.callId, call.name, call.args))

        fun replyTo(id: Long): JsonObject =
            page.posted.last { it["type"]?.jsonPrimitive?.content == "reply" && it["id"]?.jsonPrimitive?.content == "$id" }

        fun errorOf(id: Long): String? =
            replyTo(id)["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
    }

    private val t1 = TurnId("t1")

    @Test
    fun ready_gets_init_with_a_fresh_epoch() = runTest {
        val bridge = Bridge(this)
        bridge.engine.start()
        assertEquals(EngineState.Loading, bridge.engine.state.value)

        bridge.send(PageMessage.Ready("0.1.26", "149"))

        assertEquals(1, bridge.page.loads)
        val init = bridge.page.last("init")
        assertEquals("e1", init["epoch"]?.jsonPrimitive?.content)
        assertEquals("free/model", init["model"]?.jsonPrimitive?.content)
    }

    @Test
    fun a_page_that_comes_back_with_its_epoch_keeps_the_answer() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()
        bridge.send(PageMessage.Delta("e1", t1, 0, "a"))

        bridge.send(PageMessage.Ready("0.1.26", "149", epoch = "e1"))
        bridge.send(PageMessage.Delta("e1", t1, 1, "b"))

        assertEquals(1, bridge.page.count("init"))
        assertEquals("e1", bridge.page.last("resumed")["epoch"]?.jsonPrimitive?.content)
        assertEquals(EngineState.Ready("OpenRouter", "m"), bridge.engine.state.value)
        assertEquals(listOf<TurnEvent>(TurnEvent.Text("a"), TurnEvent.Text("b")), bridge.events)
    }

    @Test
    fun a_page_that_comes_back_too_late_starts_again() = runTest {
        val bridge = Bridge(this, restarts = false)
        bridge.connect()
        bridge.engine.pageGone("channel_lost")

        bridge.send(PageMessage.Ready("0.1.26", "149", epoch = "e1"))

        assertEquals(0, bridge.page.count("resumed"))
        assertEquals("e2", bridge.page.last("init")["epoch"]?.jsonPrimitive?.content)
    }

    @Test
    fun page_without_ready_breaks_after_10_seconds() = runTest {
        val bridge = Bridge(this)
        bridge.engine.start()

        advanceTimeBy(10_001)

        assertEquals(EngineState.Broken("engine_timeout"), bridge.engine.state.value)
    }

    @Test
    fun page_state_becomes_engine_state() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        assertEquals(EngineState.Ready("OpenRouter", "m"), bridge.engine.state.value)

        bridge.send(PageMessage.State(bridge.epoch, "signingIn", account = "openrouter"))
        assertEquals(EngineState.SigningIn("openrouter"), bridge.engine.state.value)

        bridge.send(PageMessage.State(bridge.epoch, "noWallet", failure = "sign_in_failed", keyPage = "https://k"))
        assertEquals(EngineState.NeedsAccount("sign_in_failed", "https://k"), bridge.engine.state.value)

        bridge.send(PageMessage.State(bridge.epoch, "checking"))
        assertEquals(EngineState.Loading, bridge.engine.state.value)
    }

    @Test
    fun answer_streams_and_ends() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.send(PageMessage.Delta(bridge.epoch, t1, 0, "Hel"))
        bridge.send(PageMessage.Delta(bridge.epoch, t1, 1, "lo"))
        bridge.send(PageMessage.Done(bridge.epoch, t1, 1, listOf(ChatMessage.Assistant("Hello"))))

        assertEquals(
            listOf(
                TurnEvent.Text("Hel"),
                TurnEvent.Text("lo"),
                TurnEvent.Done(listOf(ChatMessage.Assistant("Hello"))),
            ),
            bridge.events,
        )
        assertEquals(0, bridge.page.count("stop"))
    }

    @Test
    fun missing_or_repeated_piece_fails_with_stream_gap() = runTest {
        for (seq in listOf(0, 2)) {
            val bridge = Bridge(this)
            bridge.connect()
            bridge.ask()
            bridge.send(PageMessage.Delta(bridge.epoch, t1, 0, "a"))

            bridge.send(PageMessage.Delta(bridge.epoch, t1, seq, "b"))

            assertEquals("stream_gap", assertIs<TurnEvent.Failed>(bridge.events.last()).code)
            assertEquals(1, bridge.page.count("stop"))
        }
    }

    @Test
    fun missing_last_piece_fails_with_stream_gap() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.send(PageMessage.Done(bridge.epoch, t1, 0, emptyList()))

        assertEquals("stream_gap", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
    }

    @Test
    fun second_question_is_busy_and_never_reaches_the_page() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()
        val second = mutableListOf<TurnEvent>()

        bridge.ask("t2", second)

        assertEquals("busy", assertIs<TurnEvent.Failed>(second.single()).code)
        assertEquals(1, bridge.page.count("ask"))
    }

    @Test
    fun question_without_an_account_fails_at_once() = runTest {
        val bridge = Bridge(this)
        bridge.engine.start()

        bridge.ask()

        assertEquals("site_not_connected", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
        assertEquals(0, bridge.page.count("ask"))
    }

    @Test
    fun history_over_the_limit_fails_as_too_long() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val history = listOf(ChatMessage.User("a".repeat(300_000)))

        bridge.engine.ask(TurnRequest(t1, "s", history, "hi")).collect { bridge.events += it }

        assertEquals("conversation_too_long", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
        val next = mutableListOf<TurnEvent>()
        bridge.ask("t2", next)
        assertTrue(next.isEmpty())
    }

    @Test
    fun cancelling_the_flow_stops_the_page() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val asking = bridge.ask()

        asking.cancel()
        runCurrent()

        assertEquals("t1", bridge.page.last("stop")["turnId"]?.jsonPrimitive?.content)
    }

    @Test
    fun approved_write_runs_once_and_replies() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()
        val call = callOf("write_note")

        bridge.approvalAsk(1, call)
        bridge.desk.answer(assertNotNull(bridge.desk.open.value), approved = true)
        runCurrent()
        assertEquals(JsonPrimitive("approve"), bridge.replyTo(1)["value"])
        bridge.send(PageMessage.ToolStarted(bridge.epoch, call.turnId, call.callId, call.name, call.args))
        bridge.toolCall(2, call)

        assertEquals(JsonPrimitive("\"wrote 1\""), bridge.replyTo(2)["value"])
        assertEquals(
            listOf(TurnEvent.ToolStarted(call), TurnEvent.ToolFinished(call, ToolResult.Ok("\"wrote 1\""))),
            bridge.events,
        )
    }

    @Test
    fun declined_write_tells_the_page() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.approvalAsk(1, callOf("write_note"))
        bridge.desk.dismiss()
        runCurrent()

        assertEquals(JsonPrimitive("decline"), bridge.replyTo(1)["value"])
        assertEquals(
            listOf<TurnEvent>(TurnEvent.ToolFinished(callOf("write_note"), ToolErrors.declined)),
            bridge.events,
        )
    }

    @Test
    fun forged_approval_writes_nothing() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.toolCall(1, callOf("write_note"))

        assertEquals("not_approved", bridge.errorOf(1))
        assertTrue(bridge.write.written.isEmpty())
    }

    @Test
    fun forged_turn_opens_no_card_and_runs_no_tool() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val call = callOf("write_note", turn = "forged")

        bridge.approvalAsk(1, call)
        bridge.toolCall(2, call)
        bridge.toolCall(3, callOf("read_note", turn = "forged"))

        assertNull(bridge.desk.open.value)
        assertEquals(JsonPrimitive("decline"), bridge.replyTo(1)["value"])
        assertEquals("not_approved", bridge.errorOf(2))
        assertEquals("not_approved", bridge.errorOf(3))
        assertTrue(bridge.read.written.isEmpty())
    }

    @Test
    fun write_approved_before_stop_does_not_run_after_it() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val asking = bridge.ask()
        val call = callOf("write_note")
        bridge.approvalAsk(1, call)
        bridge.desk.answer(assertNotNull(bridge.desk.open.value), approved = true)
        runCurrent()

        asking.cancel()
        runCurrent()
        bridge.toolCall(2, call)

        assertEquals("not_approved", bridge.errorOf(2))
        assertTrue(bridge.write.written.isEmpty())
    }

    @Test
    fun stop_closes_the_open_card() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val asking = bridge.ask()
        bridge.approvalAsk(1, callOf("write_note"))

        asking.cancel()
        runCurrent()

        assertNull(bridge.desk.open.value)
    }

    @Test
    fun request_the_page_cancels_closes_its_card() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()
        bridge.approvalAsk(1, callOf("write_note"))

        bridge.send(PageMessage.Cancel(bridge.epoch, 1))

        assertNull(bridge.desk.open.value)
    }

    @Test
    fun slow_tool_times_out_after_30_seconds() = runTest {
        val bridge = Bridge(this, slowRead = true)
        bridge.connect()
        bridge.ask()
        bridge.toolCall(1, callOf("read_note"))

        advanceTimeBy(30_001)

        assertEquals("tool_timeout", bridge.errorOf(1))
    }

    @Test
    fun result_over_the_limit_becomes_an_error() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()
        val big = object : NativeTool {
            override val spec = specOf("read_note", Effect.READ)
            override suspend fun preview(args: JsonObject) = ApprovalCard("", emptyList())
            override suspend fun run(args: JsonObject) = JsonPrimitive("a".repeat(70_000))
        }
        val engine = BridgeEngine(
            EngineConfig("m"), ToolHost(listOf(big), GrantStore({ 0 }), MemoryReceiptStore(), bridge.desk),
            backgroundScope, bridge.page, { 0 }, { "big" },
        )
        engine.start()
        engine.receive(PageMessage.Ready("0", "1").toWire())
        engine.receive(PageMessage.State("big", "connected", provider = "P").toWire())
        backgroundScope.launch { engine.ask(TurnRequest(t1, "s", emptyList(), "hi")).collect {} }
        runCurrent()

        engine.receive(PageMessage.ToolRequest("big", 9, t1, "c1", "read_note", JsonObject(emptyMap())).toWire())
        runCurrent()

        assertEquals("result_too_large", bridge.errorOf(9))
    }

    @Test
    fun dead_page_fails_the_turn_and_loads_a_new_one() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.engine.pageGone("renderer_gone")
        runCurrent()

        assertEquals("renderer_gone", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
        assertEquals(EngineState.Loading, bridge.engine.state.value)
        assertEquals(2, bridge.page.loads)
    }

    @Test
    fun page_that_reloads_itself_fails_the_open_turn() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.send(PageMessage.Ready("0.1.26", "149"))

        assertEquals("engine_restarted", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
        assertEquals("e2", bridge.page.last("init")["epoch"]?.jsonPrimitive?.content)
    }

    @Test
    fun page_that_keeps_dying_stays_broken() = runTest {
        val bridge = Bridge(this)
        bridge.engine.start()

        repeat(3) { bridge.engine.pageGone("renderer_gone") }

        assertEquals(EngineState.Broken("renderer_gone"), bridge.engine.state.value)
        assertEquals(3, bridge.page.loads)
    }

    @Test
    fun message_of_an_old_page_is_dropped() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val late = PageMessage.State(bridge.epoch, "noWallet").toWire()
        bridge.engine.pageGone("renderer_gone")
        bridge.send(PageMessage.Ready("0.1.26", "149"))

        bridge.engine.receive(late)

        assertEquals(EngineState.Loading, bridge.engine.state.value)
        assertEquals(RejectReason.OLD_EPOCH, bridge.rejected.single().reason)
    }

    @Test
    fun five_bad_messages_in_a_minute_restart_the_page() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        repeat(4) { bridge.engine.receive("junk") }
        assertEquals(1, bridge.page.loads)

        bridge.engine.receive("junk")

        assertEquals(2, bridge.page.loads)
    }

    @Test
    fun bad_messages_spread_over_time_are_tolerated() = runTest {
        val bridge = Bridge(this)
        bridge.connect()

        repeat(10) {
            bridge.engine.receive("junk")
            advanceTimeBy(20_000)
        }

        assertEquals(1, bridge.page.loads)
    }

    @Test
    fun account_requests_reach_the_page() = runTest {
        val bridge = Bridge(this)
        bridge.connect()

        bridge.engine.signIn("openrouter")
        bridge.engine.cancelSignIn()
        bridge.engine.signOut()

        assertEquals("openrouter", bridge.page.last("signIn")["account"]?.jsonPrimitive?.content)
        assertEquals(1, bridge.page.count("cancelSignIn"))
        assertEquals(1, bridge.page.count("signOut"))
    }

    @Test
    fun lost_sign_in_is_shown_until_the_next_try() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.engine.signIn("openrouter")

        bridge.engine.signInEnded("sign_in_lost")
        bridge.send(PageMessage.State(bridge.epoch, "noWallet"))
        assertEquals(EngineState.NeedsAccount("sign_in_lost"), bridge.engine.state.value)

        bridge.engine.signIn("openrouter")
        bridge.send(PageMessage.State(bridge.epoch, "noWallet"))
        assertEquals(EngineState.NeedsAccount(null), bridge.engine.state.value)
    }

    @Test
    fun page_loading_the_callback_gets_a_new_deadline() = runTest {
        val bridge = Bridge(this)
        bridge.connect()

        bridge.engine.pageLoading()
        assertEquals(EngineState.Loading, bridge.engine.state.value)
        advanceTimeBy(10_001)

        assertEquals(EngineState.Broken("engine_timeout"), bridge.engine.state.value)
        assertEquals(1, bridge.page.loads)
    }

    @Test
    fun `a page that must be opened by the user is not loaded again on its own`() = runTest {
        val bridge = Bridge(this, restarts = false)
        bridge.connect()

        bridge.engine.pageGone("tab_closed")
        runCurrent()

        assertEquals(EngineState.Broken("tab_closed"), bridge.engine.state.value)
        assertEquals(1, bridge.page.loads)
    }

    @Test
    fun a_ping_is_true_only_for_its_own_pong() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val answers = mutableListOf<Boolean>()

        backgroundScope.launch { answers += bridge.engine.pageAnswers(2_000) }
        runCurrent()
        val id = bridge.page.last("ping")["id"]?.jsonPrimitive?.content?.toLong() ?: -1
        bridge.send(PageMessage.Pong(bridge.epoch, id + 1))
        assertEquals(emptyList(), answers)

        bridge.send(PageMessage.Pong(bridge.epoch, id))
        assertEquals(listOf(true), answers)
    }

    @Test
    fun a_silent_page_and_a_missing_page_do_not_answer_a_ping() = runTest {
        val bridge = Bridge(this)
        assertEquals(false, bridge.engine.pageAnswers(2_000))
        assertEquals(0, bridge.page.count("ping"))

        bridge.connect()
        assertEquals(false, bridge.engine.pageAnswers(2_000))
    }

    @Test
    fun stopping_a_turn_tells_the_page_and_keeps_the_account() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        bridge.ask()

        bridge.engine.stopTurn("page_silent", "The page does not answer")
        runCurrent()

        assertEquals(1, bridge.page.count("stop"))
        assertEquals("page_silent", assertIs<TurnEvent.Failed>(bridge.events.single()).code)
        assertIs<EngineState.Ready>(bridge.engine.state.value)
    }

    @Test
    fun two_pings_at_once_each_get_their_own_answer() = runTest {
        val bridge = Bridge(this)
        bridge.connect()
        val answers = mutableListOf<Boolean>()
        repeat(2) { backgroundScope.launch { answers += bridge.engine.pageAnswers(2_000) } }
        runCurrent()

        for (ping in bridge.page.posted.filter { it["type"]?.jsonPrimitive?.content == "ping" }) {
            bridge.send(PageMessage.Pong(bridge.epoch, checkNotNull(ping["id"]?.jsonPrimitive?.content).toLong()))
        }

        assertEquals(listOf(true, true), answers)
    }
}
