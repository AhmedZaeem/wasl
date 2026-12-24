package wasl.core

import kotlinx.serialization.json.JsonPrimitive

public interface PageTransport {
    public fun load()
    public fun post(message: String)
}

internal class RejectionLimit(private val now: () -> Long) {
    private val times = ArrayDeque<Long>()

    fun isReached(): Boolean {
        val time = now()
        times.addLast(time)
        while (time - times.first() >= WINDOW_MS) times.removeFirst()
        return times.size >= MAX_IN_WINDOW
    }

    fun reset() {
        times.clear()
    }

    private companion object {
        const val WINDOW_MS = 60_000L
        const val MAX_IN_WINDOW = 5
    }
}

internal fun replyOf(epoch: String, id: Long, result: ToolResult): String = try {
    Protocol.encode(messageOf(epoch, id, result))
} catch (_: MessageTooLarge) {
    Protocol.encode(messageOf(epoch, id, ToolErrors.resultTooLarge))
}

private fun messageOf(epoch: String, id: Long, result: ToolResult): HostMessage.Reply = when (result) {
    is ToolResult.Ok -> HostMessage.Reply(epoch, id, ok = true, value = JsonPrimitive(result.json))
    is ToolResult.Error ->
        HostMessage.Reply(epoch, id, ok = false, error = WireError(result.code, result.message))
}
