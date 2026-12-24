package wasl.core

import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

public class PageFile(public val type: String, public val body: ByteArray)

public interface LoopbackEvents {
    public fun opened()
    public fun message(text: String)
    public fun visible(isVisible: Boolean) {}
    public fun closed()
}

public class LoopbackHost internal constructor(
    private val files: (String) -> PageFile?,
    private val events: LoopbackEvents,
    private val deadlineMs: Long,
) : AutoCloseable {
    public constructor(files: (String) -> PageFile?, events: LoopbackEvents) : this(files, events, DEADLINE_MS)

    public val token: String = randomEpoch()
    public val origin: String get() = "http://$address"

    private val server = ServerSocket()
    private val threads = Executors.newCachedThreadPool(::thread)
    private val timer = ScheduledThreadPoolExecutor(1, ::thread).apply {
        setKeepAliveTime(1, TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
        removeOnCancelPolicy = true
    }
    private val places = Semaphore(MAX_CONNECTIONS)
    private val lock = Any()
    private var page: PageSocket? = null
    private var tokens = listOf(token)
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
        val deadline = timer.schedule(socket::close, deadlineMs, TimeUnit.MILLISECONDS)
        try {
            serve(socket, deadline)
        } finally {
            deadline.cancel(false)
        }
    }

    private fun serve(socket: Socket, deadline: ScheduledFuture<*>) {
        socket.tcpNoDelay = true
        val input = BufferedInputStream(socket.getInputStream())
        val head = readHead(input) ?: return answer(socket, "400 Bad Request")
        when {
            head.headers["host"] != address -> answer(socket, "403 Forbidden")
            head.method != "GET" -> answer(socket, "405 Method Not Allowed")
            head.path == SOCKET_PATH -> if (isPage(head)) talk(socket, input, head, deadline) else answer(socket, "403 Forbidden")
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
            SUBPROTOCOL in offered
    }

    private fun talk(socket: Socket, input: BufferedInputStream, head: RequestHead, deadline: ScheduledFuture<*>) {
        val key = head.headers["sec-websocket-key"] ?: return answer(socket, "400 Bad Request")
        write(socket, "101 Switching Protocols", socketHeaders(key), ByteArray(0))
        val opened = PageSocket(socket, input)
        threads.execute(opened::write)
        if (isProven(opened) && deadline.cancel(false) && replacePage(opened)) {
            events.opened()
            opened.read { text -> if (isCurrent(opened)) tell(text) }
            val wasCurrent = synchronized(lock) { (page === opened).also { if (it) page = null } }
            if (wasCurrent) events.closed()
        }
        opened.close()
    }

    private fun tell(text: String) = when (text) {
        "shown" -> events.visible(true)
        "hidden" -> events.visible(false)
        else -> events.message(text)
    }

    private fun isProven(opened: PageSocket): Boolean {
        val pageNonce = opened.readText(MAX_PROOF)?.takeIf(PageProof::isNonce) ?: return false
        val appNonce = randomEpoch()
        val proofs = synchronized(lock) { tokens }.map { PageProof(it, address, pageNonce, appNonce) }
        opened.send((listOf(appNonce) + proofs.map(PageProof::ofApp)).joinToString("."))
        val answer = opened.readText(MAX_PROOF) ?: return false
        val proof = proofs.firstOrNull { it.accepts(answer) } ?: return false
        if (proof.token == token) return isRenewed(opened, proof.nextToken())
        opened.send("proven")
        return keepOnly(proof.token)
    }

    private fun isRenewed(opened: PageSocket, next: String): Boolean {
        val isOffered = synchronized(lock) { (token in tokens).also { if (it) tokens = listOf(token, next) } }
        if (!isOffered) return false
        opened.send("renew")
        return opened.readText(MAX_PROOF) == "kept" && keepOnly(next)
    }

    private fun keepOnly(kept: String): Boolean =
        synchronized(lock) { (kept in tokens).also { if (it) tokens = listOf(kept) } }

    private fun replacePage(opened: PageSocket): Boolean {
        val old = synchronized(lock) {
            if (isClosed) return false
            page.also { page = opened }
        }
        old?.let {
            it.replaced()
            timer.schedule(it::close, deadlineMs, TimeUnit.MILLISECONDS)
        }
        return true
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
        const val MAX_PROOF = 125L
        const val DEADLINE_MS = 10_000L

        fun thread(task: Runnable) = Thread(task, "wasl-loopback").apply { isDaemon = true }

        fun socketHeaders(key: String) = listOf(
            "Upgrade: websocket",
            "Connection: Upgrade",
            "Sec-WebSocket-Accept: ${acceptOf(key)}",
            "Sec-WebSocket-Protocol: $SUBPROTOCOL",
        )
    }
}
