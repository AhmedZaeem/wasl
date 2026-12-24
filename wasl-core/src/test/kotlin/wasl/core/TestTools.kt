package wasl.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal fun specOf(name: String, effect: Effect) = ToolSpec(
    name = name,
    title = "Title of $name",
    description = "Describes $name",
    inputSchema = buildJsonObject { put("type", "object") },
    effect = effect,
)

internal class NoteTool(
    name: String,
    effect: Effect,
    private val beforeRun: suspend () -> Unit = {},
) : NativeTool {
    val written = mutableListOf<String>()

    override val spec = specOf(name, effect)

    override suspend fun preview(args: JsonObject): ApprovalCard =
        ApprovalCard("Write a note", listOf(CardRow("note", null, textOf(args))))

    override suspend fun run(args: JsonObject): JsonElement {
        beforeRun()
        written += textOf(args)
        return JsonPrimitive("wrote ${written.size}")
    }

    private fun textOf(args: JsonObject): String =
        args["text"]?.jsonPrimitive?.content ?: throw ToolInputError("invalid_input", "text is missing")
}

internal class RecordingApprover(var answer: Boolean = true) : Approver {
    val cards = mutableListOf<ApprovalCard>()

    override suspend fun ask(call: ToolCall, card: ApprovalCard): Boolean {
        cards += card
        return answer
    }
}

internal fun callOf(name: String, text: String? = "hello", callId: String = "c1", turn: String = "t1") = ToolCall(
    turnId = TurnId(turn),
    callId = callId,
    name = name,
    args = buildJsonObject { if (text != null) put("text", text) },
)
