package lgtm.core

import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlannerTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val pack = ChallengePack(
        listOf("coroutines", "compose", "sql", "kotlin").flatMap { skill ->
            (1..2).map { challenge("$skill-$it", skill = skill, level = it) }
        },
    )

    private fun attempt(id: String, score: Int, daysAgo: Long, revealed: Boolean = false) =
        Attempt(id, pack.find(id).skill, monday.minusDays(daysAgo), score, revealed)

    private val solvedAll = pack.challenges.map { attempt(it.id, 90, 5) }

    @Test
    fun plans_seven_days_with_known_challenges() {
        val week = Planner.week(monday, emptyList(), pack)

        assertEquals((0L..6L).map(monday::plusDays), week.days.map { it.date })
        week.days.forEach { assertEquals(it.skill, pack.find(it.challengeId).skill) }
    }

    @Test
    fun weakest_skill_first() {
        val week = Planner.week(monday, solvedAll + attempt("sql-1", 20, 1), pack)

        assertEquals("sql", week.days.first().skill)
    }

    @Test
    fun a_skill_never_tried_counts_as_weak() {
        val tried = solvedAll.filterNot { it.skill == "compose" }

        assertEquals("compose", Planner.week(monday, tried, pack).days.first().skill)
    }

    @Test
    fun revealed_returns_after_two_days() {
        val week = Planner.week(monday, solvedAll + attempt("kotlin-2", 0, 1, revealed = true), pack)

        assertEquals("kotlin-2", week.days[1].challengeId)
        assertTrue(week.days[0].challengeId != "kotlin-2")
    }

    @Test
    fun a_revealed_challenge_solved_later_does_not_return_early() {
        val results = solvedAll + attempt("kotlin-2", 0, 4, revealed = true) + attempt("kotlin-2", 100, 1)

        assertTrue(Planner.week(monday, results, pack).days.first().challengeId != "kotlin-2")
    }

    @Test
    fun no_skill_three_days_in_a_row() {
        val random = Random(3)
        repeat(300) {
            val results = List(random.nextInt(12)) {
                val revealed = random.nextBoolean()
                attempt(pack.challenges.random(random).id, if (revealed) 0 else 60, random.nextLong(0, 9), revealed)
            }.sortedBy { it.day }
            val skills = Planner.week(monday, results, pack).days.map { it.skill }
            assertTrue(skills.windowed(3).none { it.toSet().size == 1 }, skills.toString())
        }
    }

    @Test
    fun one_skill_still_gets_a_plan() {
        val small = ChallengePack(listOf(challenge("a"), challenge("b")))

        assertEquals(7, Planner.week(monday, emptyList(), small).days.size)
    }
}
