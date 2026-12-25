package wasl.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import wasl.core.BridgeEngine
import wasl.core.Decoded
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.PageTransport
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnRequest

internal interface TabApp {
    val isInFront: StateFlow<Boolean>
    val pageSleeps: Boolean get() = true

    fun showTab(): Boolean

    fun showApp()
}

internal class TabChannel(
    private val origin: String,
    config: EngineConfig,
    tools: ToolHost,
    private val browser: SheetBrowser,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    onRejected: (Decoded.Rejected) -> Unit,
    private val app: TabApp,
) : SheetEvents {
    private val transport = object : PageTransport {
        override fun load() = Unit

        override fun post(message: String) {
            if (browser.post(message) || isWaking || isGreeting) return
            scope.launch {
                yield()
                lost("channel_lost")
            }
        }
    }
    private val visible = MutableStateFlow(false)
    private var isOpen = false
    private var isLinked: Boolean? = null
    private var isLoaded = false
    private var isAsked = false
    private var isAsking = false
    private var isWaking = false
    private var isSilent = false
    private var isGreeting = false
    private var hiddenAt = 0L
    private val waking = Mutex()

    val engine = BridgeEngine(
        config = config,
        tools = tools,
        scope = scope,
        transport = transport,
        now = now,
        onRejected = onRejected,
        restarts = false,
        beforeReply = ::wake,
    )
    val isVisible: StateFlow<Boolean> = visible.asStateFlow()

    init {
        scope.launch {
            app.isInFront.collect { if (it && !app.pageSleeps) pingOnce() }
        }
    }

    fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
        if (isAsking) {
            emit(TurnEvent.Failed("busy", "Another answer is still running"))
            return@flow
        }
        isAsking = true
        val watch = scope.launch(start = CoroutineStart.LAZY) { watchPage() }
        try {
            val failure = if (engine.state.value is EngineState.Ready) wake() else null
            if (failure != null) {
                emit(TurnEvent.Failed(failure, "The page does not answer"))
            } else {
                watch.start()
                emitAll(engine.ask(request))
            }
        } finally {
            watch.cancel()
            isAsking = false
        }
    }

    fun open() {
        if (isOpen && engine.state.value !is EngineState.Broken && app.showTab()) return
        isOpen = true
        isLinked = null
        isLoaded = false
        isAsked = false
        engine.start()
        if (!browser.open(this)) lost("browser_missing")
    }

    fun showApp() {
        if (!isWaking) app.showApp()
    }

    fun finished() {
        if (!isOpen) return
        isOpen = false
        visible.value = false
        browser.close()
        engine.pageGone("tab_closed")
    }

    override fun verified(isLinked: Boolean) {
        if (isLinked && this.isLinked == true) return
        this.isLinked = isLinked
        if (isLinked) connect() else lost("site_not_linked")
    }

    override fun navigated(event: SheetEvent) {
        when (event) {
            SheetEvent.STARTED -> Unit
            SheetEvent.FINISHED -> {
                isLoaded = true
                connect()
            }
            SheetEvent.FAILED -> {
                isLoaded = false
                lost("page_failed")
            }
            SheetEvent.SHOWN -> {
                isSilent = false
                visible.value = true
            }
            SheetEvent.HIDDEN -> {
                if (visible.value) hiddenAt = now()
                visible.value = false
            }
        }
    }

    override fun channelReady() {
        isAsked = false
    }

    override fun message(text: String, from: String?) {
        if (isOpen && isLinked == true && isFrom(origin, from)) engine.receive(text)
    }

    override fun laidOut(height: Int, hasRoom: Boolean) = Unit

    override fun disconnected() = lost("channel_lost")

    override fun refused() = lost("browser_missing")

    private suspend fun wake(): String? = waking.withLock {
        if (visible.value) return null
        isWaking = true
        try {
            if (isAwake()) return null
            if (!app.showTab()) return SILENT
            var failure: String? = SILENT
            withTimeoutOrNull(WAKE_MS) { failure = firstAnswer() }
            return failure
        } finally {
            isWaking = false
            if (visible.value) app.showApp()
        }
    }

    private fun pingOnce() {
        isGreeting = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) { engine.pageAnswers(QUICK_PING_MS) }
        isGreeting = false
    }

    private suspend fun isAwake(): Boolean =
        !isSilent && !hasSleptLong() && engine.pageAnswers(QUICK_PING_MS)

    private fun hasSleptLong(): Boolean = app.pageSleeps && now() - hiddenAt >= LONG_HIDE_MS

    private suspend fun firstAnswer(): String? {
        var answers = 0
        while (answers < STEADY_ANSWERS) {
            val state = engine.state.value
            if (state is EngineState.Broken) return state.message
            val canAnswer = visible.value && state !is EngineState.Loading
            answers = if (canAnswer && engine.pageAnswers(WAKE_PING_MS)) answers + 1 else 0
            delay(RETRY_MS)
        }
        return null
    }

    private suspend fun watchPage() = coroutineScope {
        var wakes = 0
        combine(visible, app.isInFront, engine.openDecisions) { isVisible, isInFront, decisions ->
            !isVisible && isInFront && decisions == 0
        }
            .distinctUntilChanged()
            .collectLatest { isJudged ->
                while (isJudged) {
                    delay(PING_EVERY_MS)
                    if (!engine.pageAnswers(PING_MS)) {
                        isSilent = true
                        val mayWake = wakes++ < MAX_WAKES
                        this@coroutineScope.launch {
                            val failure = if (mayWake) wake() else SILENT
                            if (failure != null) engine.stopTurn(failure, "The page does not answer")
                        }
                        awaitCancellation()
                    }
                }
            }
    }

    private fun connect() {
        if (isLinked != true || !isLoaded || isAsked) return
        isAsked = true
        if (!browser.requestChannel()) lost("channel_lost")
    }

    private fun lost(code: String) {
        isAsked = false
        engine.pageGone(code)
    }

    private companion object {
        const val SILENT = "page_silent"
        const val LONG_HIDE_MS = 50_000L
        const val QUICK_PING_MS = 2_000L
        const val WAKE_PING_MS = 500L
        const val STEADY_ANSWERS = 2
        const val RETRY_MS = 200L
        const val WAKE_MS = 20_000L
        const val PING_EVERY_MS = 10_000L
        const val PING_MS = 5_000L
        const val MAX_WAKES = 3
    }
}
