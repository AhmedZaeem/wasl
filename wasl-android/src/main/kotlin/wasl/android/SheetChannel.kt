package wasl.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import wasl.core.CardDesk
import wasl.core.SheetSession
import wasl.core.SheetState
import wasl.core.ToolHost

internal enum class SheetEvent { STARTED, FINISHED, FAILED, SHOWN, HIDDEN }

internal interface SheetEvents {
    fun verified(isLinked: Boolean)
    fun navigated(event: SheetEvent)
    fun channelReady()
    fun message(text: String, from: String?)
    fun laidOut(height: Int, hasRoom: Boolean)
    fun disconnected()
    fun refused()
}

internal interface SheetBrowser {
    fun open(events: SheetEvents): Boolean
    fun requestChannel(): Boolean
    fun post(text: String): Boolean
    fun close()
}

internal fun isFrom(origin: String, from: String?): Boolean =
    from == null || from == origin || from == "$origin/"

internal class SheetChannel(
    private val origin: String,
    system: String,
    tools: ToolHost,
    private val desk: CardDesk,
    private val browser: SheetBrowser,
    private val scope: CoroutineScope,
    now: () -> Long,
) : SheetEvents {
    private val session = SheetSession(system, tools, scope, ::post, now)
    private val covered = MutableStateFlow(0)
    private var tabHeight = 0
    private var problem: String? = null
    private var isLinked: Boolean? = null
    private var isLoaded = false
    private var isAsked = false
    private var isGreeting = false
    private var isTabVisible = false
    private var isHostVisible = false
    private var deadline: Job? = null
    private var hidden: Job? = null

    val state: StateFlow<SheetState> = session.state
    val coveredHeight: StateFlow<Int> = covered.asStateFlow()

    init {
        scope.launch {
            desk.open.collect { card ->
                if (card != null && !isHostVisible && isActive()) desk.answer(card, approved = false)
            }
        }
    }

    fun open() {
        if (isActive()) browser.close()
        tabHeight = 0
        problem = null
        isLinked = null
        isLoaded = false
        isAsked = false
        isTabVisible = false
        session.opening()
        limitWait()
        if (!browser.open(this)) block("browser_missing")
    }

    fun finished() {
        tabHidden()
        browser.close()
    }

    fun hostStarted() {
        isHostVisible = true
        hidden?.cancel()
    }

    fun hostStopped() {
        isHostVisible = false
        if (!isActive()) return
        desk.dismiss()
        hidden?.cancel()
        hidden = scope.launch {
            delay(HIDDEN_MS)
            if (isTabVisible) block(NOT_PARTIAL)
        }
    }

    override fun verified(isLinked: Boolean) {
        if (isLinked && this.isLinked == true) return
        this.isLinked = isLinked
        resume()
    }

    override fun navigated(event: SheetEvent) {
        when (event) {
            SheetEvent.STARTED -> if (isLoaded) pageGone("channel_lost")
            SheetEvent.FINISHED -> if (!isLoaded) {
                isLoaded = true
                connect()
            }
            SheetEvent.FAILED -> pageGone("page_failed")
            SheetEvent.SHOWN -> tabShown()
            SheetEvent.HIDDEN -> tabHidden()
        }
    }

    override fun channelReady() {
        if (!canConnect() || !isActive()) return
        isGreeting = true
        session.channelReady()
        val isUsable = isGreeting
        isGreeting = false
        if (isUsable) {
            isAsked = false
            deadline?.cancel()
        } else {
            session.opening()
        }
    }

    override fun message(text: String, from: String?) {
        if (isFrom(origin, from)) session.receive(text)
    }

    override fun laidOut(height: Int, hasRoom: Boolean) {
        tabHeight = height
        covered.value = height
        if (!hasRoom) {
            block(NOT_PARTIAL)
        } else if (problem == NOT_PARTIAL) {
            problem = null
            session.opening()
            resume()
        }
    }

    override fun disconnected() = block("channel_lost")

    override fun refused() = block("browser_missing")

    private fun tabShown() {
        val isBack = !isTabVisible && state.value == SheetState.Closed
        isTabVisible = true
        covered.value = tabHeight
        if (!isBack) return
        val known = problem
        if (known != null) session.lost(known) else connect()
    }

    private fun tabHidden() {
        isTabVisible = false
        isAsked = false
        covered.value = 0
        deadline?.cancel()
        hidden?.cancel()
        session.closed()
    }

    private fun pageGone(code: String) {
        isLoaded = false
        isAsked = false
        if (problem == null) lost(code)
    }

    private fun resume() {
        if (isLinked == false) block("site_not_linked") else connect()
    }

    private fun connect() {
        if (!canConnect()) return
        session.opening()
        isAsked = true
        limitWait()
        if (!browser.requestChannel()) lost("channel_lost")
    }

    private fun canConnect() = isLinked == true && isLoaded && problem == null

    private fun limitWait() {
        deadline?.cancel()
        deadline = scope.launch {
            delay(WAIT_MS)
            if (!isTabVisible || isAsked) lost("channel_lost")
        }
    }

    private fun block(code: String) {
        problem = code
        lost(code)
    }

    private fun lost(code: String) {
        isAsked = false
        deadline?.cancel()
        session.lost(code)
    }

    private fun post(text: String) {
        if (browser.post(text)) return
        if (isGreeting) isGreeting = false else lost("channel_lost")
    }

    private fun isActive() = state.value != SheetState.Closed

    private companion object {
        const val WAIT_MS = 10_000L
        const val HIDDEN_MS = 1_000L
        const val NOT_PARTIAL = "sheet_not_partial"
    }
}
