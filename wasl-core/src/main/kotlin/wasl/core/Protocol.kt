package wasl.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull

public sealed interface Decoded {
    public data class Ok(val message: PageMessage) : Decoded
    public data class Rejected(val reason: RejectReason, val type: String?, val bytes: Int) : Decoded
}

public enum class RejectReason {
    TOO_LARGE,
    NOT_JSON,
    WRONG_VERSION,
    UNKNOWN_TYPE,
    BAD_FIELDS,
    OLD_EPOCH,
    WRONG_ORIGIN,
    NOT_MAIN_FRAME,
}

public class MessageTooLarge(type: String, bytes: Int) :
    IllegalArgumentException("The message $type is $bytes bytes, over its limit")

public object Protocol {
    public const val VERSION: Int = 1

    private const val KB = 1024
    private const val MAX_PAGE_BYTES = 256 * KB
    private const val MAX_DEPTH = 64
    private const val MAX_REPORTED_TYPE = 32

    private val json = Json {
        encodeDefaults = false
        explicitNulls = false
    }

    private val pageLimits = mapOf(
        "ready" to 4 * KB,
        "state" to 8 * KB,
        "delta" to 8 * KB,
        "toolStarted" to 32 * KB,
        "approvalAsk" to 32 * KB,
        "toolCall" to 32 * KB,
        "cancel" to 1 * KB,
        "done" to MAX_PAGE_BYTES,
        "failed" to 4 * KB,
        "pong" to 1 * KB,
    )

    public fun decode(raw: String, epoch: String?): Decoded {
        val bytes = utf8Size(raw)
        fun rejected(reason: RejectReason, type: String? = null) =
            Decoded.Rejected(reason, type?.take(MAX_REPORTED_TYPE), bytes)

        if (bytes > MAX_PAGE_BYTES) return rejected(RejectReason.TOO_LARGE)
        val fields = parse(raw) ?: return rejected(RejectReason.NOT_JSON)
        val type = (fields["type"] as? JsonPrimitive)?.contentOrNull
        if ((fields["v"] as? JsonPrimitive)?.intOrNull != VERSION) return rejected(RejectReason.WRONG_VERSION, type)
        val limit = pageLimits[type] ?: return rejected(RejectReason.UNKNOWN_TYPE, type)
        if (bytes > limit) return rejected(RejectReason.TOO_LARGE, type)
        if (type != "ready" && !belongsTo(epoch, fields)) return rejected(RejectReason.OLD_EPOCH, type)
        return try {
            Decoded.Ok(json.decodeFromJsonElement<PageMessage>(JsonObject(fields - "v")))
        } catch (_: IllegalArgumentException) {
            rejected(RejectReason.BAD_FIELDS, type)
        }
    }

    public fun encode(message: HostMessage): String {
        val fields = json.encodeToJsonElement(message) as JsonObject
        val raw = JsonObject(mapOf<String, JsonElement>("v" to JsonPrimitive(VERSION)) + fields).toString()
        val bytes = utf8Size(raw)
        if (bytes > limitOf(message)) {
            throw MessageTooLarge(message::class.simpleName.orEmpty(), bytes)
        }
        return raw
    }

    private fun limitOf(message: HostMessage): Int = when (message) {
        is HostMessage.Ask -> 256 * KB
        is HostMessage.Reply -> 64 * KB
        is HostMessage.Init -> if (message.tools == null) 8 * KB else 64 * KB
        is HostMessage.Stop,
        is HostMessage.SignIn,
        is HostMessage.CancelSignIn,
        is HostMessage.SignOut,
        is HostMessage.Ping,
        is HostMessage.Resumed,
        -> 1 * KB
    }

    private fun belongsTo(epoch: String?, fields: JsonObject): Boolean =
        epoch != null && (fields["epoch"] as? JsonPrimitive)?.contentOrNull == epoch

    private fun parse(raw: String): JsonObject? {
        if (isTooDeep(raw)) return null
        return try {
            json.parseToJsonElement(raw) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }

    private fun isTooDeep(raw: String): Boolean {
        var depth = 0
        var inText = false
        var escaped = false
        for (char in raw) {
            when {
                escaped -> escaped = false
                inText && char == '\\' -> escaped = true
                char == '"' -> inText = !inText
                inText -> Unit
                char == '{' || char == '[' -> if (++depth > MAX_DEPTH) return true
                char == '}' || char == ']' -> depth--
            }
        }
        return false
    }

    private fun utf8Size(text: String): Int {
        var size = 0
        var index = 0
        while (index < text.length) {
            val char = text[index]
            size += when {
                char.code < 0x80 -> 1
                char.code < 0x800 -> 2
                char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate() -> {
                    index++
                    4
                }
                else -> 3
            }
            index++
        }
        return size
    }
}
