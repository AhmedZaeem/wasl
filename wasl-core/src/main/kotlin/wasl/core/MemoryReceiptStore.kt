package wasl.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

public class MemoryReceiptStore : ReceiptStore {
    private data class Key(val turnId: TurnId, val callId: String)
    private data class Receipt(val call: ToolCall, val result: ToolResult.Ok)

    private val mutex = Mutex()
    private val receipts = HashMap<Key, Receipt>()

    override suspend fun find(call: ToolCall): ToolResult? = mutex.withLock { stored(call) }

    override suspend fun runOnce(call: ToolCall, block: suspend () -> ToolResult): ToolResult = mutex.withLock {
        stored(call) ?: block().also { result ->
            if (result is ToolResult.Ok) {
                receipts[Key(call.turnId, call.callId)] = Receipt(call, result)
            }
        }
    }

    private fun stored(call: ToolCall): ToolResult? {
        val receipt = receipts[Key(call.turnId, call.callId)] ?: return null
        return if (receipt.call == call) receipt.result else ToolErrors.notApproved
    }
}
