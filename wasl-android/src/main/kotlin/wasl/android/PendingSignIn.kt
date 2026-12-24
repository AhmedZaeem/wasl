package wasl.android

import wasl.core.CallbackGate

internal class PendingSignIn(
    callback: String,
    now: () -> Long,
    private val onAccepted: (String) -> Unit,
    private val onEnded: (String) -> Unit,
) {
    private val gate = CallbackGate(callback, now)
    private var inCustomTab = false

    fun opened(inCustomTab: Boolean) {
        gate.begin()
        this.inCustomTab = inCustomTab
    }

    fun returned(uri: String?) {
        if (uri == null || !offered(uri)) lost()
    }

    fun offered(uri: String): Boolean {
        val accepted = gate.accept(uri) ?: return false
        inCustomTab = false
        onAccepted(accepted)
        return true
    }

    fun resumed() {
        if (inCustomTab) cancelled()
    }

    fun cancelled() = end("sign_in_cancelled")

    fun lost() = end("sign_in_lost")

    fun clear() {
        gate.cancel()
        inCustomTab = false
    }

    private fun end(failure: String) {
        clear()
        onEnded(failure)
    }
}
