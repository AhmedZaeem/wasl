package lgtm.app

import android.content.Context
import androidx.activity.ComponentActivity
import wasl.android.BrowserTabEngine
import wasl.android.WalletApp
import wasl.core.AiEngine
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.ToolHost

internal interface AiLink : AutoCloseable {
    val engine: AiEngine

    fun isInstalled(): Boolean

    fun attach(activity: ComponentActivity)

    fun open()

    fun showApp()
}

internal class WalletLink(private val context: Context, tools: ToolHost) : AiLink {
    private val tab = BrowserTabEngine.local(context, EngineConfig(MODEL), tools)

    override val engine: AiEngine get() = tab

    override fun isInstalled(): Boolean = WalletApp.isInstalled(context)

    override fun attach(activity: ComponentActivity): Unit = tab.attach(activity)

    override fun open(): Unit = tab.open()

    override fun showApp(): Unit = tab.showApp()

    override fun close(): Unit = tab.close()

    private companion object {
        const val MODEL = "openrouter/free"
    }
}

internal sealed interface Connection {
    data object Off : Connection
    data object Connecting : Connection
    data class On(val provider: String, val model: String?) : Connection
    data class Failed(val code: String) : Connection
}

internal fun connectionOf(isWanted: Boolean, state: EngineState): Connection = when {
    !isWanted -> Connection.Off
    state is EngineState.Ready -> Connection.On(state.providerName, state.model)
    state is EngineState.Broken -> Connection.Failed(state.message)
    state is EngineState.NeedsAccount && state.failure != null -> Connection.Failed(checkNotNull(state.failure))
    else -> Connection.Connecting
}
