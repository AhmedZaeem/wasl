package lgtm.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ReviewDeskTest {
    private val review = challenge("a")
    private val pack = ChallengePack(listOf(review, challenge("b", skill = "sql"), DESIGN))
    private val store = MemoryProgressStore()
    private var today: LocalDate = TODAY
    private val desk = ReviewDesk(pack, store) { today }

    @Test
    fun a_right_pick_is_scored_once() = runTest {
        assertFalse(desk.pick(review, 9..9, "the loop"))
        assertTrue(desk.pick(review, 3..3, "the catch"))
        assertTrue(desk.pick(review, 3..3, "the catch"))

        assertEquals(listOf(90), store.read().results.map { it.score })
        assertEquals("the loop\nthe catch", store.read().stateOf("a").answer)
    }

    @Test
    fun picks_after_solving_or_revealing_cost_nothing() = runTest {
        desk.giveUp(review)
        desk.reveal(review)

        desk.pick(review, 3..3, "now I see")

        assertEquals(listOf(0), store.read().results.map { it.score })
    }

    @Test
    fun giving_up_opens_the_answer_for_no_points() = runTest {
        val issue = desk.openAnswer(review)

        assertEquals(review.issue, issue)
        assertTrue(store.read().stateOf("a").gaveUp)
        assertTrue(store.read().stateOf("a").isRevealed)
        assertEquals(listOf(0), store.read().results.map { it.score })
    }

    @Test
    fun the_answer_of_a_solved_challenge_keeps_its_score() = runTest {
        desk.pick(review, 3..3, "the catch")

        desk.openAnswer(review)

        assertFalse(store.read().stateOf("a").gaveUp)
        assertEquals(listOf(100), store.read().results.map { it.score })
    }

    @Test
    fun a_design_is_scored_by_its_marked_points() = runTest {
        desk.answer(DESIGN, "I save every comment first.")
        desk.mark(DESIGN, "outbox", "save every comment")

        desk.finish(DESIGN)
        desk.finish(DESIGN)

        assertEquals(listOf(50), store.read().results.map { it.score })
    }

    @Test
    fun the_plan_stays_until_its_week_ends() = runTest {
        val first = desk.plan()
        today = TODAY.plusDays(6)
        assertEquals(first, desk.plan())

        today = TODAY.plusDays(7)

        assertEquals(today, desk.plan().days.first().date)
    }

    @Test
    fun a_finished_challenge_starts_fresh_on_another_day() = runTest {
        desk.pick(review, 3..3, "the catch")
        desk.open(review)
        assertTrue(store.read().stateOf("a").isSolved)

        today = TODAY.plusDays(2)
        desk.open(review)

        assertEquals(ReviewState(), store.read().stateOf("a"))
        assertEquals(1, store.read().results.size)
    }

    @Test
    fun an_unfinished_challenge_waits_for_you() = runTest {
        desk.pick(review, 9..9, "the loop")

        today = TODAY.plusDays(2)
        desk.open(review)

        assertEquals(1, store.read().stateOf("a").wrong)
    }

    @Test
    fun skill_levels_are_the_mean_of_the_last_results() {
        val results = listOf(100, 0, 50).map { Attempt("a", "kotlin", TODAY, it, false) }

        assertEquals(mapOf("kotlin" to 50), skillLevels(results))
    }
}
