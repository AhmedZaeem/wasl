package lgtm.core

import java.util.UUID
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import wasl.core.ApprovalCard
import wasl.core.CardRow
import wasl.core.Effect
import wasl.core.NativeTool
import wasl.core.ToolInputError
import wasl.core.ToolSpec

internal class WriteChallenge(
    private val desk: ReviewDesk,
    private val store: ProgressStore,
    private val language: Language,
    private val newId: () -> String = { "own-${UUID.randomUUID()}" },
) : NativeTool {
    override val spec = ToolSpec(
        name = "write_challenge",
        title = language.pick("New challenge", "تحدي جديد"),
        description = "Saves a new challenge that you wrote for the user. The code has exactly one problem and no " +
            "comment that points at it. problem_lines is copied from the code, whole lines, 1 to ${Grader.MAX_PICKED}. " +
            "The user sees a card with the title and decides. Skills in use: ${desk.pack.skills.joinToString()}. " +
            "Write title, problem, why and hints in ${language.englishName}. The title must not give the answer away.",
        inputSchema = schema(
            """{"type":"object","properties":{
                "title":{"type":"string","maxLength":$MAX_TITLE},
                "skill":{"type":"string","maxLength":20,"description":"One short lowercase English word"},
                "level":{"type":"integer","minimum":1,"maximum":3},
                "language":{"type":"string","maxLength":20,"description":"Programming language"},
                "code":{"type":"string","maxLength":$MAX_CODE,"description":"3 to $MAX_LINES lines"},
                "problem_lines":{"type":"string","maxLength":600},
                "problem":{"type":"string","maxLength":$MAX_PROBLEM},
                "why":{"type":"string","maxLength":$MAX_WHY},
                "hints":{"type":"array","minItems":${Hints.MAX},"maxItems":${Hints.MAX},
                    "items":{"type":"string","maxLength":$MAX_HINT}}
            },"required":["title","skill","level","language","code","problem_lines","problem","why","hints"],
            "additionalProperties":false}""",
        ),
        effect = Effect.WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        val written = read(args)
        check(written, store.read())
        return ApprovalCard(
            title = language.pick("Add this challenge?", "نضيف هالتحدي؟"),
            rows = listOf(
                CardRow(language.pick("Title", "العنوان"), null, written.title),
                CardRow(language.pick("Skill", "المهارة"), null, levelName(language, written.skill, written.level)),
                CardRow(
                    language.pick("Code", "الكود"),
                    null,
                    "${written.language}, ${language.pick("lines", "سطور")}: ${written.code.lines().size}",
                ),
                CardRow(
                    language.pick("Answer", "الحل"),
                    null,
                    language.pick("Hidden until you solve it", "مخفي لحد ما تحلّه"),
                ),
            ),
        )
    }

    override suspend fun run(args: JsonObject): JsonElement {
        val written = read(args)
        store.update {
            check(written, it)
            it.copy(own = it.own + written)
        }
        return buildJsonObject {
            put("id", written.id)
            put("title", written.title)
            put("skill", written.skill)
            put("level", written.level)
        }
    }

    private fun check(written: OwnChallenge, progress: Progress) {
        if (progress.own.any { it.code == written.code }) {
            throw ToolInputError("already_saved", "This challenge is already saved.")
        }
        if (progress.own.size >= MAX_OWN) {
            throw ToolInputError("too_many", "The user has $MAX_OWN written challenges and must delete one first.")
        }
    }

    private fun read(args: JsonObject): OwnChallenge {
        val code = plainCode(args.text("code", MAX_CODE))
        val lines = code.lines()
        if (lines.size !in MIN_LINES..MAX_LINES) {
            throw ToolInputError("bad_length", "The code must have $MIN_LINES to $MAX_LINES lines.")
        }
        if ("://" in code) throw ToolInputError("has_link", "The code must not have links.")
        if (GIVEAWAY.containsMatchIn(code)) {
            throw ToolInputError("gives_it_away", "Remove the comment that points at the problem.")
        }
        val problem = linesOf(args.text("problem_lines", 600), lines)
        if (problem.count() > Grader.MAX_PICKED) {
            throw ToolInputError("problem_too_long", "The problem can cover ${Grader.MAX_PICKED} lines at most.")
        }
        val skill = args.text("skill", 20).lowercase()
        if (!SKILL.matches(skill)) badArgs("skill must be a short English word.")
        val level = args.number("level")
        if (level !in 1..3) badArgs("level must be 1, 2 or 3.")
        return OwnChallenge(
            id = newId(),
            skill = skill,
            level = level,
            title = args.text("title", MAX_TITLE),
            language = args.text("language", 20),
            code = code,
            first = problem.first,
            last = problem.last,
            issue = args.text("problem", MAX_PROBLEM),
            why = args.text("why", MAX_WHY),
            hints = args.items("hints", Hints.MAX..Hints.MAX).map { hint ->
                (hint as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.length in 1..MAX_HINT }
                    ?: badArgs("Each hint must be a text of $MAX_HINT letters at most.")
            },
        )
    }

    private companion object {
        const val MAX_OWN = 100
        const val MAX_TITLE = 80
        const val MAX_CODE = 3_000
        const val MIN_LINES = 3
        const val MAX_LINES = 40
        const val MAX_PROBLEM = 120
        const val MAX_WHY = 600
        const val MAX_HINT = 200
        val SKILL = Regex("[a-z][a-z0-9+#. -]*")
        val GIVEAWAY = Regex("(//|#|--|/\\*).*\\b(bug|fixme|wrong|mistake|problem|issue)\\b", RegexOption.IGNORE_CASE)
    }
}
