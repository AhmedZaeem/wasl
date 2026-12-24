package lgtm.core.bugs.broken

suspend fun <T> retry(times: Int, block: suspend () -> T): T? {
    repeat(times) {
        try {
            return block()
        } catch (e: Exception) {
            println("Attempt ${it + 1} failed: $e")
        }
    }
    return null
}
