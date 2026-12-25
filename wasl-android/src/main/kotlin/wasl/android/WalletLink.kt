package wasl.android

import android.content.Context
import androidx.activity.ComponentActivity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import wasl.core.AiEngine
import wasl.core.EngineConfig
import wasl.core.FileChatStore
import wasl.core.Wasl
import wasl.core.WaslBuilder
import wasl.core.WaslLink
import wasl.core.WaslSetup

public fun Wasl.Companion.wallet(
    context: Context,
    saveAs: String? = null,
    configure: WaslBuilder.() -> Unit,
): Wasl {
    val app = context.applicationContext
    return Wasl(
        scope = CoroutineScope(Dispatchers.Main.immediate),
        configure = {
            if (saveAs != null) store = FileChatStore(chatFile(app, saveAs))
            configure()
        },
        link = { setup -> WalletLink(app, setup) },
    )
}

public fun Wasl.attach(activity: ComponentActivity) {
    (link as? ActivityLink)?.attach(activity)
    refresh()
}

public interface ActivityLink : WaslLink {
    public fun attach(activity: ComponentActivity)
}

internal class WalletLink(private val context: Context, setup: WaslSetup) : ActivityLink {
    private val tab = BrowserTabEngine.local(context, EngineConfig(linkHosts = setup.allowedLinkHosts), setup.tools)

    override val engine: AiEngine get() = tab
    override val isAvailable: Boolean get() = WalletApp.isInstalled(context)

    override fun attach(activity: ComponentActivity): Unit = tab.attach(activity)

    override fun open(): Unit = tab.open()

    override fun showApp(): Unit = tab.showApp()

    override fun close(): Unit = tab.close()
}

internal fun chatFile(context: Context, name: String): File {
    require(CHAT_NAME.matches(name)) { "saveAs may hold only letters, digits, _ and -, up to 64" }
    return File(context.noBackupFilesDir, "wasl/$name.json")
}

private val CHAT_NAME = Regex("[A-Za-z0-9_-]{1,64}")
