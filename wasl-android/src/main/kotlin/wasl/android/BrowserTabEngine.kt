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
import java.util.concurrent.atomic.AtomicInteger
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

public class BrowserTabEngine private constructor(
    context: Context,
    private val site: SheetConfig?,
    chosen: String?,
    config: EngineConfig,
    tools: ToolHost,
    onRejected: (Decoded.Rejected) -> Unit,
) : AiEngine, AutoCloseable {
    public constructor(
        context: Context,
        page: SheetConfig,
        config: EngineConfig,
        tools: ToolHost,
        onRejected: (Decoded.Rejected) -> Unit = {},
    ) : this(context, page, page.browser, config, tools, onRejected)

    private class Host(val activity: ComponentActivity, val launcher: ActivityResultLauncher<Intent>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val resultKey = "wasl_tab_${engines.incrementAndGet()}"
    private var host: Host? = null
    private val inFront = MutableStateFlow(false)
    private var shows = 0
    private val browser = CustomTabBrowser(
        context = context.applicationContext,
        chosen = chosen,
        site = site?.origin,
        screenHeight = { 0 },
        launch = { intent -> host?.launcher?.launch(intent) },
        intentFor = { browser, session -> tabIntent(address(), browser, session).keepingAwake(context) },
    )
    private val wallet = WalletBrowser(
        context = context.applicationContext,
        launch = ::startFromScreen,
        address = { walletAddress(address(), context.packageName) },
    )
    private val route = if (site == null && chosen == null) WalletFirst(wallet, browser) else null
    private val local: LocalTabBrowser? = if (site == null) {
        val pages = LocalPages(context.applicationContext.assets)
        LocalTabBrowser(route ?: browser, scope, { inWallet }) { events -> pageServer(pages, events) }
    } else {
        null
    }
    private val inWallet: Boolean get() = route?.isWallet == true
    private val app = object : TabApp {
        override val isInFront: StateFlow<Boolean> = inFront
        override val pageSleeps: Boolean get() = !inWallet

        override fun showTab(): Boolean {
            if (inWallet) return wallet.show(isPageThere = local?.isPageThere == true)
            val activity = host?.activity ?: return false
            val tab = browser.again() ?: return false
            val address = address().toUri().buildUpon().fragment("wasl-${++shows}").build()
            activity.startActivity(tab.setData(address).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            return true
        }

        override fun showApp() {
            val activity = host?.activity ?: return
            activity.startActivity(
                Intent(activity, activity.javaClass)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }
    private val channel =
        TabChannel(
            origin = site?.origin.orEmpty(),
            config = config,
            tools = tools,
            browser = local ?: browser,
            scope = scope,
            now = SystemClock::elapsedRealtime,
            onRejected = onRejected,
            app = app,
        )

    override val state: StateFlow<EngineState> get() = channel.engine.state
    public val pageOrigin: String? get() = site?.origin ?: local?.origin
    public val isTabVisible: StateFlow<Boolean> get() = channel.isVisible

    public fun attach(activity: ComponentActivity) {
        if (host?.activity === activity) return
        val launcher = activity.activityResultRegistry.register(
            resultKey,
            ActivityResultContracts.StartActivityForResult(),
        ) { channel.finished() }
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
                launcher.unregister()
                if (host === attached) host = null
            }
        })
    }

    public fun open() {
        checkNotNull(host) { "Call attach with the activity first" }
        channel.open()
    }

    public fun showTab() {
        app.showTab()
    }

    public fun showApp() {
        channel.showApp()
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
        local?.close()
        scope.cancel()
    }

    private fun startFromScreen(intent: Intent): Boolean {
        val activity = host?.activity ?: return false
        activity.startActivity(intent)
        return true
    }

    private fun address(): String = site?.url ?: checkNotNull(local).address

    public companion object {
        private val engines = AtomicInteger()

        public fun local(
            context: Context,
            config: EngineConfig,
            tools: ToolHost,
            browser: String? = null,
            onRejected: (Decoded.Rejected) -> Unit = {},
        ): BrowserTabEngine = BrowserTabEngine(context, null, browser, config, tools, onRejected)
    }
}
