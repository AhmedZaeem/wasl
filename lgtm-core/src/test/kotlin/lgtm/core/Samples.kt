package lgtm.core

import java.time.LocalDate

internal val TODAY: LocalDate = LocalDate.of(2026, 12, 23)

internal fun challenge(
    id: String,
    lines: IntRange = 2..3,
    skill: String = "kotlin",
    level: Int = 1,
): Challenge = Challenge(
    id = id,
    kind = ChallengeKind.REVIEW,
    skill = skill,
    level = level,
    title = id,
    language = "kotlin",
    code = (1..10).joinToString("\n") { "line $it" },
    issue = KnownIssue("i1", lines, "The title of the issue", "The reason", listOf("First hint", "Second hint")),
)

internal val DESIGN: Challenge = Challenge(
    id = "design",
    kind = ChallengeKind.DESIGN,
    skill = "design",
    level = 2,
    title = "Offline comments",
    language = "text",
    code = "Send comments offline.",
    rubric = listOf(RubricPoint("outbox", "Saved first"), RubricPoint("client_id", "One id")),
)
