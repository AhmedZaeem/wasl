package wasl.android

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import wasl.core.CardDesk
import wasl.core.SheetState
import wasl.core.ToolHost

public class BrowserSheet(
    context: Context,
    config: SheetConfig,
    system: String,
    tools: ToolHost,
    desk: CardDesk,
) : AutoCloseable {
    private class Host(val activity: ComponentActivity, val launcher: ActivityResultLauncher<Intent>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var host: Host? = null
    private val browser = CustomTabBrowser(
        context = context.applicationContext,
        chosen = config.browser,
        site = config.origin,
        screenHeight = ::screenHeight,
        launch = { intent -> host?.launcher?.launch(intent) },
        intentFor = { browser, session ->
            sheetIntent(config, browser, session, (screenHeight() * SHEET_HEIGHT).toInt())
        },
    )
    private val channel =
        SheetChannel(config.origin, system, tools, desk, browser, scope, SystemClock::elapsedRealtime)

    public val state: StateFlow<SheetState> get() = channel.state
    public val coveredHeight: StateFlow<Int> get() = channel.coveredHeight

    public fun attach(activity: ComponentActivity) {
        val launcher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            channel.finished()
        }
        val attached = Host(activity, launcher)
        host = attached
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (host === attached) channel.hostStarted()
            }

            override fun onStop(owner: LifecycleOwner) {
                if (host === attached) channel.hostStopped()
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

    override fun close() {
        channel.finished()
        scope.cancel()
    }

    private fun screenHeight(): Int {
        val activity = host?.activity ?: return 0
        return activity.window.decorView.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
    }
}
