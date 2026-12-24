package wasl.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

public enum class Effect { READ, SILENT_WRITE, WRITE }

public data class ToolSpec(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonObject,
    val effect: Effect,
)

@Serializable
@JvmInline
public value class TurnId(public val value: String)

public data class ToolCall(
    val turnId: TurnId,
    val callId: String,
    val name: String,
    val args: JsonObject,
)

public data class CardRow(val label: String, val before: String?, val after: String)

public data class ApprovalCard(
    val title: String,
    val rows: List<CardRow>,
    val irreversible: Boolean = false,
)

public class ToolInputError(public val code: String, message: String) : Exception(message)

public interface NativeTool {
    public val spec: ToolSpec
    public suspend fun preview(args: JsonObject): ApprovalCard
    public suspend fun run(args: JsonObject): JsonElement
}

public sealed interface ToolResult {
    public data class Ok(val json: String) : ToolResult
    public data class Error(val code: String, val message: String) : ToolResult
}

public fun interface Approver {
    public suspend fun ask(call: ToolCall, card: ApprovalCard): Boolean
}

public interface ReceiptStore {
    public suspend fun find(call: ToolCall): ToolResult?
    public suspend fun runOnce(call: ToolCall, block: suspend () -> ToolResult): ToolResult
}
