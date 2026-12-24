package lgtm.core

public object Grader {
    public const val MAX_PICKED: Int = 5

    public fun check(challenge: Challenge, picked: IntRange): Boolean {
        val issue = requireNotNull(challenge.issue) { "${challenge.id} has no line to find" }
        return picked.count() in 1..MAX_PICKED &&
            picked.first <= issue.lines.last &&
            issue.lines.first <= picked.last
    }

    public fun score(wrong: Int, hints: Int, revealed: Boolean): Int =
        if (revealed) 0 else (100 - 20 * hints - 10 * wrong).coerceAtLeast(20)

    public fun designScore(marked: Int, points: Int): Int = 100 * marked / points
}
