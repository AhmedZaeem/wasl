package lgtm.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import wasl.core.ApprovalCard
import wasl.core.Effect
import wasl.core.NativeTool
import wasl.core.ToolInputError
import wasl.core.ToolSpec

internal class SubmitReview(
    private val snippet: Snippet,
    private val desk: SnippetDesk,
    language: Language,
) : NativeTool {
    override val spec = ToolSpec(
        name = "submit_review",
        title = language.pick("Review", "المراجعة"),
        description = "Shows your review on the user's code and replaces the earlier one. verdict is lgtm when nothing " +
            "must change, otherwise changes. Each note has quote, whole lines copied from the code. weight is must for " +
            "a real bug or a security hole, should for a clear improvement and nit for taste. " +
            "Write summary, title and why in ${language.englishName}.",
        inputSchema = schema(
            """{"type":"object","properties":{
                "verdict":{"type":"string","enum":["lgtm","changes"]},
                "summary":{"type":"string","maxLength":400},
                "notes":{"type":"array","maxItems":$MAX_NOTES,"items":{"type":"object","properties":{
                    "quote":{"type":"string","maxLength":1000},
                    "weight":{"type":"string","enum":["must","should","nit"]},
                    "title":{"type":"string","maxLength":120},
                    "why":{"type":"string","maxLength":600}
                },"required":["quote","weight","title","why"],"additionalProperties":false}}
            },"required":["verdict","summary","notes"],"additionalProperties":false}""",
        ),
        effect = Effect.SILENT_WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard {
        read(args)
        return ApprovalCard(spec.title, emptyList())
    }

    override suspend fun run(args: JsonObject): JsonElement {
        val verdict = read(args)
        desk.judge(snippet.id, verdict)
        return buildJsonObject {
            put("is_good", verdict.isGood)
            put("summary", verdict.summary)
            putJsonArray("notes") {
                for (note in verdict.notes) {
                    addJsonObject {
                        put("first_line", note.first)
                        put("last_line", note.last)
                        put("title", note.title)
                    }
                }
            }
        }
    }

    private fun read(args: JsonObject): Verdict {
        val isGood = when (args.text("verdict", 10)) {
            "lgtm" -> true
            "changes" -> false
            else -> badArgs("verdict must be lgtm or changes.")
        }
        val notes = args.items("notes", 0..MAX_NOTES).map { item ->
            val note = item as? JsonObject ?: badArgs("Each note must be an object.")
            val lines = linesOf(note.text("quote", 1000), snippet.lines)
            Note(lines.first, lines.last, note.weight(), note.text("title", 120), note.text("why", 600))
        }
        if (isGood && notes.any { it.weight == Weight.MUST }) {
            throw ToolInputError("verdict_mismatch", "A note that must change cannot come with lgtm.")
        }
        return Verdict(isGood, args.text("summary", 400), notes.sortedWith(compareBy(Note::first, Note::weight)))
    }

    private fun JsonObject.weight(): Weight {
        val name = text("weight", 10)
        return Weight.entries.find { it.name.equals(name, ignoreCase = true) }
            ?: badArgs("weight must be must, should or nit.")
    }

    private companion object {
        const val MAX_NOTES = 12
    }
}
