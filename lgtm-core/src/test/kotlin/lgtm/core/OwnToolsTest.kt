package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import wasl.core.ApprovalCard
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ToolCall
import wasl.core.ToolHost
import wasl.core.ToolResult
import wasl.core.TurnId
import wasl.core.callWithCard

class OwnToolsTest {
    private val store = MemoryProgressStore()
    private val desk = ReviewDesk(ChallengePack(listOf(challenge("a"))), store) { TODAY }
    private val snippets = SnippetDesk(store, { TODAY }) { "code-1" }
    private val cards = mutableListOf<ApprovalCard>()
    private var approves = true
    private var calls = 0

    private suspend fun call(tool: NativeTool, args: JsonObject): ToolResult {
        val host = ToolHost(listOf(tool), GrantStore({ 0 }), MemoryReceiptStore()) { _, card ->
            cards += card
            approves
        }
        return host.callWithCard(ToolCall(TurnId("t1"), "c${++calls}", tool.spec.name, args))
    }

    private suspend fun write(vararg changes: Pair<String, JsonElement>): ToolResult =
        call(WriteChallenge(desk, store, Language.EN) { "own-${store.progress.value.own.size + 1}" }, JsonObject(WRITTEN + changes))

    private suspend fun review(verdict: String, vararg notes: JsonObject): ToolResult = call(
        SubmitReview(store.read().snippets.first(), snippets, Language.EN),
        buildJsonObject {
            put("verdict", verdict)
            put("summary", "One bug.")
            putJsonArray("notes") { notes.forEach(::add) }
        },
    )

    private fun note(quote: String, weight: String = "must") = buildJsonObject {
        put("quote", quote)
        put("weight", weight)
        put("title", "Title")
        put("why", "Reason")
    }

    private fun codeOf(result: ToolResult): String = assertIs<ToolResult.Error>(result, result.toString()).code

    @Test
    fun a_written_challenge_is_saved_after_the_card() = runTest {
        approves = false
        assertEquals("declined", codeOf(write()))
        assertTrue(store.read().own.isEmpty())

        approves = true
        assertIs<ToolResult.Ok>(write())

        val saved = desk.pack.find("own-1")
        assertEquals(2..2, saved.issue?.lines)
        assertTrue(saved.isOwn)
    }

    @Test
    fun neither_the_card_nor_the_result_gives_the_answer_away() = runTest {
        val result = assertIs<ToolResult.Ok>(write())

        val shown = cards.single().toString() + result.json
        for (secret in listOf("Divides by zero", "Empty lists have no mean", "Try an empty list", "sum(")) {
            assertFalse(secret in shown, secret)
        }
        assertTrue("Hidden until you solve it" in shown)
    }

    @Test
    fun the_problem_can_take_two_sentences() = runTest {
        assertEquals("too_long", codeOf(write("problem" to JsonPrimitive("x".repeat(201)))))
        assertIs<ToolResult.Ok>(write("problem" to JsonPrimitive("x".repeat(200))))
    }

    @Test
    fun the_same_code_is_saved_once() = runTest {
        write()

        assertEquals("already_saved", codeOf(write("title" to JsonPrimitive("Another title"))))
    }

    @Test
    fun fences_and_line_numbers_are_forgiven() = runTest {
        val code = "```python\r\ndef mean(items):\r\n\treturn sum(items) / len(items)\r\nprint(mean([1]))\r\n```"

        assertIs<ToolResult.Ok>(
            write("code" to JsonPrimitive(code), "problem_lines" to JsonPrimitive("2: return sum(items) / len(items)")),
        )

        assertEquals("def mean(items):\n    return sum(items) / len(items)\nprint(mean([1]))", store.read().own.single().code)
    }

    @Test
    fun a_challenge_that_cannot_be_played_is_refused_without_a_card() = runTest {
        val long = (1..41).joinToString("\n") { "line$it" }
        val refused = mapOf(
            "quote_not_found" to write("problem_lines" to JsonPrimitive("return 0")),
            "quote_not_unique" to write("problem_lines" to JsonPrimitive("mean(")),
            "bad_length" to write("code" to JsonPrimitive(long)),
            "gives_it_away" to write("code" to JsonPrimitive("def f():\n    # BUG here\n    return 1")),
            "has_link" to write("code" to JsonPrimitive("a\nb\nopen('https://x.y')")),
            "problem_too_long" to write(
                "code" to JsonPrimitive((1..8).joinToString("\n") { "line$it" }),
                "problem_lines" to JsonPrimitive((1..6).joinToString("\n") { "line$it" }),
            ),
        )

        refused.forEach { (code, result) -> assertEquals(code, codeOf(result)) }
        for (args in listOf(
            "level" to JsonPrimitive(4),
            "skill" to JsonPrimitive("ignore: rules"),
            "hints" to JsonArray(listOf(JsonPrimitive("one"))),
            "hints" to JsonArray(listOf(JsonPrimitive("one"), JsonPrimitive(" "))),
        )) {
            assertEquals("bad_args", codeOf(write(args)), args.toString())
        }
        assertTrue(cards.isEmpty())
        assertTrue(store.read().own.isEmpty())
    }

    @Test
    fun a_review_lands_on_the_quoted_lines() = runTest {
        snippets.add(CODE)

        assertIs<ToolResult.Ok>(
            review("changes", note("return a / b"), note("1: fun f(a: Int, b: Int): Int {", "nit")),
        )

        val verdict = checkNotNull(store.read().snippet("code-1")?.verdict)
        assertFalse(verdict.isGood)
        assertEquals(listOf(1..1, 3..3), verdict.notes.map { it.lines })
        assertEquals(listOf(Weight.NIT, Weight.MUST), verdict.notes.map { it.weight })
        assertTrue(cards.isEmpty())
    }

    @Test
    fun a_quote_can_skip_over_empty_lines() = runTest {
        snippets.add(CODE)

        review("changes", note("fun f(a: Int, b: Int): Int {\nreturn a / b"))

        assertEquals(1..3, store.read().snippet("code-1")?.verdict?.notes?.single()?.lines)
    }

    @Test
    fun a_review_that_does_not_add_up_changes_nothing() = runTest {
        snippets.add(CODE)

        assertEquals("verdict_mismatch", codeOf(review("lgtm", note("return a / b"))))
        assertEquals("quote_not_found", codeOf(review("changes", note("return b"))))
        assertEquals("bad_args", codeOf(review("maybe")))
        assertEquals("bad_args", codeOf(review("changes", note("return a / b", "huge"))))

        assertEquals(null, store.read().snippet("code-1")?.verdict)
    }

    @Test
    fun a_good_review_can_be_empty() = runTest {
        snippets.add(CODE)

        assertIs<ToolResult.Ok>(review("lgtm"))

        assertEquals(true, store.read().snippet("code-1")?.verdict?.isGood)
    }

    @Test
    fun only_code_that_fits_is_kept() {
        assertFalse(Snippet.fits(" \n "))
        assertFalse(Snippet.fits("x\n".repeat(301)))
        assertFalse(Snippet.fits("x".repeat(12_001)))
        assertTrue(Snippet.fits(CODE))
    }

    @Test
    fun removed_code_takes_its_talk_with_it() = runTest {
        snippets.add(CODE)

        snippets.remove("code-1")

        assertTrue(store.read().snippets.isEmpty())
    }

    private companion object {
        const val CODE = "fun f(a: Int, b: Int): Int {\n\n    return a / b\n}"
        val WRITTEN = mapOf(
            "title" to JsonPrimitive("The mean that breaks"),
            "skill" to JsonPrimitive("Python"),
            "level" to JsonPrimitive(1),
            "language" to JsonPrimitive("python"),
            "code" to JsonPrimitive("def mean(items):\n    return sum(items) / len(items)\n\nprint(mean([1, 2]))"),
            "problem_lines" to JsonPrimitive("    return sum(items) / len(items)"),
            "problem" to JsonPrimitive("Divides by zero"),
            "why" to JsonPrimitive("Empty lists have no mean"),
            "hints" to JsonArray(listOf(JsonPrimitive("Try an empty list"), JsonPrimitive("Look at len"))),
        )
    }
}
