package lgtm.core

import kotlinx.serialization.Serializable

@Serializable
public data class OwnChallenge(
    val id: String,
    val skill: String,
    val level: Int,
    val title: String,
    val language: String,
    val code: String,
    val first: Int,
    val last: Int,
    val issue: String,
    val why: String,
    val hints: List<String>,
) {
    public fun toChallenge(): Challenge = Challenge(
        id = id,
        kind = ChallengeKind.BUG,
        skill = skill,
        level = level,
        title = title,
        language = language,
        code = code,
        issue = KnownIssue("own", first..last, issue, why, hints),
        isOwn = true,
    )
}
