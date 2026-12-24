package lgtm.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import wasl.core.ToolInputError

public data class PlanChange(val day: LocalDate, val skill: String, val level: Int)

public class ReviewDesk(
    private val builtIn: ChallengePack,
    private val store: ProgressStore,
    private val today: () -> LocalDate,
) {
    public val pack: ChallengePack get() = packOf(store.progress.value)

    public suspend fun open(challenge: Challenge) {
        change(challenge) { if (it.isFinished && it.finishedOn != today()) ReviewState() else it }
    }

    public suspend fun pick(challenge: Challenge, lines: IntRange, why: String): Boolean {
        val isRight = Grader.check(challenge, lines)
        store.update { progress ->
            val state = progress.stateOf(challenge.id)
            if (state.isFinished) return@update progress
            val told = state.withAnswer(why)
            if (isRight) {
                progress.finished(challenge, told.copy(isSolved = true))
            } else {
                progress.with(challenge.id, told.copy(wrong = state.wrong + 1))
            }
        }
        return isRight
    }

    public suspend fun answer(challenge: Challenge, text: String) {
        change(challenge) { it.withAnswer(text) }
    }

    public suspend fun giveUp(challenge: Challenge) {
        change(challenge) { if (it.isFinished) it else it.copy(gaveUp = true) }
    }

    public suspend fun openAnswer(challenge: Challenge): KnownIssue {
        giveUp(challenge)
        return reveal(challenge)
    }

    public suspend fun openHint(challenge: Challenge) {
        change(challenge) { if (it.isFinished || it.hints >= Hints.MAX) it else it.copy(hints = it.hints + 1) }
    }

    public suspend fun remove(challenge: Challenge) {
        store.update { progress ->
            val left = progress.copy(
                own = progress.own.filter { it.id != challenge.id },
                reviews = progress.reviews - challenge.id,
            )
            left.copy(plan = progress.plan?.let { replaced(it, left) })
        }
    }

    public suspend fun finish(challenge: Challenge) {
        store.update { progress ->
            val state = progress.stateOf(challenge.id)
            if (state.isFinished) progress else progress.finished(challenge, state)
        }
    }

    public suspend fun plan(): WeekPlan = checkNotNull(store.update { it.copy(plan = planIn(it)) }.plan)

    internal suspend fun nextHint(challenge: Challenge): String = hintAfter(store.read().stateOf(challenge.id), challenge)

    internal suspend fun takeHint(challenge: Challenge): String {
        var hint = ""
        change(challenge) {
            hint = hintAfter(it, challenge)
            it.copy(hints = it.hints + 1)
        }
        return hint
    }

    internal suspend fun checkReveal(challenge: Challenge) {
        requireReveal(store.read().stateOf(challenge.id))
    }

    internal suspend fun reveal(challenge: Challenge): KnownIssue {
        store.update { progress ->
            val state = progress.stateOf(challenge.id)
            requireReveal(state)
            val revealed = state.copy(isRevealed = true)
            if (state.isFinished) progress.with(challenge.id, revealed) else progress.finished(challenge, revealed)
        }
        return checkNotNull(challenge.issue)
    }

    internal suspend fun checkPoint(challenge: Challenge, pointId: String, quote: String) {
        requirePoint(challenge, store.read().stateOf(challenge.id), pointId, quote)
    }

    internal suspend fun mark(challenge: Challenge, pointId: String, quote: String) {
        change(challenge) {
            requirePoint(challenge, it, pointId, quote)
            it.copy(points = it.points + (pointId to quote))
        }
    }

    internal suspend fun daysBefore(changes: List<PlanChange>): List<PlanDay> {
        val plan = planIn(store.read())
        changed(plan, changes, pack)
        return changes.map { change -> plan.days.first { it.date == change.day } }
    }

    internal suspend fun changePlan(changes: List<PlanChange>): WeekPlan =
        checkNotNull(store.update { it.copy(plan = changed(planIn(it), changes, packOf(it))) }.plan)

    private suspend fun change(challenge: Challenge, next: (ReviewState) -> ReviewState) {
        store.update { it.with(challenge.id, next(it.stateOf(challenge.id))) }
    }

    private fun ReviewState.withAnswer(text: String): ReviewState {
        val added = text.trim()
        return if (added.isEmpty()) this else copy(answer = if (answer.isEmpty()) added else "$answer\n$added")
    }

    private fun Progress.finished(challenge: Challenge, state: ReviewState): Progress {
        val score = if (challenge.kind == ChallengeKind.DESIGN) {
            Grader.designScore(state.points.size, challenge.rubric.size)
        } else {
            Grader.score(state.wrong, state.hints, state.isRevealed)
        }
        val attempt = Attempt(challenge.id, challenge.skill, today(), score, state.isRevealed)
        return with(challenge.id, state.copy(finishedOn = today())).copy(results = results + attempt)
    }

    private fun hintAfter(state: ReviewState, challenge: Challenge): String {
        if (state.isFinished) throw ToolInputError("already_solved", "This challenge is over.")
        return challenge.issue?.hints?.getOrNull(state.hints)
            ?: throw ToolInputError("no_more_hints", "Both hints were used.")
    }

    private fun requireReveal(state: ReviewState) {
        if (!state.mayReveal) {
            throw ToolInputError("try_first", "The user must try two times or give up before the answer opens.")
        }
    }

    private fun requirePoint(challenge: Challenge, state: ReviewState, pointId: String, quote: String) {
        if (challenge.rubric.none { it.id == pointId }) {
            throw ToolInputError("unknown_point", "This challenge has no such point.")
        }
        if (state.isFinished) throw ToolInputError("already_finished", "This challenge is over.")
        if (quote.plain().length < SHORTEST_QUOTE) {
            throw ToolInputError("quote_too_short", "Quote at least $SHORTEST_QUOTE letters of the user's answer.")
        }
        if (quote.plain() !in state.answer.plain()) {
            throw ToolInputError("quote_not_found", "The user did not write that.")
        }
    }

    private fun String.plain(): String = lowercase().split(SPACES).filter { it.isNotEmpty() }.joinToString(" ")

    private fun packOf(progress: Progress): ChallengePack = builtIn + progress.own.map { it.toChallenge() }

    private fun planIn(progress: Progress): WeekPlan = progress.plan
        ?.takeIf { plan -> today() in plan.days.first().date..plan.days.last().date }
        ?.takeIf { plan -> plan.days.all { it.challengeId in packOf(progress) } }
        ?: Planner.week(today(), progress.results, packOf(progress))

    private fun replaced(plan: WeekPlan, progress: Progress): WeekPlan {
        val pack = packOf(progress)
        val fresh = Planner.week(plan.days.first().date, progress.results, pack).days.associateBy { it.date }
        return WeekPlan(plan.days.map { if (it.challengeId in pack) it else fresh.getValue(it.date) })
    }

    private fun changed(plan: WeekPlan, changes: List<PlanChange>, pack: ChallengePack): WeekPlan {
        val chosen = changes.associate { it.day to challengeFor(plan, it, pack) }
        return WeekPlan(plan.days.map { chosen[it.date]?.on(it.date) ?: it })
    }

    private fun challengeFor(plan: WeekPlan, change: PlanChange, pack: ChallengePack): Challenge {
        if (change.day < today()) throw ToolInputError("day_has_passed", "${change.day} has passed.")
        if (plan.days.none { it.date == change.day }) {
            throw ToolInputError("unknown_day", "The plan ends on ${plan.days.last().date}.")
        }
        val ofSkill = pack.challenges.filter { it.skill == change.skill }
        if (ofSkill.isEmpty()) {
            throw ToolInputError("unknown_skill", "The skills are ${pack.skills.joinToString()}.")
        }
        return ofSkill.filter { it.level == change.level }
            .minByOrNull { found ->
                plan.days.filter { it.challengeId == found.id }
                    .minOfOrNull { -ChronoUnit.DAYS.between(change.day, it.date).let(Math::abs) } ?: Long.MIN_VALUE
            }
            ?: throw ToolInputError(
                "unknown_level",
                "The levels of ${change.skill} are ${ofSkill.map { it.level }.distinct().sorted().joinToString()}.",
            )
    }

    private companion object {
        const val SHORTEST_QUOTE = 8
        val SPACES = Regex("\\s+")
    }
}
