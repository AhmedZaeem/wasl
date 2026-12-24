package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import wasl.core.ApprovalCard
import wasl.core.CardRow
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.ToolCall
import wasl.core.ToolHost
import wasl.core.ToolResult
import wasl.core.TurnId
import wasl.core.callWithCard

class ReviewToolsTest {
    private val review = challenge("a")
    private val pack = ChallengePack(listOf(review, challenge("b", skill = "sql", level = 3), DESIGN))
    private val store = MemoryProgressStore()
    private val desk = ReviewDesk(pack, store) { TODAY }
    private val cards = mutableListOf<ApprovalCard>()
    private var approves = true
    private var calls = 0

    private suspend fun call(name: String, args: String = "{}", challenge: Challenge = review): ToolResult {
        val host = ToolHost(reviewTools(challenge, desk), GrantStore({ 0 }), MemoryReceiptStore()) { _, card ->
            cards += card
            approves
        }
        return host.callWithCard(
            ToolCall(TurnId("t1"), "c${++calls}", name, Json.parseToJsonElement(args).jsonObject),
        )
    }

    private fun codeOf(result: ToolResult): String = assertIs<ToolResult.Error>(result, result.toString()).code
    private fun ok(result: ToolResult): String = assertIs<ToolResult.Ok>(result, result.toString()).json

    @Test
    fun hints_come_in_order() = runTest {
        assertTrue("First hint" in ok(call("get_hint")))
        assertTrue("Second hint" in ok(call("get_hint")))
        assertTrue(cards.isEmpty())
    }

    @Test
    fun third_hint_is_refused() = runTest {
        call("get_hint")
        call("get_hint")

        assertEquals("no_more_hints", codeOf(call("get_hint")))

        assertEquals(2, store.read().stateOf("a").hints)
    }

    @Test
    fun a_solved_challenge_gives_no_more_hints() = runTest {
        desk.pick(review, 2..2, "here")

        assertEquals("already_solved", codeOf(call("get_hint")))
    }

    @Test
    fun reveal_before_two_tries_is_refused() = runTest {
        desk.pick(review, 8..8, "maybe")

        val result = call("reveal_issue")

        assertEquals("try_first", codeOf(result))
        assertFalse("reason" in result.toString().lowercase())
    }

    @Test
    fun two_wrong_tries_open_the_answer_and_score_zero() = runTest {
        desk.pick(review, 8..8, "maybe")
        desk.pick(review, 9..9, "or here")

        assertTrue("The reason" in ok(call("reveal_issue")))

        val attempt = store.read().results.single()
        assertEquals(0, attempt.score)
        assertTrue(attempt.revealed)
    }

    @Test
    fun giving_up_opens_the_answer() = runTest {
        desk.giveUp(review)

        ok(call("reveal_issue"))
    }

    @Test
    fun explaining_after_solving_keeps_the_score() = runTest {
        desk.pick(review, 2..2, "here")

        ok(call("reveal_issue"))

        assertEquals(listOf(100), store.read().results.map { it.score })
    }

    @Test
    fun a_point_needs_the_users_own_words() = runTest {
        desk.answer(DESIGN, "I save every comment\n in a local outbox first.")

        ok(call("mark_point", """{"point_id":"outbox","quote":"Comment in a LOCAL outbox"}""", DESIGN))

        assertEquals(setOf("outbox"), store.read().stateOf("design").points.keys)
    }

    @Test
    fun invented_quote_is_refused() = runTest {
        desk.answer(DESIGN, "I save every comment first.")

        val result = call("mark_point", """{"point_id":"client_id","quote":"use a unique client id"}""", DESIGN)

        assertEquals("quote_not_found", codeOf(result))
        assertTrue(store.read().stateOf("design").points.isEmpty())
    }

    @Test
    fun a_quote_of_a_few_letters_proves_nothing() = runTest {
        desk.answer(DESIGN, "I save every comment first.")

        assertEquals("quote_too_short", codeOf(call("mark_point", """{"point_id":"outbox","quote":"I save"}""", DESIGN)))
    }

    @Test
    fun an_unknown_point_is_refused() = runTest {
        assertEquals(
            "unknown_point",
            codeOf(call("mark_point", """{"point_id":"x","quote":"long enough quote"}""", DESIGN)),
        )
    }

    @Test
    fun each_kind_offers_only_the_tools_it_can_use() {
        assertEquals(
            listOf("get_hint", "reveal_issue", "change_plan"),
            reviewTools(review, desk).map { it.spec.name },
        )
        assertEquals(listOf("mark_point", "change_plan"), reviewTools(DESIGN, desk).map { it.spec.name })
    }

    @Test
    fun the_plan_card_reads_in_the_users_language() = runTest {
        val args = Json.parseToJsonElement(change("2026-12-24")).jsonObject
        val rows = Language.entries.associateWith { language ->
            reviewTools(review, desk, language).last().preview(args).rows.single()
        }

        assertEquals("Thursday, 24 December", rows.getValue(Language.EN).label)
        assertEquals("sql, level 3", rows.getValue(Language.EN).after)
        assertTrue(rows.getValue(Language.AR).label.startsWith("الخميس"))
        assertEquals("مستوى 3، sql", rows.getValue(Language.AR).after)
    }

    private fun change(day: String, skill: String = "sql", level: Int = 3) =
        """{"changes":[{"day":"$day","skill":"$skill","level":$level}],"reason":"More SQL"}"""

    @Test
    fun plan_change_needs_card() = runTest {
        desk.plan()
        val before = store.read().plan
        approves = false

        assertEquals("declined", codeOf(call("change_plan", change("2026-12-24"))))
        assertEquals(before, store.read().plan)

        approves = true
        ok(call("change_plan", change("2026-12-24")))

        assertEquals("b", store.read().plan?.days?.first { it.date == TODAY.plusDays(1) }?.challengeId)
        assertEquals(2, cards.size)
        assertEquals("More SQL", cards.last().title)
        val row: CardRow = cards.last().rows.single()
        assertEquals("Thursday, 24 December", row.label)
        assertEquals("sql, level 3", row.after)
    }

    @Test
    fun wrong_plan_changes_are_refused_without_a_card() = runTest {
        desk.plan()

        assertEquals("day_has_passed", codeOf(call("change_plan", change("2026-12-22"))))
        assertEquals("unknown_day", codeOf(call("change_plan", change("2027-03-01"))))
        assertEquals("unknown_skill", codeOf(call("change_plan", change("2026-12-24", skill = "cobol"))))
        assertEquals("unknown_level", codeOf(call("change_plan", change("2026-12-24", level = 1))))
        assertEquals("bad_args", codeOf(call("change_plan", change("tomorrow"))))
        assertEquals("bad_args", codeOf(call("change_plan", """{"changes":[],"reason":"x"}""")))

        assertTrue(cards.isEmpty())
    }
}
