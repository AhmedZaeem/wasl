package wasl.android

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.WebMessageCompat
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import wasl.core.CardDesk
import wasl.core.Decoded
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.RejectReason
import wasl.core.ToolHost

@RunWith(AndroidJUnit4::class)
class WebViewAiEngineTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gates = mutableListOf<Pair<WebView, BridgeGate>>()
    private val rejected = mutableListOf<Decoded.Rejected>()
    private var time = 0L

    private fun engine(supported: Boolean = true) = WebViewAiEngine(
        context = ApplicationProvider.getApplicationContext<Context>(),
        config = testConfig(),
        tools = ToolHost(emptyList(), GrantStore({ time }), MemoryReceiptStore(), CardDesk()),
        scope = scope,
        onRejected = { rejected += it },
        now = { time },
        isSupported = supported,
        attach = { view, gate -> gates += view to gate },
    )

    private fun send(
        message: String,
        reply: FakeReply = FakeReply(),
        from: Pair<WebView, BridgeGate> = gates.last(),
        origin: String = ORIGIN,
    ): FakeReply {
        from.second.onPostMessage(from.first, WebMessageCompat(message), Uri.parse(origin), true, reply)
        return reply
    }

    private fun WebViewAiEngine.greet(): Pair<FakeReply, String> {
        start()
        val reply = send(READY)
        val epoch = Regex("\"epoch\":\"([^\"]+)\"").find(reply.posted.single())!!.groupValues[1]
        return reply to epoch
    }

    private fun WebViewAiEngine.askToSignIn(address: String) {
        scope.launch { signIn("openrouter") }
        gates.last().first.let { shadowOf(it).webViewClient }
            .shouldOverrideUrlLoading(gates.last().first, FakeRequest(address, mainFrame = true))
    }

    private fun WebView.crash() {
        shadowOf(this).webViewClient.onRenderProcessGone(this, FakeCrash())
    }

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun `starting loads the page and ready is answered with init`() {
        val engine = engine()
        val (reply, _) = engine.greet()

        assertEquals(PAGE, shadowOf(engine.webView.value).lastLoadedUrl)
        assertContains(reply.posted.single(), "\"type\":\"init\"")
        assertContains(reply.posted.single(), "free/model")
        assertEquals(EngineState.Loading, engine.state.value)
    }

    @Test
    fun `the page moves the state`() {
        val engine = engine()
        val (_, epoch) = engine.greet()
        send("""{"v":1,"type":"state","epoch":"$epoch","status":"noWallet"}""")

        assertIs<EngineState.NeedsAccount>(engine.state.value)
    }

    @Test
    fun `an old webview is shut out`() {
        val engine = engine()
        engine.greet()
        val old = gates.last()
        engine.start()
        val reply = send(READY, from = old)

        assertNotSame(old.first, engine.webView.value)
        assertEquals(emptyList(), reply.posted)
    }

    @Test
    fun `a renderer death brings a new webview`() {
        val engine = engine()
        engine.greet()
        val dead = assertNotNull(engine.webView.value)
        dead.crash()
        shadowOf(Looper.getMainLooper()).idle()

        assertNotSame(dead, engine.webView.value)
        assertTrue(shadowOf(dead).wasDestroyCalled())
        assertEquals(EngineState.Loading, engine.state.value)
        engine.webView.value.let { assertEquals(PAGE, shadowOf(it).lastLoadedUrl) }
    }

    @Test
    fun `three deaths in a minute leave no webview until a retry`() {
        val engine = engine()
        engine.start()
        repeat(3) { engine.webView.value?.crash() }

        assertEquals(EngineState.Broken("renderer_gone"), engine.state.value)
        assertNull(engine.webView.value)

        engine.start()
        assertNotNull(engine.webView.value)
        assertEquals(EngineState.Loading, engine.state.value)
    }

    @Test
    fun `a hostile page is closed`() {
        val engine = engine()
        engine.start()
        repeat(15) { send("nonsense") }

        assertEquals(15, rejected.size)
        assertEquals(EngineState.Broken("bad_message"), engine.state.value)
        assertNull(engine.webView.value)
    }

    @Test
    fun `a message from another origin is reported`() {
        engine().start()
        send(READY, origin = "https://other.example")

        assertEquals(RejectReason.WRONG_ORIGIN, rejected.single().reason)
    }

    @Test
    fun `an outdated webview breaks the engine without loading`() {
        val engine = engine(supported = false)
        engine.start()

        assertEquals(EngineState.Broken("webview_outdated"), engine.state.value)
        assertNull(engine.webView.value)
    }

    @Test
    fun `a page that never greets times out`() {
        val engine = engine()
        engine.start()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))

        assertEquals(EngineState.Broken("engine_timeout"), engine.state.value)
    }

    @Test
    fun `the accepted callback loads in the same webview`() {
        val engine = engine()
        val opened = mutableListOf<Uri>()
        engine.openSignIn = {
            opened += it
            engine.signIns.opened(inCustomTab = false)
        }
        engine.greet()
        val view = engine.webView.value
        engine.askToSignIn(SIGN_IN)
        engine.signIns.returned("$PAGE?code=a")

        assertEquals(listOf(Uri.parse(SIGN_IN)), opened)
        assertSame(view, engine.webView.value)
        assertEquals("$PAGE?code=a", shadowOf(view).lastLoadedUrl)
        assertEquals(EngineState.Loading, engine.state.value)
    }

    @Test
    fun `a cancelled sign in reaches the page`() {
        val engine = engine()
        val (reply, _) = engine.greet()
        engine.openSignIn = { engine.signIns.opened(inCustomTab = false) }
        engine.askToSignIn(SIGN_IN)
        engine.signIns.cancelled()

        assertContains(reply.posted.last(), "\"type\":\"cancelSignIn\"")
    }

    @Test
    fun `the page cannot open a sign in the user did not ask for`() {
        val engine = engine()
        val opened = mutableListOf<Uri>()
        engine.openSignIn = { opened += it }
        engine.greet()
        val view = assertNotNull(engine.webView.value)
        shadowOf(view).webViewClient.shouldOverrideUrlLoading(view, FakeRequest(SIGN_IN, mainFrame = true))

        assertEquals(emptyList(), opened)
    }

    @Test
    fun `a sign in that would return to another address is not opened`() {
        val engine = engine()
        val opened = mutableListOf<Uri>()
        engine.openSignIn = { opened += it }
        engine.greet()
        val away = Uri.encode("https://other.example/")
        for (query in listOf(
            "callback_url=$away",
            "code_challenge=x",
            "callback_url=${Uri.encode(PAGE)}&callback_url=$away",
            "callback_url=${Uri.encode(PAGE)}&redirect_uri=$away",
        )) {
            engine.askToSignIn("https://openrouter.ai/auth?$query")
        }

        assertEquals(emptyList(), opened)
    }

    @Test
    fun `closing removes the webview`() {
        val engine = engine()
        engine.start()
        val view = assertNotNull(engine.webView.value)
        engine.close()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(engine.webView.value)
        assertTrue(shadowOf(view).wasDestroyCalled())
    }

    private companion object {
        const val READY = """{"v":1,"type":"ready","sdk":"0.1.26","webview":"149"}"""
        val SIGN_IN = "https://openrouter.ai/auth?callback_url=${Uri.encode(PAGE)}&code_challenge=x"
    }
}
