package lgtm.core

import java.time.LocalDate

public object Planner {
    private const val DAYS = 7
    private const val DAYS_BEFORE_RETURN = 2L
    private const val COST_OF_REPEATING = 30

    public fun week(from: LocalDate, results: List<Attempt>, pack: ChallengePack): WeekPlan {
        val known = results.filter { it.challengeId in pack }
        val levels = skillLevels(known)
        val lastDone = known.groupBy { it.challengeId }.mapValues { (_, attempts) -> attempts.maxOf { it.day } }
        val returning = known.groupBy { it.challengeId }
            .mapValues { (_, attempts) -> attempts.last() }
            .filterValues { it.revealed }
            .mapValues { (_, attempt) -> attempt.day.plusDays(DAYS_BEFORE_RETURN) }
            .toMutableMap()
        val days = mutableListOf<PlanDay>()

        repeat(DAYS) { index ->
            val date = from.plusDays(index.toLong())
            val lastTwo = days.takeLast(2).map { it.skill }
            val tired = lastTwo.firstOrNull()?.takeIf { lastTwo == listOf(it, it) }
            val rested = pack.challenges.filter { it.skill != tired }.ifEmpty { pack.challenges }
            val ready = rested.filter { challenge -> returning[challenge.id]?.let { it <= date } ?: true }
            val due = ready.filter { it.id in returning }.minByOrNull { returning.getValue(it.id) }
            val chosen = due ?: ready.ifEmpty { rested }.minWith(
                compareBy<Challenge> { challenge ->
                    (levels[challenge.skill] ?: 0) + COST_OF_REPEATING * days.count { it.skill == challenge.skill }
                }
                    .thenBy { challenge -> days.count { it.challengeId == challenge.id } }
                    .thenBy { lastDone[it.id] ?: LocalDate.MIN }
                    .thenBy { it.level },
            )
            returning -= chosen.id
            days += chosen.on(date)
        }
        return WeekPlan(days)
    }
}

internal fun Challenge.on(date: LocalDate): PlanDay = PlanDay(date, skill, level, id)
