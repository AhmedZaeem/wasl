package lgtm.core.bugs.fixed

import kotlinx.coroutines.CancellationException

suspend fun <T> retry(times: Int, block: suspend () -> T): T? {
    repeat(times) {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("Attempt ${it + 1} failed: $e")
        }
    }
    return null
}
