package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class ProtocolTest {
    private val turn = TurnId("t1")
    private val args = buildJsonObject { put("text", "hello") }

    private fun rejected(raw: String, epoch: String? = "e1"): Decoded.Rejected =
        assertIs<Decoded.Rejected>(Protocol.decode(raw, epoch))

    @Test
    fun rejects_unknown_type() {
        val result = rejected("""{"v":1,"type":"runShell","epoch":"e1"}""")

        assertEquals(RejectReason.UNKNOWN_TYPE, result.reason)
        assertEquals("runShell", result.type)
    }

    @Test
    fun rejects_wrong_version() {
        assertEquals(RejectReason.WRONG_VERSION, rejected("""{"v":2,"type":"ready","sdk":"0","webview":"1"}""").reason)
        assertEquals(RejectReason.WRONG_VERSION, rejected("""{"type":"ready","sdk":"0","webview":"1"}""").reason)
    }

    @Test
    fun rejects_over_type_limit() {
        val delta = """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","seq":0,"text":"${"a".repeat(8 * 1024)}"}"""

        val result = rejected(delta)

        assertEquals(RejectReason.TOO_LARGE, result.reason)
        assertEquals("delta", result.type)
        assertEquals(delta.length, result.bytes)
    }

    @Test
    fun limit_counts_bytes_not_letters() {
        val delta = """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","seq":0,"text":"${"ع".repeat(5 * 1024)}"}"""

        assertEquals(RejectReason.TOO_LARGE, rejected(delta).reason)
    }

    @Test
    fun oversize_rejected_before_parse() {
        val result = rejected("{".repeat(256 * 1024 + 1))

        assertEquals(RejectReason.TOO_LARGE, result.reason)
        assertEquals(null, result.type)
    }

    @Test
    fun rejects_old_epoch() {
        val old = """{"v":1,"type":"failed","epoch":"e0","turnId":"t1","code":"x","message":"y"}"""

        assertEquals(RejectReason.OLD_EPOCH, rejected(old).reason)
        assertEquals(RejectReason.OLD_EPOCH, rejected(old, epoch = null).reason)
        assertEquals(RejectReason.OLD_EPOCH, rejected(old.replace(""""epoch":"e0",""", "")).reason)
    }

    @Test
    fun ready_needs_no_epoch() {
        val ready = """{"v":1,"type":"ready","sdk":"0.1.26","webview":"149"}"""

        assertEquals(Decoded.Ok(PageMessage.Ready("0.1.26", "149")), Protocol.decode(ready, null))
        assertEquals(Decoded.Ok(PageMessage.Ready("0.1.26", "149")), Protocol.decode(ready, "e1"))
    }

    @Test
    fun rejects_what_is_not_a_json_object() {
        for (raw in listOf("", "hello", "[1]", "null", "{", """{"v":1""")) {
            assertEquals(RejectReason.NOT_JSON, rejected(raw).reason, raw)
        }
    }

    @Test
    fun rejects_deep_nesting_before_parse() {
        val deep = """{"v":1,"type":"toolCall","args":${"[".repeat(5_000)}${"]".repeat(5_000)}}"""

        assertEquals(RejectReason.NOT_JSON, rejected(deep).reason)
    }

    @Test
    fun brackets_inside_text_are_not_nesting() {
        val text = """{\"[[[""".repeat(100)
        val delta = """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","seq":0,"text":"$text"}"""

        assertIs<Decoded.Ok>(Protocol.decode(delta, "e1"))
    }

    @Test
    fun rejects_missing_extra_and_mistyped_fields() {
        val bad = listOf(
            """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","text":"a"}""",
            """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","seq":0,"text":"a","extra":1}""",
            """{"v":1,"type":"delta","epoch":"e1","turnId":"t1","seq":"zero","text":"a"}""",
            """{"v":1,"type":"toolCall","epoch":"e1","id":1,"turnId":"t1","callId":"c","name":"n","args":[]}""",
        )

        for (raw in bad) {
            assertEquals(RejectReason.BAD_FIELDS, rejected(raw).reason, raw)
        }
    }

    @Test
    fun long_unknown_type_is_cut_in_the_report() {
        val result = rejected("""{"v":1,"type":"${"x".repeat(500)}","epoch":"e1"}""")

        assertEquals(32, result.type?.length)
    }

    @Test
    fun round_trips_every_page_message() {
        val messages = listOf(
            PageMessage.Ready("0.1.26", "149"),
            PageMessage.State("e1", "connected", "OpenRouter", "m", "openrouter", null, null, null),
            PageMessage.Delta("e1", turn, 3, "نص"),
            PageMessage.ToolStarted("e1", turn, "c1", "note", args),
            PageMessage.ApprovalAsk("e1", 4, turn, "c1", "note", args),
            PageMessage.ToolRequest("e1", 5, turn, "c1", "note", args),
            PageMessage.Cancel("e1", 5),
            PageMessage.Done(
                "e1", turn, 3,
                listOf(
                    ChatMessage.Assistant("a", listOf(ModelToolCall("c1", "note", args))),
                    ChatMessage.Tool("c1", "note", "ok"),
                ),
            ),
            PageMessage.Failed("e1", turn, "provider_down", "m"),
        )

        for (message in messages) {
            assertEquals(Decoded.Ok(message), Protocol.decode(message.toWire(), "e1"))
        }
    }

    @Test
    fun host_messages_carry_version_type_and_epoch() {
        val messages = mapOf(
            "init" to HostMessage.Init("e1", "m", "key", listOf("kotlinlang.org")),
            "ask" to HostMessage.Ask("e1", turn, "s", listOf(ChatMessage.User("hi")), "u", emptyList()),
            "reply" to HostMessage.Reply("e1", 4, ok = true, value = JsonPrimitive("approve")),
            "stop" to HostMessage.Stop("e1", turn),
            "signIn" to HostMessage.SignIn("e1", "openrouter"),
            "cancelSignIn" to HostMessage.CancelSignIn("e1"),
            "signOut" to HostMessage.SignOut("e1"),
            "ping" to HostMessage.Ping("e1", 7),
            "resumed" to HostMessage.Resumed("e1"),
        )

        for ((type, message) in messages) {
            val json = Json.parseToJsonElement(Protocol.encode(message)).jsonObject
            assertEquals("1", json.getValue("v").jsonPrimitive.content)
            assertEquals(type, json.getValue("type").jsonPrimitive.content)
            assertEquals("e1", json.getValue("epoch").jsonPrimitive.content)
        }
    }

    @Test
    fun ask_speaks_the_sdk_message_shape() {
        val history = listOf(
            ChatMessage.User("hi"),
            ChatMessage.Assistant("", listOf(ModelToolCall("c1", "note", args))),
            ChatMessage.Tool("c1", "note", "ok"),
        )
        val tools = listOf(WireTool.of(specOf("look", Effect.READ)), WireTool.of(specOf("note", Effect.WRITE)))

        val json = Json.parseToJsonElement(Protocol.encode(HostMessage.Ask("e1", turn, "s", history, "u", tools)))

        assertEquals(
            Json.parseToJsonElement(
                """{"v":1,"type":"ask","epoch":"e1","turnId":"t1","system":"s","userText":"u","history":[
                {"role":"user","content":"hi"},
                {"role":"assistant","content":"","toolCalls":[{"id":"c1","name":"note","arguments":{"text":"hello"}}]},
                {"role":"tool","toolCallId":"c1","name":"note","content":"ok"}],
                "tools":[
                {"name":"look","title":"Title of look","description":"Describes look","inputSchema":{"type":"object"},
                "annotations":{"readOnlyHint":true}},
                {"name":"note","title":"Title of note","description":"Describes note","inputSchema":{"type":"object"},
                "annotations":{"readOnlyHint":false}}]}""",
            ),
            json,
        )
    }

    @Test
    fun host_message_over_its_limit_is_refused() {
        assertFailsWith<MessageTooLarge> {
            Protocol.encode(HostMessage.Reply("e1", 1, ok = true, value = JsonPrimitive("a".repeat(64 * 1024))))
        }
        assertTrue(Protocol.encode(HostMessage.Reply("e1", 1, ok = true, value = JsonPrimitive("a"))).isNotEmpty())
    }

    @Test
    fun decodes_what_the_built_page_sent_in_a_browser() {
        val lines = checkNotNull(javaClass.getResource("/page-messages.jsonl")).readText().trim().lines()

        val messages = lines.map { assertIs<Decoded.Ok>(Protocol.decode(it, "e1"), it).message }

        assertIs<PageMessage.Ready>(messages.first())
        val done = assertIs<PageMessage.Done>(messages.last())
        assertEquals(3, done.added.size)
        assertEquals(1, messages.count { it is PageMessage.ApprovalAsk })
        assertEquals(1, messages.count { it is PageMessage.ToolRequest })
    }
}
