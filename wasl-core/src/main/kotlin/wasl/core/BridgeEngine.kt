package wasl.core

import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive

public data class EngineConfig(
    val model: String = "openrouter/free",
    val siteKey: String? = null,
    val linkHosts: List<String> = emptyList(),
)

public fun randomEpoch(): String {
    val bytes = ByteArray(16).also(SecureRandom()::nextBytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

public class BridgeEngine(
    private val config: EngineConfig,
    private val tools: ToolHost,
    private val scope: CoroutineScope,
    private val transport: PageTransport,
    private val now: () -> Long,
    private val newEpoch: () -> String = ::randomEpoch,
    private val onRejected: (Decoded.Rejected) -> Unit = {},
    private val restarts: Boolean = true,
    private val beforeReply: suspend () -> String? = { null },
) : AiEngine {
    private inner class Turn(val id: TurnId) {
        val events = Channel<TurnEvent>(Channel.UNLIMITED)
        val requests = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
        val jobs = HashMap<Long, Job>()
        var nextSeq = 0

        fun launch(id: Long, block: suspend () -> Unit) {
            val job = requests.launch(start = CoroutineStart.LAZY) {
                block()
                jobs.remove(id)
            }
            jobs.put(id, job)?.cancel()
            job.start()
        }
    }

    private val current = MutableStateFlow<EngineState>(EngineState.Loading)
    private val rejections = RejectionLimit(now)
    private val deaths = ArrayDeque<Long>()
    private var epoch: String? = null
    private var deadline: Job? = null
    private var turn: Turn? = null
    private var signInFailure: String? = null
    private var pings = 0L
    private val waitingPings = HashMap<Long, CompletableDeferred<Unit>>()
    private val decisions = MutableStateFlow(0)

    override val state: StateFlow<EngineState> = current.asStateFlow()
    public val openDecisions: StateFlow<Int> = decisions.asStateFlow()

    public fun start() {
        pageLoading()
        transport.load()
    }

    public fun pageLoading() {
        epoch = null
        rejections.reset()
        failTurn("engine_restarted", "The engine restarted")
        current.value = EngineState.Loading
        deadline?.cancel()
        deadline = scope.launch {
            delay(READY_TIMEOUT_MS)
            current.value = EngineState.Broken("engine_timeout")
        }
    }

    public fun pageGone(code: String) {
        failTurn(code, "The engine stopped")
        epoch = null
        deadline?.cancel()
        current.value = EngineState.Broken(code)
        val time = now()
        deaths.addLast(time)
        while (time - deaths.first() >= DEATH_WINDOW_MS) deaths.removeFirst()
        if (restarts && deaths.size < MAX_DEATHS) start()
    }

    public fun receive(raw: String) {
        when (val decoded = Protocol.decode(raw, epoch)) {
            is Decoded.Ok -> handle(decoded.message)
            is Decoded.Rejected -> reject(decoded)
        }
    }

    public fun reject(rejected: Decoded.Rejected) {
        onRejected(rejected)
        if (rejections.isReached()) pageGone("bad_message")
    }

    public fun signInEnded(failure: String) {
        signInFailure = failure
        post { HostMessage.CancelSignIn(it) }
    }

    public suspend fun pageAnswers(withinMs: Long): Boolean {
        val page = epoch ?: return false
        val id = ++pings
        val answer = CompletableDeferred<Unit>()
        waitingPings[id] = answer
        return try {
            transport.post(Protocol.encode(HostMessage.Ping(page, id)))
            withTimeoutOrNull(withinMs) { answer.await() } != null
        } finally {
            waitingPings.remove(id)
        }
    }

    public fun stopTurn(code: String, message: String) {
        val open = turn ?: return
        post { HostMessage.Stop(it, open.id) }
        failTurn(code, message)
    }

    override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
        val refusal = refusalOf(request)
        if (refusal != null) {
            emit(refusal)
            return@flow
        }
        val asked = Turn(request.turnId)
        turn = asked
        try {
            for (event in asked.events) emit(event)
        } finally {
            if (turn === asked) {
                post { HostMessage.Stop(it, asked.id) }
                end(asked)
            }
        }
    }

    override suspend fun signIn(account: String) {
        signInFailure = null
        post { HostMessage.SignIn(it, account) }
    }

    override suspend fun cancelSignIn() {
        post { HostMessage.CancelSignIn(it) }
    }

    override suspend fun signOut() {
        post { HostMessage.SignOut(it) }
    }

    private fun refusalOf(request: TurnRequest): TurnEvent.Failed? {
        val page = epoch
        if (turn != null) return TurnEvent.Failed("busy", "Another answer is still running")
        if (page == null || current.value !is EngineState.Ready) {
            return TurnEvent.Failed("site_not_connected", "No account is connected")
        }
        return try {
            transport.post(Protocol.encode(askOf(page, request)))
            null
        } catch (_: MessageTooLarge) {
            TurnEvent.Failed("conversation_too_long", "The conversation is too long")
        }
    }

    private fun askOf(page: String, request: TurnRequest) = HostMessage.Ask(
        epoch = page,
        turnId = request.turnId,
        system = request.system,
        history = request.history,
        userText = request.userText,
        tools = tools.specs().map(WireTool::of),
    )

    private fun handle(message: PageMessage) {
        when (message) {
            is PageMessage.Ready -> if (message.epoch != null && message.epoch == epoch) resume() else greet()
            is PageMessage.State -> current.value = stateOf(message)
            is PageMessage.Delta -> onTurn(message.turnId) { add(it, message) }
            is PageMessage.ToolStarted -> onTurn(message.turnId) {
                val call = ToolCall(message.turnId, message.callId, message.name, message.args)
                it.events.trySend(TurnEvent.ToolStarted(call))
            }
            is PageMessage.ApprovalAsk ->
                approve(message.id, ToolCall(message.turnId, message.callId, message.name, message.args))
            is PageMessage.ToolRequest ->
                run(message.id, ToolCall(message.turnId, message.callId, message.name, message.args))
            is PageMessage.Cancel -> turn?.jobs?.remove(message.id)?.cancel()
            is PageMessage.Done -> onTurn(message.turnId) { finish(it, message) }
            is PageMessage.Pong -> waitingPings[message.id]?.complete(Unit)
            is PageMessage.Failed -> onTurn(message.turnId) {
                it.events.trySend(TurnEvent.Failed(message.code, message.message))
                end(it)
            }
        }
    }

    private fun greet() {
        deadline?.cancel()
        failTurn("engine_restarted", "The engine restarted")
        epoch = newEpoch()
        current.value = EngineState.Loading
        post { HostMessage.Init(it, config.model, config.siteKey, config.linkHosts) }
    }

    private fun resume() = post { HostMessage.Resumed(it) }

    private fun stateOf(message: PageMessage.State): EngineState = when (message.status) {
        "connected" -> EngineState.Ready(message.provider.orEmpty(), message.model)
        "signingIn" -> EngineState.SigningIn(message.account.orEmpty())
        "checking", "connecting" -> EngineState.Loading
        else -> EngineState.NeedsAccount(message.failure ?: signInFailure, message.keyPage)
    }

    private fun add(turn: Turn, delta: PageMessage.Delta) {
        if (delta.seq != turn.nextSeq) return stopTurn("stream_gap", "A piece of the answer was lost")
        turn.nextSeq++
        turn.events.trySend(TurnEvent.Text(delta.text))
    }

    private fun finish(turn: Turn, done: PageMessage.Done) {
        if (done.lastSeq != turn.nextSeq - 1) return stopTurn("stream_gap", "A piece of the answer was lost")
        turn.events.trySend(TurnEvent.Done(done.added))
        end(turn)
    }

    private fun approve(id: Long, call: ToolCall) {
        val asked = turnOf(call) ?: return reply(id, approved = false)
        asked.launch(id) {
            decisions.value++
            try {
                val approved = tools.authorize(call)
                if (!approved) asked.events.trySend(TurnEvent.ToolFinished(call, ToolErrors.declined))
                val failure = beforeReply()
                if (failure == null) reply(id, approved) else stopTurn(failure, "The page does not answer")
            } finally {
                decisions.value--
            }
        }
    }

    private fun run(id: Long, call: ToolCall) {
        val asked = turnOf(call) ?: return post(id, ToolErrors.notApproved)
        asked.launch(id) {
            val result = tools.callInTime(call)
            asked.events.trySend(TurnEvent.ToolFinished(call, result))
            post(id, result)
        }
    }

    private fun reply(id: Long, approved: Boolean) {
        post { HostMessage.Reply(it, id, ok = true, value = JsonPrimitive(if (approved) "approve" else "decline")) }
    }

    private fun post(id: Long, result: ToolResult) {
        epoch?.let { transport.post(replyOf(it, id, result)) }
    }

    private fun post(message: (String) -> HostMessage) {
        epoch?.let { transport.post(Protocol.encode(message(it))) }
    }

    private fun turnOf(call: ToolCall): Turn? = turn?.takeIf { it.id == call.turnId }

    private fun onTurn(id: TurnId, action: (Turn) -> Unit) {
        turn?.takeIf { it.id == id }?.let(action)
    }

    private fun failTurn(code: String, message: String) {
        val open = turn ?: return
        open.events.trySend(TurnEvent.Failed(code, message))
        end(open)
    }

    private fun end(ended: Turn) {
        turn = null
        ended.requests.cancel()
        ended.events.close()
        tools.revoke(ended.id)
    }

    private companion object {
        const val READY_TIMEOUT_MS = 10_000L
        const val DEATH_WINDOW_MS = 60_000L
        const val MAX_DEATHS = 3
    }
}
