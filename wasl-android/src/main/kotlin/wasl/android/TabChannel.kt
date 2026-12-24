package wasl.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import wasl.core.BridgeEngine
import wasl.core.Decoded
import wasl.core.EngineConfig
import wasl.core.PageTransport
import wasl.core.ToolHost

internal class TabChannel(
    private val origin: String,
    config: EngineConfig,
    tools: ToolHost,
    private val browser: SheetBrowser,
    private val scope: CoroutineScope,
    now: () -> Long,
    onRejected: (Decoded.Rejected) -> Unit,
) : SheetEvents {
    private val transport = object : PageTransport {
        override fun load() = Unit

        override fun post(message: String) {
            if (browser.post(message)) return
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

    val engine = BridgeEngine(config, tools, scope, transport, now, onRejected = onRejected, restarts = false)
    val isVisible: StateFlow<Boolean> = visible.asStateFlow()

    fun open() {
        isOpen = true
        isLinked = null
        isLoaded = false
        isAsked = false
        engine.start()
        if (!browser.open(this)) lost("browser_missing")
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
            SheetEvent.SHOWN -> visible.value = true
            SheetEvent.HIDDEN -> visible.value = false
        }
    }

    override fun channelReady() {
        isAsked = false
    }

    override fun message(text: String, from: String?) {
        if (isOpen && isLinked == true && (from == null || from == origin)) engine.receive(text)
    }

    override fun laidOut(height: Int, hasRoom: Boolean) = Unit

    override fun disconnected() = lost("channel_lost")

    override fun refused() = lost("browser_missing")

    private fun connect() {
        if (isLinked != true || !isLoaded || isAsked) return
        isAsked = true
        if (!browser.requestChannel()) lost("channel_lost")
    }

    private fun lost(code: String) {
        isAsked = false
        engine.pageGone(code)
    }
}
