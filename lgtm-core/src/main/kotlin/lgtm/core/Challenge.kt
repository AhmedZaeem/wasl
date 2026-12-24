package lgtm.core

public enum class Language(public val code: String, public val englishName: String) {
    EN("en", "English"),
    AR("ar", "Arabic"),
}

public enum class ChallengeKind { REVIEW, BUG, DESIGN }

public data class KnownIssue(
    val id: String,
    val lines: IntRange,
    val title: String,
    val why: String,
    val hints: List<String>,
)

public data class RubricPoint(val id: String, val title: String)

public data class Challenge(
    val id: String,
    val kind: ChallengeKind,
    val skill: String,
    val level: Int,
    val title: String,
    val language: String,
    val code: String,
    val issue: KnownIssue? = null,
    val rubric: List<RubricPoint> = emptyList(),
    val isOwn: Boolean = false,
) {
    val lines: List<String> get() = code.lines()
}

public object Hints {
    public const val MAX: Int = 2
}
