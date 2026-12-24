package wasl.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

public sealed interface SheetState {
    public data object Closed : SheetState
    public data object Opening : SheetState
    public data class Open(val account: String?, val walletHost: String?) : SheetState
    public data class Lost(val code: String) : SheetState
}

public class SheetSession(
    private val system: String,
    private val tools: ToolHost,
    private val scope: CoroutineScope,
    private val post: (String) -> Unit,
    now: () -> Long,
    private val newEpoch: () -> String = ::randomEpoch,
    private val onRejected: (Decoded.Rejected) -> Unit = {},
) {
    private val current = MutableStateFlow<SheetState>(SheetState.Closed)
    private val rejections = RejectionLimit(now)
    private val calls = HashMap<Long, Job>()
    private var epoch: String? = null
    private var deadline: Job? = null

    public val state: StateFlow<SheetState> = current.asStateFlow()

    public fun opening() {
        disconnect(SheetState.Opening)
    }

    public fun channelReady() {
        disconnect(SheetState.Opening)
        rejections.reset()
        val page = newEpoch()
        epoch = page
        deadline = scope.launch {
            delay(ANSWER_TIMEOUT_MS)
            lost("channel_lost")
        }
        post(Protocol.encode(HostMessage.Init(page, system = system, tools = tools.specs().map(WireTool::of))))
    }

    public fun receive(raw: String) {
        when (val decoded = Protocol.decode(raw, epoch)) {
            is Decoded.Ok -> handle(decoded.message)
            is Decoded.Rejected -> {
                onRejected(decoded)
                if (rejections.isReached()) lost("bad_message")
            }
        }
    }

    public fun lost(code: String) {
        disconnect(SheetState.Lost(code))
    }

    public fun closed() {
        disconnect(SheetState.Closed)
    }

    private fun handle(message: PageMessage) {
        when (message) {
            is PageMessage.State -> {
                deadline?.cancel()
                current.value = SheetState.Open(message.account, message.walletHost)
            }
            is PageMessage.ToolRequest -> run(message)
            is PageMessage.Cancel -> calls.remove(message.id)?.cancel()
            else -> Unit
        }
    }

    private fun run(request: PageMessage.ToolRequest) {
        val page = request.epoch
        val call = ToolCall(TurnId("$page:${request.turnId.value}"), request.callId, request.name, request.args)
        calls[request.id]?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val result = tools.callWithCard(call)
            calls.remove(request.id)
            post(replyOf(page, request.id, result))
        }
        calls[request.id] = job
        job.start()
    }

    private fun disconnect(next: SheetState) {
        epoch = null
        deadline?.cancel()
        calls.values.toList().forEach(Job::cancel)
        calls.clear()
        current.value = next
    }

    private companion object {
        const val ANSWER_TIMEOUT_MS = 10_000L
    }
}
