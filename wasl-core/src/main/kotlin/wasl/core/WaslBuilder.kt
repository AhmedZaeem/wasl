package wasl.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@WaslDsl
public class WaslBuilder internal constructor() {
    private var writeInstructions: (suspend () -> String)? = null
    private val fixedTools = mutableListOf<NativeTool>()
    private val toolSources = mutableListOf<() -> List<NativeTool>>()

    public var instructions: String = ""
    public var sentQuestions: Int = 10
        set(value) {
            require(value >= 0) { "sentQuestions can't be negative" }
            field = value
        }
    public var keptQuestions: Int = 50
        set(value) {
            require(value > 0) { "keptQuestions must be 1 or more" }
            field = value
        }
    public var approvalTimeout: Duration = 10.minutes
        set(value) {
            require(value.isPositive()) { "approvalTimeout must be longer than zero" }
            field = value
        }
    public var allowedLinkHosts: List<String> = emptyList()
    public var receipts: ReceiptStore = MemoryReceiptStore()
    public var store: ChatStore? = null
    public var onStoreError: (Exception) -> Unit = {}

    public fun instructions(write: suspend () -> String) {
        writeInstructions = write
    }

    public fun tool(name: String, description: String, build: ToolBuilder.() -> Unit) {
        fixedTools += wasl.core.tool(name, description, build)
    }

    public fun tools(vararg tools: NativeTool) {
        fixedTools += tools
    }

    public fun tools(source: () -> List<NativeTool>) {
        toolSources += source
    }

    internal fun currentTools(): List<NativeTool> = fixedTools + toolSources.flatMap { it() }

    internal suspend fun currentInstructions(): String = writeInstructions?.invoke() ?: instructions
}
