package wasl.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import wasl.core.AiEngine
import wasl.core.BridgeEngine
import wasl.core.Decoded
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.PagePolicy
import wasl.core.PageTransport
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnRequest

@MainThread
public class WebViewAiEngine internal constructor(
    context: Context,
    internal val config: WaslConfig,
    tools: ToolHost,
    scope: CoroutineScope,
    onRejected: (Decoded.Rejected) -> Unit,
    now: () -> Long,
    private val isSupported: Boolean,
    private val attach: (WebView, BridgeGate) -> Unit,
) : AiEngine {
    public constructor(
        context: Context,
        config: WaslConfig,
        tools: ToolHost,
        scope: CoroutineScope,
        onRejected: (Decoded.Rejected) -> Unit = {},
    ) : this(
        context = context,
        config = config,
        tools = tools,
        scope = scope,
        onRejected = onRejected,
        now = SystemClock::elapsedRealtime,
        isSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER),
        attach = { view, gate ->
            WebViewCompat.addWebMessageListener(view, BridgeGate.NAME, setOf(config.origin), gate)
        },
    )

    private val app = context.applicationContext
    private val policy = PagePolicy(hasSiteKey = config.siteKey != null)
    private val client = LockedWebViewClient(
        policy = policy,
        host = config.host,
        assets = PinnedAssets(app.assets, config, policy),
        egress = EgressGate(policy.egressHosts + config.host),
        onSignIn = ::openIfAsked,
        onGone = ::lose,
    )
    private val transport = object : PageTransport {
        override fun load() {
            discard()
            open(config.callback)
        }

        override fun post(message: String) {
            reply?.postMessage(message)
        }
    }
    private val bridge = BridgeEngine(
        config = EngineConfig(config.model, config.siteKey, config.linkHosts),
        tools = tools,
        scope = scope + Dispatchers.Main.immediate,
        transport = transport,
        now = now,
        onRejected = onRejected,
    )
    private val views = MutableStateFlow<WebView?>(null)
    private var reply: JavaScriptReplyProxy? = null
    private var isSignInAsked = false

    internal val webView: StateFlow<WebView?> = views.asStateFlow()
    internal val signIns = PendingSignIn(config.callback, now, ::resume, bridge::signInEnded)
    internal var openSignIn: ((Uri) -> Unit)? = null

    override val state: StateFlow<EngineState> =
        if (isSupported) bridge.state else MutableStateFlow(EngineState.Broken("webview_outdated"))

    public fun start() {
        if (isSupported) bridge.start()
    }

    public fun close() {
        signIns.clear()
        discard()
    }

    override fun ask(request: TurnRequest): Flow<TurnEvent> =
        bridge.ask(request).flowOn(Dispatchers.Main.immediate)

    override suspend fun signIn(account: String): Unit = withContext(Dispatchers.Main.immediate) {
        isSignInAsked = true
        bridge.signIn(account)
    }

    override suspend fun cancelSignIn(): Unit = withContext(Dispatchers.Main.immediate) {
        isSignInAsked = false
        signIns.clear()
        bridge.cancelSignIn()
    }

    override suspend fun signOut(): Unit = withContext(Dispatchers.Main.immediate) {
        bridge.signOut()
    }

    private fun open(address: String) {
        val view = views.value ?: newView().also { views.value = it }
        view.loadUrl(address)
    }

    private fun newView(): WebView {
        val view = lockedWebView(app, client)
        val gate = BridgeGate(
            origin = config.origin,
            onText = { text, proxy -> ifCurrent(view) { receive(text, proxy) } },
            onRejected = { rejected -> ifCurrent(view) { check { bridge.reject(rejected) } } },
        )
        attach(view, gate)
        return view
    }

    private fun receive(text: String, proxy: JavaScriptReplyProxy) {
        reply = proxy
        check { bridge.receive(text) }
    }

    private fun check(action: () -> Unit) {
        action()
        if (state.value == EngineState.Broken("bad_message")) discard()
    }

    private inline fun ifCurrent(view: WebView, action: () -> Unit) {
        if (view === views.value) action()
    }

    private fun lose(view: WebView) {
        if (view !== views.value) return
        discard()
        bridge.pageGone("renderer_gone")
    }

    private fun discard() {
        reply = null
        val view = views.value ?: return
        views.value = null
        (view.parent as? ViewGroup)?.removeView(view)
        Handler(Looper.getMainLooper()).post(view::destroy)
    }

    private fun openIfAsked(address: String) {
        if (!isSignInAsked) return
        isSignInAsked = false
        val url = Uri.parse(address)
        val opener = openSignIn
        if (opener != null && returnsHere(url)) opener(url) else signIns.lost()
    }

    private fun returnsHere(url: Uri): Boolean =
        RETURN_PARAMS.flatMap(url::getQueryParameters) == listOf(config.callback)

    private fun resume(callback: String) {
        reply = null
        bridge.pageLoading()
        open(callback)
    }

    private companion object {
        val RETURN_PARAMS = listOf("callback_url", "redirect_uri")
    }
}
