package lgtm.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

public class ChallengePack(public val challenges: List<Challenge>) {
    private val byId = challenges.associateBy { it.id }

    init {
        require(challenges.isNotEmpty()) { "The pack is empty" }
        require(byId.size == challenges.size) { "Two challenges share one id" }
    }

    public val skills: List<String> = challenges.map { it.skill }.distinct()

    public fun find(id: String): Challenge = requireNotNull(byId[id]) { "There is no challenge named $id" }

    public operator fun contains(id: String): Boolean = id in byId

    public operator fun plus(added: List<Challenge>): ChallengePack =
        if (added.isEmpty()) this else ChallengePack(challenges + added)

    public companion object {
        public fun builtIn(language: Language = Language.EN): ChallengePack {
            val file = checkNotNull(ChallengePack::class.java.getResourceAsStream("/lgtm/pack.json"))
            val written = file.bufferedReader().use { Json.decodeFromString<List<WrittenChallenge>>(it.readText()) }
            return ChallengePack(written.map { it.readIn(language) })
        }
    }
}

@Serializable
private class WrittenText(private val en: String, private val ar: String) {
    fun readIn(language: Language): String = when (language) {
        Language.EN -> en
        Language.AR -> ar
    }
}

@Serializable
private class WrittenIssue(
    private val id: String,
    private val first: Int,
    private val last: Int,
    private val title: WrittenText,
    private val why: WrittenText,
    private val hints: List<WrittenText>,
) {
    fun readIn(language: Language): KnownIssue =
        KnownIssue(id, first..last, title.readIn(language), why.readIn(language), hints.map { it.readIn(language) })
}

@Serializable
private class WrittenPoint(private val id: String, private val title: WrittenText) {
    fun readIn(language: Language): RubricPoint = RubricPoint(id, title.readIn(language))
}

@Serializable
private class WrittenChallenge(
    private val id: String,
    private val kind: ChallengeKind,
    private val skill: String,
    private val level: Int,
    private val title: WrittenText,
    private val language: String,
    private val code: String = "",
    private val brief: WrittenText? = null,
    private val issue: WrittenIssue? = null,
    private val rubric: List<WrittenPoint> = emptyList(),
) {
    fun readIn(reader: Language): Challenge = Challenge(
        id = id,
        kind = kind,
        skill = skill,
        level = level,
        title = title.readIn(reader),
        language = language,
        code = brief?.readIn(reader) ?: code,
        issue = issue?.readIn(reader),
        rubric = rubric.map { it.readIn(reader) },
    )
}
