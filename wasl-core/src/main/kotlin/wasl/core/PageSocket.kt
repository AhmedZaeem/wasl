package wasl.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue

private const val MAX_HEAD = 16 * 1024
private const val MAX_MESSAGE = 512 * 1024L
private const val MAX_CONTROL = 125L
private const val REPLACED = 4001
private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

internal class RequestHead(val method: String, val path: String, val headers: Map<String, String>)

internal fun readHead(input: InputStream): RequestHead? {
    val text = StringBuilder()
    while (!text.endsWith("\r\n\r\n")) {
        val next = input.read()
        if (next < 0 || text.length >= MAX_HEAD) return null
        text.append(next.toChar())
    }
    val lines = text.trimEnd().split("\r\n")
    val request = lines.first().split(' ')
    if (request.size != 3 || request[2] != "HTTP/1.1") return null
    val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
    return RequestHead(request[0], request[1].substringBefore('?'), headers)
}

internal fun acceptOf(key: String): String =
    Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + GUID).encodeToByteArray()))

internal class PageSocket(private val socket: Socket, input: InputStream) {
    private val source = DataInputStream(input)
    private val outgoing = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var isOpen = true

    fun send(text: String): Boolean = isOpen && outgoing.offer(frame(TEXT, text.encodeToByteArray()))

    fun write() {
        try {
            while (isOpen) {
                val next = outgoing.take()
                if (next.isNotEmpty()) socket.getOutputStream().write(next)
                if (next === GOODBYE) return
            }
        } catch (_: IOException) {
            return
        } finally {
            close()
        }
    }

    fun read(onText: (String) -> Unit) {
        while (isOpen) onText(readText(MAX_MESSAGE) ?: return)
    }

    fun readText(limit: Long): String? {
        val message = ByteArrayOutputStream()
        try {
            while (isOpen) {
                val first = source.readUnsignedByte()
                val opcode = first and OPCODE
                val body = readBody(if (opcode >= CLOSE) MAX_CONTROL else limit - message.size()) ?: return null
                when (opcode) {
                    TEXT, CONTINUATION -> {
                        message.write(body)
                        if (first and FINAL != 0) return message.toByteArray().decodeToString()
                    }
                    PING -> outgoing.offer(frame(PONG, body))
                    PONG -> Unit
                    else -> return null
                }
            }
        } catch (_: IOException) {
            return null
        }
        return null
    }

    fun replaced() {
        outgoing.offer(GOODBYE)
    }

    fun close() {
        isOpen = false
        outgoing.offer(ByteArray(0))
        socket.close()
    }

    private fun readBody(limit: Long): ByteArray? {
        val second = source.readUnsignedByte()
        if (second and MASKED == 0) return null
        val size = when (val short = second and SIZE) {
            TWO_BYTES -> source.readUnsignedShort().toLong()
            EIGHT_BYTES -> source.readLong()
            else -> short.toLong()
        }
        if (size !in 0..limit) return null
        val mask = ByteArray(4).also(source::readFully)
        val body = ByteArray(size.toInt()).also(source::readFully)
        for (index in body.indices) body[index] = (body[index].toInt() xor mask[index % 4].toInt()).toByte()
        return body
    }

    private companion object {
        const val CONTINUATION = 0
        const val TEXT = 1
        const val CLOSE = 8
        const val PING = 9
        const val PONG = 10
        const val OPCODE = 0x0F
        const val FINAL = 0x80
        const val MASKED = 0x80
        const val SIZE = 0x7F
        const val TWO_BYTES = 126
        const val EIGHT_BYTES = 127

        val GOODBYE = frame(CLOSE, ByteBuffer.allocate(2).putShort(REPLACED.toShort()).array())

        fun frame(opcode: Int, body: ByteArray): ByteArray {
            val head = ByteBuffer.allocate(10).put((FINAL or opcode).toByte())
            when {
                body.size < TWO_BYTES -> head.put(body.size.toByte())
                body.size <= 0xFFFF -> head.put(TWO_BYTES.toByte()).putShort(body.size.toShort())
                else -> head.put(EIGHT_BYTES.toByte()).putLong(body.size.toLong())
            }
            return head.array().copyOf(head.position()) + body
        }
    }
}
