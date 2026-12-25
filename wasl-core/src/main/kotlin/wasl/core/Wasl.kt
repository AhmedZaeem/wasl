package wasl.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

public sealed interface WaslConnection {
    public data object Off : WaslConnection
    public data object Unavailable : WaslConnection
    public data object Connecting : WaslConnection
    public data class Connected(val provider: String, val model: String?) : WaslConnection
    public data class Failed(val code: String) : WaslConnection
}

public class WaslException(public val code: String, message: String) : Exception(message)

public interface WaslLink : AutoCloseable {
    public val engine: AiEngine
    public val isAvailable: Boolean get() = true
    public val isAlwaysOn: Boolean get() = false
    public fun open()
    public fun showApp()
}

public class WaslSetup internal constructor(
    public val tools: ToolHost,
    public val allowedLinkHosts: List<String>,
)

public class Wasl(
    scope: CoroutineScope,
    configure: WaslBuilder.() -> Unit,
    link: (WaslSetup) -> WaslLink,
) : AutoCloseable {
    private val options = WaslBuilder().apply(configure)
    private val scope = scope + SupervisorJob(scope.coroutineContext[Job])
    private val desk = CardDesk(options.approvalTimeout.inWholeMilliseconds)
    private val turns = Mutex()
    private var hasTools = true
    private val tools = ToolHost(GrantStore(::elapsedMs), options.receipts, desk) {
        if (hasTools) options.currentTools() else emptyList()
    }

    public val link: WaslLink = link(WaslSetup(tools, options.allowedLinkHosts))

    private val engine = object : AiEngine by this.link.engine {
        override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
            turns.withLock { emitAll(this@Wasl.link.engine.ask(request)) }
        }
    }
    private val isWanted = MutableStateFlow(this.link.isAlwaysOn)
    private val isAvailable = MutableStateFlow(this.link.isAvailable)
    private var starting: Job? = null
    private var lastText: String? = null

    public val controller: ChatController = ChatController(engine, this.scope, desk)
    public val chat: StateFlow<ChatUi> get() = controller.ui
    public val connection: StateFlow<WaslConnection> =
        combine(isWanted, isAvailable, this.link.engine.state, ::connectionOf).stateIn(
            this.scope,
            SharingStarted.Eagerly,
            connectionOf(isWanted.value, isAvailable.value, this.link.engine.state.value),
        )

    private val restoring: Job = this.scope.launch { options.store?.let { restoreFrom(it) } }

    init {
        tools.specs()
        this.scope.launch {
            this@Wasl.link.engine.state.map { it is EngineState.Ready }.distinctUntilChanged().collect { isReady ->
                if (isReady && isWanted.value && !this@Wasl.link.isAlwaysOn) this@Wasl.link.showApp()
            }
        }
    }

    public fun connect() {
        refresh()
        if (!isAvailable.value) return
        isWanted.value = true
        link.open()
    }

    public fun disconnect() {
        stop()
        isWanted.value = link.isAlwaysOn
        scope.launch { link.engine.signOut() }
    }

    public fun refresh() {
        isAvailable.value = link.isAvailable
    }

    public fun send(text: String) {
        val question = text.trim()
        if (question.isEmpty()) return
        start {
            lastText = question
            controller.send(requestOf(question))
        }
    }

    public fun retry() {
        val question = lastText ?: return
        start { controller.retry(requestOf(question)) }
    }

    public fun stop() {
        starting?.cancel()
        controller.stop()
    }

    public fun clear() {
        stop()
        lastText = null
        controller.replace(emptyList())
    }

    public fun answerCard(card: OpenCard, approved: Boolean): Unit = controller.answerCard(card, approved)

    public fun titleOf(call: ToolCall): String =
        options.currentTools().find { it.spec.name == call.name }?.spec?.title ?: call.name

    public suspend fun ask(prompt: String, instructions: String = ""): String {
        if (!turns.tryLock()) throw WaslException("busy", "Another answer is still running")
        hasTools = false
        try {
            return collectText(TurnRequest(newTurn(), instructions, emptyList(), prompt))
        } finally {
            hasTools = true
            turns.unlock()
        }
    }

    override fun close() {
        stop()
        link.close()
        scope.cancel()
    }

    private suspend fun collectText(request: TurnRequest): String {
        val text = StringBuilder()
        var isDone = false
        link.engine.ask(request).collect { event ->
            when (event) {
                is TurnEvent.Text -> text.append(event.delta)
                is TurnEvent.Failed -> throw WaslException(event.code, event.message)
                is TurnEvent.Done -> isDone = true
                is TurnEvent.ToolStarted, is TurnEvent.ToolFinished -> Unit
            }
        }
        if (!isDone) throw WaslException("answer_interrupted", "The answer was interrupted")
        return text.toString()
    }

    private fun start(action: suspend () -> Unit) {
        if (starting?.isActive == true || chat.value.isAnswering) return
        starting = scope.launch {
            restoring.join()
            action()
        }
    }

    private suspend fun requestOf(text: String) = TurnRequest(
        turnId = newTurn(),
        system = options.currentInstructions(),
        history = chat.value.transcript.lastQuestions(options.sentQuestions),
        userText = text,
    )

    private suspend fun restoreFrom(store: ChatStore) {
        val saved = guarded { store.load() }.orEmpty()
        if (saved.isNotEmpty()) controller.replace(saved)
        scope.launch {
            chat.map { it.transcript }.distinctUntilChanged().drop(1).collect { messages ->
                guarded { store.save(messages.lastQuestions(options.keptQuestions)) }
            }
        }
    }

    private suspend fun <T> guarded(action: suspend () -> T): T? = try {
        action()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        options.onStoreError(error)
        null
    }

    public companion object {
        public fun demo(
            scope: CoroutineScope,
            script: DemoScript,
            configure: WaslBuilder.() -> Unit = {},
        ): Wasl = Wasl(scope, configure) { setup -> DemoLink(setup.tools, script) }
    }
}

private fun newTurn() = TurnId(UUID.randomUUID().toString())

private fun elapsedMs(): Long = System.nanoTime() / 1_000_000

private fun connectionOf(isWanted: Boolean, isAvailable: Boolean, state: EngineState): WaslConnection = when {
    isWanted && state is EngineState.Ready -> WaslConnection.Connected(state.providerName, state.model)
    !isAvailable -> WaslConnection.Unavailable
    !isWanted -> WaslConnection.Off
    state is EngineState.Broken -> WaslConnection.Failed(state.message)
    state is EngineState.NeedsAccount && state.failure != null -> WaslConnection.Failed(state.failure)
    else -> WaslConnection.Connecting
}
