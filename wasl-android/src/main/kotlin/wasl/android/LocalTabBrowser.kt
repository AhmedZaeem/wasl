package wasl.android

import android.content.res.AssetManager
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import wasl.core.LoopbackEvents
import wasl.core.LoopbackHost
import wasl.core.PageFile

internal class LocalPages(private val assets: AssetManager) : (String) -> PageFile? {
    override fun invoke(path: String): PageFile? {
        if (!PATH.matches(path)) return null
        return try {
            PageFile(typeOf(path), assets.open("wasl-local$path").use { it.readBytes() })
        } catch (_: IOException) {
            null
        }
    }

    private fun typeOf(path: String) = when (path.substringAfterLast('.')) {
        "html" -> "text/html; charset=utf-8"
        "js" -> "text/javascript"
        "css" -> "text/css"
        else -> "text/plain"
    }

    private companion object {
        val PATH = Regex("(/[A-Za-z0-9_-][A-Za-z0-9_.-]*)+")
    }
}

internal interface PageServer {
    val origin: String
    val token: String

    fun post(text: String): Boolean

    fun close()
}

internal fun pageServer(files: (String) -> PageFile?, events: LoopbackEvents): PageServer {
    val host = LoopbackHost(files, events).apply { start() }
    return object : PageServer {
        override val origin = host.origin
        override val token = host.token

        override fun post(text: String) = host.post(text)

        override fun close() = host.close()
    }
}

internal class LocalTabBrowser(
    private val tab: SheetBrowser,
    private val scope: CoroutineScope,
    private val serve: (LoopbackEvents) -> PageServer,
) : SheetBrowser {
    private inner class Server : LoopbackEvents {
        val pages = serve(this)
        private var loss: Job? = null

        override fun opened() = tell {
            loss?.cancel()
            it.channelReady()
        }

        override fun message(text: String) = tell { it.message(text, null) }

        override fun closed() = tell {
            loss?.cancel()
            loss = scope.launch {
                delay(RECONNECT_MS)
                tell { events -> events.disconnected() }
            }
        }

        fun close() {
            loss?.cancel()
            pages.close()
        }

        private fun tell(action: (SheetEvents) -> Unit) {
            scope.launch { if (server === this@Server) listener?.let(action) }
        }
    }

    private var server: Server? = null
    private var listener: SheetEvents? = null

    val origin: String? get() = server?.pages?.origin
    val address: String get() = checkNotNull(server).pages.let { "${it.origin}/#wasl=${it.token}" }

    override fun open(events: SheetEvents): Boolean {
        if (listener != null) stopServer()
        listener = events
        if (server == null) server = Server()
        return tab.open(events)
    }

    override fun requestChannel(): Boolean = server != null

    override fun post(text: String): Boolean = server?.pages?.post(text) ?: false

    override fun close() {
        listener = null
        tab.close()
    }

    fun shutDown() {
        close()
        stopServer()
    }

    private fun stopServer() {
        server?.close()
        server = null
    }

    private companion object {
        const val RECONNECT_MS = 5_000L
    }
}
