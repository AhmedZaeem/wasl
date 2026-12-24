package wasl.core

import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.util.concurrent.CompletionException
import java.util.concurrent.CompletionStage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopbackHostTest {
    private val heard = LinkedBlockingQueue<String>()
    private val events = object : LoopbackEvents {
        override fun opened() = heard.put("opened")
        override fun message(text: String) = heard.put(text)
        override fun closed() = heard.put("closed")
    }
    private val pages = mapOf("/index.html" to "home", "/bridge/index.html" to "bridge")
    private val host = LoopbackHost(
        files = { path -> pages[path]?.let { PageFile("text/html; charset=utf-8", it.encodeToByteArray()) } },
        events = events,
    )
    private val client = HttpClient.newHttpClient()

    private class Listener : WebSocket.Listener {
        val texts = LinkedBlockingQueue<String>()
        val closed = LinkedBlockingQueue<Int>()
        private val text = StringBuilder()

        override fun onText(socket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            text.append(data)
            if (last) {
                texts.put(text.toString())
                text.clear()
            }
            socket.request(1)
            return null
        }

        override fun onClose(socket: WebSocket, code: Int, reason: String): CompletionStage<*>? {
            closed.put(code)
            return null
        }

        override fun onError(socket: WebSocket, error: Throwable) = closed.put(-1)
    }

    @BeforeTest
    fun start() = host.start()

    @AfterTest
    fun stop() = host.close()

    private fun next(): String? = heard.poll(3, TimeUnit.SECONDS)

    private fun get(path: String): HttpResponse<String> = client.send(
        HttpRequest.newBuilder(URI(host.origin + path)).build(),
        HttpResponse.BodyHandlers.ofString(),
    )

    private fun connect(
        listener: Listener = Listener(),
        token: String = host.token,
        origin: String = host.origin,
    ): WebSocket = client.newWebSocketBuilder()
        .header("Origin", origin)
        .subprotocols("wasl", token)
        .buildAsync(URI(host.origin.replace("http", "ws") + "/wasl"), listener)
        .join()

    private fun raw(request: String): String = Socket(InetAddress.getByName("127.0.0.1"), URI(host.origin).port).use {
        it.soTimeout = 3_000
        it.getOutputStream().write(request.encodeToByteArray())
        it.getInputStream().bufferedReader().readLine().orEmpty()
    }

    @Test
    fun serves_the_pages_with_a_closed_policy() {
        val page = get("/")

        assertEquals(200, page.statusCode())
        assertEquals("home", page.body())
        assertEquals("bridge", get("/bridge/").body())
        val policy = page.headers().firstValue("content-security-policy").get()
        assertTrue("default-src 'none'" in policy)
        assertTrue("connect-src https://openrouter.ai https://plan.tensorpass.app ws://127.0.0.1:47760 " in policy)
        assertTrue(policy.endsWith(host.origin.replace("http", "ws")))
        assertEquals("no-store", page.headers().firstValue("cache-control").get())
        assertEquals("nosniff", page.headers().firstValue("x-content-type-options").get())
    }

    @Test
    fun listens_on_the_loopback_only() {
        assertTrue(host.origin.matches(Regex("""http://127\.0\.0\.1:\d+""")))
        val address = InetAddress.getLocalHost()
        if (!address.isLoopbackAddress) {
            assertFailsWith<java.io.IOException> { Socket(address, URI(host.origin).port).close() }
        }
    }

    @Test
    fun refuses_other_paths_methods_and_hosts() {
        val own = host.origin.removePrefix("http://")

        assertEquals(404, get("/other").statusCode())
        assertEquals("HTTP/1.1 404 Not Found", raw("GET /../secret HTTP/1.1\r\nHost: $own\r\n\r\n"))
        assertEquals("HTTP/1.1 405 Method Not Allowed", raw("POST / HTTP/1.1\r\nHost: $own\r\n\r\n"))
        assertEquals("HTTP/1.1 403 Forbidden", raw("GET / HTTP/1.1\r\nHost: evil.example\r\n\r\n"))
        assertEquals("HTTP/1.1 403 Forbidden", raw("GET / HTTP/1.1\r\n\r\n"))
        assertEquals("HTTP/1.1 400 Bad Request", raw("GET / HTTP/1.1\r\nA: ${"a".repeat(20_000)}\r\n\r\n"))
    }

    @Test
    fun carries_messages_both_ways() {
        val listener = Listener()
        val socket = connect(listener)
        assertEquals("opened", next())

        socket.sendText("مرحبا", true).join()
        assertEquals("مرحبا", next())

        assertTrue(host.post("أهلا"))
        assertEquals("أهلا", listener.texts.poll(3, TimeUnit.SECONDS))
    }

    @Test
    fun joins_pieces_and_carries_long_messages() {
        val listener = Listener()
        val socket = connect(listener)
        next()

        socket.sendText("one ", false).join()
        socket.sendText("two", true).join()
        assertEquals("one two", next())

        val long = "a".repeat(200_000)
        socket.sendText(long, true).join()
        assertEquals(long, next())
        host.post(long)
        assertEquals(long, listener.texts.poll(3, TimeUnit.SECONDS))
    }

    @Test
    fun refuses_a_socket_without_the_token_or_from_another_origin() {
        listOf(
            { connect(token = "wrong") },
            { connect(origin = "https://evil.example") },
            { connect(origin = "http://127.0.0.1:1") },
        ).forEach { attempt ->
            val error = assertFailsWith<CompletionException> { attempt() }
            assertEquals(403, assertIs<WebSocketHandshakeException>(error.cause).response.statusCode())
        }
        assertFalse(host.post("x"))
        assertNull(heard.poll())
    }

    @Test
    fun a_new_page_takes_over_from_the_old_one() {
        val old = Listener()
        connect(old)
        assertEquals("opened", next())
        val fresh = Listener()

        connect(fresh)

        assertEquals("opened", next())
        assertTrue(old.closed.poll(3, TimeUnit.SECONDS) != null)
        host.post("hi")
        assertEquals("hi", fresh.texts.poll(3, TimeUnit.SECONDS))
        assertNull(heard.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun says_when_the_page_is_gone() {
        val socket = connect()
        next()

        socket.abort()

        assertEquals("closed", next())
        assertFalse(host.post("x"))
    }

    @Test
    fun drops_a_message_over_the_limit() {
        val listener = Listener()
        val socket = connect(listener)
        next()

        socket.sendText("a".repeat(600_000), true)

        assertEquals("closed", next())
    }

    @Test
    fun closing_ends_the_page_and_the_port() {
        val listener = Listener()
        connect(listener)
        next()
        val port = URI(host.origin).port

        host.close()

        assertTrue(listener.closed.poll(3, TimeUnit.SECONDS) != null)
        assertFailsWith<java.io.IOException> { Socket("127.0.0.1", port).close() }
        assertFalse(host.post("x"))
    }

    @Test
    fun each_host_has_its_own_token() {
        val other = LoopbackHost({ null }, events)

        assertNotEquals(host.token, other.token)
        assertEquals(22, host.token.length)
    }
}
