package lgtm.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import wasl.core.ApprovalCard
import wasl.core.CardRow
import wasl.core.Effect
import wasl.core.NativeTool
import wasl.core.ToolSpec

public fun reviewTools(challenge: Challenge, desk: ReviewDesk, language: Language = Language.EN): List<NativeTool> =
    if (challenge.kind == ChallengeKind.DESIGN) {
        listOf(MarkPoint(challenge, desk, language), ChangePlan(desk, language))
    } else {
        listOf(GetHint(challenge, desk, language), RevealIssue(challenge, desk, language), ChangePlan(desk, language))
    }

internal fun planTool(desk: ReviewDesk, language: Language): NativeTool = ChangePlan(desk, language)

private class GetHint(
    private val challenge: Challenge,
    private val desk: ReviewDesk,
    language: Language,
) : NativeTool {
    override val spec = ToolSpec(
        name = "get_hint",
        title = language.pick("Hint", "تلميح"),
        description = "Opens the next hint. A challenge has ${Hints.MAX} hints and each costs 20 points, " +
            "so call this only when the user asks for a hint.",
        inputSchema = schema("""{"type":"object","properties":{},"additionalProperties":false}"""),
        effect = Effect.SILENT_WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        desk.nextHint(challenge)
        return ApprovalCard(spec.title, emptyList())
    }

    override suspend fun run(args: JsonObject): JsonElement {
        val hint = desk.takeHint(challenge)
        return buildJsonObject { put("hint", hint) }
    }
}

private class RevealIssue(
    private val challenge: Challenge,
    private val desk: ReviewDesk,
    language: Language,
) : NativeTool {
    override val spec = ToolSpec(
        name = "reveal_issue",
        title = language.pick("The answer", "الحل"),
        description = "Opens the answer. It works after the user solves the challenge, tries two times or gives up. " +
            "If the challenge is not solved, its score becomes 0.",
        inputSchema = schema("""{"type":"object","properties":{},"additionalProperties":false}"""),
        effect = Effect.SILENT_WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        desk.checkReveal(challenge)
        return ApprovalCard(spec.title, emptyList())
    }

    override suspend fun run(args: JsonObject): JsonElement {
        val issue = desk.reveal(challenge)
        return buildJsonObject {
            put("first_line", issue.lines.first)
            put("last_line", issue.lines.last)
            put("title", issue.title)
            put("why", issue.why)
        }
    }
}

private class MarkPoint(
    private val challenge: Challenge,
    private val desk: ReviewDesk,
    language: Language,
) : NativeTool {
    override val spec = ToolSpec(
        name = "mark_point",
        title = language.pick("Point", "نقطة"),
        description = "Marks one point of the rubric as covered. quote must be copied from the user's own answer.",
        inputSchema = schema(
            """{"type":"object","properties":{
                "point_id":{"type":"string","enum":[${challenge.rubric.joinToString { "\"${it.id}\"" }}]},
                "quote":{"type":"string","minLength":8,"maxLength":300}
            },"required":["point_id","quote"],"additionalProperties":false}""",
        ),
        effect = Effect.SILENT_WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        desk.checkPoint(challenge, args.point(), args.quote())
        return ApprovalCard(spec.title, emptyList())
    }

    override suspend fun run(args: JsonObject): JsonElement {
        desk.mark(challenge, args.point(), args.quote())
        return buildJsonObject {
            put("point", challenge.rubric.first { it.id == args.point() }.title)
            put("quote", args.quote())
        }
    }

    private fun JsonObject.point() = text("point_id", max = 40)
    private fun JsonObject.quote() = text("quote", max = 300)
}

private class ChangePlan(private val desk: ReviewDesk, private val language: Language) : NativeTool {
    private val dates = DateTimeFormatter.ofPattern(
        language.pick("EEEE, d MMMM", "EEEE، d MMMM"),
        Locale.forLanguageTag(language.code),
    )

    override val spec = ToolSpec(
        name = "change_plan",
        title = language.pick("Change the plan", "تعديل الخطة"),
        description = "Changes days of the user's week plan. The user sees a card and decides. " +
            "Skills and levels: " + desk.pack.challenges.map { "${it.skill} ${it.level}" }.distinct().joinToString() + ".",
        inputSchema = schema(
            """{"type":"object","properties":{
                "changes":{"type":"array","minItems":1,"maxItems":7,"items":{"type":"object","properties":{
                    "day":{"type":"string","description":"YYYY-MM-DD, today or later"},
                    "skill":{"type":"string","enum":[${desk.pack.skills.joinToString { "\"$it\"" }}]},
                    "level":{"type":"integer"}
                },"required":["day","skill","level"],"additionalProperties":false}},
                "reason":{"type":"string","maxLength":120}
            },"required":["changes","reason"],"additionalProperties":false}""",
        ),
        effect = Effect.WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        val changes = args.changes()
        val before = desk.daysBefore(changes)
        return ApprovalCard(
            title = args.text("reason", max = 120),
            rows = changes.zip(before) { change, day ->
                CardRow(change.day.format(dates), name(day.skill, day.level), name(change.skill, change.level))
            },
        )
    }

    override suspend fun run(args: JsonObject): JsonElement {
        val plan = desk.changePlan(args.changes())
        return buildJsonObject {
            putJsonArray("plan") {
                for (day in plan.days) {
                    addJsonObject {
                        put("day", day.date.toString())
                        put("skill", day.skill)
                        put("level", day.level)
                    }
                }
            }
        }
    }

    private fun name(skill: String, level: Int) = levelName(language, skill, level)

    private fun JsonObject.changes(): List<PlanChange> {
        val changes = items("changes", 1..7).map { item ->
            val change = item as? JsonObject ?: badArgs("Each change must be an object.")
            PlanChange(change.day(), change.text("skill", max = 40), change.number("level"))
        }
        if (changes.distinctBy { it.day }.size < changes.size) badArgs("Each day can change once.")
        return changes
    }

    private fun JsonObject.day(): LocalDate = try {
        LocalDate.parse(text("day", max = 10))
    } catch (_: DateTimeParseException) {
        badArgs("day must look like 2026-12-24.")
    }
}

internal fun Language.pick(english: String, arabic: String): String = when (this) {
    Language.EN -> english
    Language.AR -> arabic
}

internal fun schema(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

internal fun levelName(language: Language, skill: String, level: Int): String =
    language.pick("$skill, level $level", "مستوى $level، $skill")
