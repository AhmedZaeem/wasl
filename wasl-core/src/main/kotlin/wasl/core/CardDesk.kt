package wasl.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

public class OpenCard internal constructor(
    public val call: ToolCall,
    public val card: ApprovalCard,
) {
    internal val answer = CompletableDeferred<Boolean>()
}

public class CardDesk(private val timeoutMs: Long = 10 * 60_000) : Approver {
    private val oneAtATime = Mutex()
    private val current = MutableStateFlow<OpenCard?>(null)

    public val open: StateFlow<OpenCard?> = current.asStateFlow()

    override suspend fun ask(call: ToolCall, card: ApprovalCard): Boolean = oneAtATime.withLock {
        val shown = OpenCard(call, card)
        current.value = shown
        try {
            withTimeoutOrNull(timeoutMs) { shown.answer.await() } ?: false
        } finally {
            current.value = null
        }
    }

    public fun answer(card: OpenCard, approved: Boolean) {
        card.answer.complete(approved)
    }

    public fun dismiss() {
        current.value?.let { answer(it, approved = false) }
    }
}
