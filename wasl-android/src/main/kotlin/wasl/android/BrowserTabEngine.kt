package wasl.android

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import wasl.core.AiEngine
import wasl.core.Decoded
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnRequest

public class BrowserTabEngine(
    context: Context,
    page: SheetConfig,
    config: EngineConfig,
    tools: ToolHost,
    onRejected: (Decoded.Rejected) -> Unit = {},
) : AiEngine, AutoCloseable {
    private class Host(val activity: ComponentActivity, val launcher: ActivityResultLauncher<Intent>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var host: Host? = null
    private val inFront = MutableStateFlow(false)
    private var shows = 0
    private val browser = CustomTabBrowser(
        context = context.applicationContext,
        config = page,
        screenHeight = { 0 },
        launch = { intent -> host?.launcher?.launch(intent) },
        intentFor = { browser, session -> tabIntent(page, browser, session) },
    )
    private val app = object : TabApp {
        override val isInFront: StateFlow<Boolean> = inFront

        override fun showTab(): Boolean {
            val activity = host?.activity ?: return false
            val tab = browser.again() ?: return false
            val address = page.url.toUri().buildUpon().fragment("wasl-${++shows}").build()
            activity.startActivity(tab.setData(address).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            return true
        }

        override fun showApp() = this@BrowserTabEngine.showApp()
    }
    private val channel =
        TabChannel(page.origin, config, tools, browser, scope, SystemClock::elapsedRealtime, onRejected, app)

    override val state: StateFlow<EngineState> get() = channel.engine.state
    public val isTabVisible: StateFlow<Boolean> get() = channel.isVisible

    public fun attach(activity: ComponentActivity) {
        val launcher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            channel.finished()
        }
        val attached = Host(activity, launcher)
        host = attached
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (host === attached) inFront.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                if (host === attached) inFront.value = false
            }

            override fun onDestroy(owner: LifecycleOwner) {
                if (host === attached) host = null
            }
        })
    }

    public fun open() {
        checkNotNull(host) { "Call attach in onCreate first" }
        channel.open()
    }

    public fun showTab() {
        app.showTab()
    }

    public fun showApp() {
        val activity = host?.activity ?: return
        activity.startActivity(
            Intent(activity, activity.javaClass)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    override fun ask(request: TurnRequest): Flow<TurnEvent> =
        channel.ask(request).flowOn(Dispatchers.Main.immediate)

    override suspend fun signIn(account: String): Unit = withContext(Dispatchers.Main.immediate) {
        channel.engine.signIn(account)
    }

    override suspend fun cancelSignIn(): Unit = withContext(Dispatchers.Main.immediate) {
        channel.engine.cancelSignIn()
    }

    override suspend fun signOut(): Unit = withContext(Dispatchers.Main.immediate) {
        channel.engine.signOut()
    }

    override fun close() {
        channel.finished()
        scope.cancel()
    }
}
