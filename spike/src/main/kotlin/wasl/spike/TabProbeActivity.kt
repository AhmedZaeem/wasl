package wasl.spike

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import wasl.core.HostMessage
import wasl.core.Protocol

public class TabProbeActivity : ComponentActivity() {
    private val origin by lazy { (intent.getStringExtra("origin") ?: ORIGIN).toUri() }
    private val browser by lazy { intent.getStringExtra("browser") ?: "com.android.chrome" }
    private var session: CustomTabsSession? = null
    private var answered: CompletableDeferred<Unit>? = null
    private var hasRun = false

    private val callback = object : CustomTabsCallback() {
        override fun onNavigationEvent(navigationEvent: Int, extras: Bundle?) {
            log("navigation $navigationEvent")
            if (navigationEvent == NAVIGATION_FINISHED) {
                log("channel asked ${session?.requestPostMessageChannel(origin, origin, Bundle())}")
            }
        }

        override fun onRelationshipValidationResult(relation: Int, requested: Uri, result: Boolean, extras: Bundle?) {
            log("linked $result")
        }

        override fun onMessageChannelReady(extras: Bundle?) = log("channel ready")

        override fun onPostMessage(message: String, extras: Bundle?) {
            log("page said ${message.take(MAX_LOGGED)} from ${extras?.getString(FROM)}")
            answered?.complete(Unit)
            if ("\"ready\"" in message && !hasRun) {
                hasRun = true
                lifecycleScope.launch { measure() }
            }
        }
    }

    private val connection = object : CustomTabsServiceConnection() {
        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            client.warmup(0)
            val opened = client.newSession(callback) ?: return log("no session")
            session = opened
            startActivity(tab(opened))
            log("asked link ${opened.validateRelationship(CustomTabsService.RELATION_USE_AS_ORIGIN, origin, null)}")
        }

        override fun onServiceDisconnected(name: ComponentName) = log("service gone")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            log("bound ${CustomTabsClient.bindCustomTabsService(applicationContext, browser, connection)}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        applicationContext.unbindService(connection)
    }

    private suspend fun measure() {
        ping("shown")
        delay(intent.getIntExtra("wait", 0) * MS)
        log("hiding")
        startActivity(
            Intent(this, javaClass)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        val hiddenAt = SystemClock.elapsedRealtime()
        for (seconds in intent.getIntArrayExtra("times") ?: TIMES) {
            delay(hiddenAt + seconds * MS - SystemClock.elapsedRealtime())
            ping("hidden $seconds s")
        }
        val part = intent.getStringExtra("part")
        session?.let { startActivity(tab(it, part).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
        delay(SHOW_MS)
        ping("shown again")
        log("end")
    }

    private suspend fun ping(name: String) {
        val answer = CompletableDeferred<Unit>()
        answered = answer
        val start = SystemClock.elapsedRealtime()
        val sent = session?.postMessage(Protocol.encode(HostMessage.Init(EPOCH, "openrouter/free")), null)
        val came = withTimeoutOrNull(PING_MS) { answer.await() } != null
        log("ping $name: sent $sent, answered $came after ${SystemClock.elapsedRealtime() - start} ms")
    }

    private fun tab(session: CustomTabsSession, part: String? = null): Intent = CustomTabsIntent.Builder(session).build().intent
        .setPackage(browser)
        .setData("$origin/bridge/index.html${part?.let { "#$it" }.orEmpty()}".toUri())

    private fun log(text: String) {
        Log.i("wasl-tab", text)
    }

    private companion object {
        const val ORIGIN = "https://wasl.azaeem.cloud"
        const val FROM = "androidx.browser.customtabs.POST_MESSAGE_ORIGIN"
        const val EPOCH = "probe"
        const val MS = 1_000L
        const val PING_MS = 10_000L
        const val SHOW_MS = 2_000L
        const val MAX_LOGGED = 160
        val TIMES = intArrayOf(5, 30, 60, 90, 180)
    }
}
