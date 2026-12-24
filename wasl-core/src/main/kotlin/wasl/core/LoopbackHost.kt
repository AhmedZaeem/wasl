package wasl.core

import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

public class PageFile(public val type: String, public val body: ByteArray)

public interface LoopbackEvents {
    public fun opened()
    public fun message(text: String)
    public fun closed()
}

public class LoopbackHost(
    private val files: (String) -> PageFile?,
    private val events: LoopbackEvents,
) : AutoCloseable {
    public val token: String = randomEpoch()
    public val origin: String get() = "http://$address"

    private val server = ServerSocket()
    private val threads = Executors.newCachedThreadPool { task -> Thread(task, "wasl-loopback").apply { isDaemon = true } }
    private val places = Semaphore(MAX_CONNECTIONS)
    private val lock = Any()
    private var page: PageSocket? = null
    private var isClosed = false
    private val address get() = "$LOOPBACK:${server.localPort}"

    public fun start() {
        server.bind(InetSocketAddress(InetAddress.getByName(LOOPBACK), 0))
        threads.execute(::accept)
    }

    public fun post(text: String): Boolean = synchronized(lock) { page }?.send(text) ?: false

    override fun close() {
        server.close()
        synchronized(lock) {
            isClosed = true
            page.also { page = null }
        }?.close()
    }

    private fun accept() {
        while (true) {
            val socket = try {
                server.accept()
            } catch (_: IOException) {
                return
            }
            if (!places.tryAcquire()) {
                socket.close()
                continue
            }
            threads.execute {
                try {
                    socket.use(::serve)
                } catch (_: IOException) {
                    return@execute
                } finally {
                    places.release()
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = HEAD_TIMEOUT_MS
        socket.tcpNoDelay = true
        val input = BufferedInputStream(socket.getInputStream())
        val head = readHead(input) ?: return answer(socket, "400 Bad Request")
        when {
            head.headers["host"] != address -> answer(socket, "403 Forbidden")
            head.method != "GET" -> answer(socket, "405 Method Not Allowed")
            head.path == SOCKET_PATH -> if (isPage(head)) talk(socket, input, head) else answer(socket, "403 Forbidden")
            else -> give(socket, head.path)
        }
    }

    private fun give(socket: Socket, path: String) {
        val file = if (".." in path) null else files(if (path.endsWith("/")) "${path}index.html" else path)
        if (file == null) answer(socket, "404 Not Found") else answer(socket, "200 OK", file)
    }

    private fun isPage(head: RequestHead): Boolean {
        val offered = head.headers["sec-websocket-protocol"].orEmpty().split(',').map(String::trim)
        return head.headers["origin"] == origin &&
            head.headers["upgrade"].equals("websocket", ignoreCase = true) &&
            offered.size == 2 && offered[0] == SUBPROTOCOL &&
            MessageDigest.isEqual(offered[1].encodeToByteArray(), token.encodeToByteArray())
    }

    private fun talk(socket: Socket, input: BufferedInputStream, head: RequestHead) {
        val key = head.headers["sec-websocket-key"] ?: return answer(socket, "400 Bad Request")
        socket.soTimeout = 0
        write(socket, "101 Switching Protocols", socketHeaders(key), ByteArray(0))
        val opened = PageSocket(socket, input)
        val old = synchronized(lock) {
            if (isClosed) return
            page.also { page = opened }
        }
        old?.close()
        threads.execute(opened::write)
        events.opened()
        opened.read { text -> if (isCurrent(opened)) events.message(text) }
        val wasCurrent = synchronized(lock) { (page === opened).also { if (it) page = null } }
        opened.close()
        if (wasCurrent) events.closed()
    }

    private fun isCurrent(opened: PageSocket) = synchronized(lock) { page === opened }

    private fun answer(socket: Socket, status: String, file: PageFile = PageFile("text/plain", ByteArray(0))) {
        val headers = listOf(
            "Content-Type: ${file.type}",
            "Content-Length: ${file.body.size}",
            "Content-Security-Policy: ${PagePolicy.loopback("ws://$address")}",
            "Referrer-Policy: no-referrer",
            "X-Content-Type-Options: nosniff",
            "Cross-Origin-Resource-Policy: same-origin",
            "Cache-Control: no-store",
            "Connection: close",
        )
        write(socket, status, headers, file.body)
    }

    private fun write(socket: Socket, status: String, headers: List<String>, body: ByteArray) {
        val head = (listOf("HTTP/1.1 $status") + headers).joinToString("\r\n", postfix = "\r\n\r\n")
        socket.getOutputStream().write(head.encodeToByteArray() + body)
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val SOCKET_PATH = "/wasl"
        const val SUBPROTOCOL = "wasl"
        const val MAX_CONNECTIONS = 32
        const val HEAD_TIMEOUT_MS = 5_000

        fun socketHeaders(key: String) = listOf(
            "Upgrade: websocket",
            "Connection: Upgrade",
            "Sec-WebSocket-Accept: ${acceptOf(key)}",
            "Sec-WebSocket-Protocol: $SUBPROTOCOL",
        )
    }
}
