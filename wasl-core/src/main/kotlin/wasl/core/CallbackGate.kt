package wasl.core

public class CallbackGate(
    private val callback: String,
    private val now: () -> Long,
) {
    private var startedAt: Long? = null

    init {
        require(callback.startsWith("https://") && callback.none { it == '?' || it == '#' }) {
            "The callback must be an https address without a query or a fragment"
        }
    }

    @Synchronized
    public fun begin() {
        startedAt = now()
    }

    @Synchronized
    public fun cancel() {
        startedAt = null
    }

    @Synchronized
    public fun accept(uri: String): String? {
        val started = startedAt ?: return null
        if (now() - started >= PENDING_MS) {
            startedAt = null
            return null
        }
        val prefix = "$callback?"
        if (!uri.startsWith(prefix) || !isAnswer(uri.substring(prefix.length))) return null
        startedAt = null
        return uri
    }

    private fun isAnswer(query: String): Boolean {
        if (!isWellFormed(query)) return false
        val pairs = query.split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }
        val names = pairs.map { it.first }
        return names.all { it in PARAMS } &&
            names.toSet().size == names.size &&
            pairs.all { (_, value) -> value.length < MAX_VALUE } &&
            pairs.any { (name, value) -> name in ANSWERS && value.isNotEmpty() }
    }

    private fun isWellFormed(query: String): Boolean = query.withIndex().all { (index, char) ->
        if (char == '%') {
            val code = query.substring(index + 1, minOf(index + 3, query.length))
            code.length == 2 && code.all { it in HEX }
        } else {
            char in LETTERS
        }
    }

    private companion object {
        const val PENDING_MS = 10 * 60_000L
        const val MAX_VALUE = 2048
        val PARAMS = setOf("code", "state", "error", "error_description", "error_uri", "iss")
        val ANSWERS = setOf("code", "error")
        val HEX = (('0'..'9') + ('a'..'f') + ('A'..'F')).toSet()
        val LETTERS = (('0'..'9') + ('a'..'z') + ('A'..'Z') + "._~!$'()*+,;:@/?&=-".toList()).toSet()
    }
}
