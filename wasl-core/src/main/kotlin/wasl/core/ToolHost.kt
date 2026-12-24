package wasl.core

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive

public object ToolErrors {
    public val notApproved: ToolResult.Error =
        ToolResult.Error("not_approved", "The user has not approved this action, so it did not run.")
    public val declined: ToolResult.Error =
        ToolResult.Error("declined", "The user declined this action, so it did not run.")
    public val toolFailed: ToolResult.Error =
        ToolResult.Error("tool_failed", "The tool failed and its outcome is unknown.")

    public val toolTimeout: ToolResult.Error =
        ToolResult.Error("tool_timeout", "The tool took too long and its outcome is unknown.")
    public val resultTooLarge: ToolResult.Error =
        ToolResult.Error("result_too_large", "The tool ran, but its result is too large to read.")

    public fun unknownTool(name: String): ToolResult.Error =
        ToolResult.Error("unknown_tool", "There is no tool named $name.")
}

public class ToolHost(
    private val grants: GrantStore,
    private val receipts: ReceiptStore,
    private val approver: Approver,
    private val tools: () -> List<NativeTool>,
) {
    public constructor(
        tools: List<NativeTool>,
        grants: GrantStore,
        receipts: ReceiptStore,
        approver: Approver,
    ) : this(grants, receipts, approver, { tools }) {
        specs()
    }

    public fun specs(): List<ToolSpec> = tools().map { it.spec }.also { specs ->
        require(specs.distinctBy { it.name }.size == specs.size) { "Two tools share one name" }
    }

    public suspend fun authorize(call: ToolCall): Boolean {
        val tool = toolNamed(call.name) ?: return true
        if (tool.spec.effect == Effect.READ) {
            return approver.ask(call, genericCard(tool.spec, call))
        }
        val card = try {
            tool.preview(call.args)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            return true
        }
        val approved = tool.spec.effect == Effect.SILENT_WRITE || approver.ask(call, card)
        if (approved) {
            grants.mint(call)
        }
        return approved
    }

    public suspend fun call(call: ToolCall): ToolResult {
        val tool = toolNamed(call.name) ?: return ToolErrors.unknownTool(call.name)
        if (tool.spec.effect == Effect.READ) {
            return run(tool, call)
        }
        return receipts.find(call)
            ?: inputErrorOf(tool, call)
            ?: receipts.runOnce(call) {
                if (grants.consume(call)) run(tool, call) else ToolErrors.notApproved
            }
    }

    public fun revoke(turnId: TurnId) {
        grants.revoke(turnId)
    }

    internal suspend fun needsAuthorization(call: ToolCall): Boolean {
        val tool = toolNamed(call.name) ?: return false
        return tool.spec.effect != Effect.READ && receipts.find(call) == null
    }

    private fun toolNamed(name: String): NativeTool? = tools().find { it.spec.name == name }

    private suspend fun run(tool: NativeTool, call: ToolCall): ToolResult = try {
        ToolResult.Ok(tool.run(call.args).toString())
    } catch (error: Exception) {
        errorOf(error)
    }

    private suspend fun inputErrorOf(tool: NativeTool, call: ToolCall): ToolResult? = try {
        tool.preview(call.args)
        null
    } catch (error: Exception) {
        errorOf(error)
    }

    private suspend fun errorOf(error: Exception): ToolResult {
        currentCoroutineContext().ensureActive()
        return when (error) {
            is ToolInputError -> ToolResult.Error(error.code, error.message.orEmpty())
            else -> ToolErrors.toolFailed
        }
    }

    private fun genericCard(spec: ToolSpec, call: ToolCall): ApprovalCard = ApprovalCard(
        title = spec.title,
        rows = call.args.map { (name, value) ->
            CardRow(name, null, if (value is JsonPrimitive) value.content else value.toString())
        },
    )
}

public suspend fun ToolHost.callWithCard(call: ToolCall): ToolResult =
    if (needsAuthorization(call) && !authorize(call)) ToolErrors.declined else callInTime(call)

internal suspend fun ToolHost.callInTime(call: ToolCall): ToolResult =
    withTimeoutOrNull(TOOL_TIMEOUT_MS) { call(call) } ?: ToolErrors.toolTimeout

private const val TOOL_TIMEOUT_MS = 30_000L
