package wasl.android

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import wasl.core.Decoded
import wasl.core.RejectReason

internal class BridgeGate(
    private val origin: String,
    private val onText: (String, JavaScriptReplyProxy) -> Unit,
    private val onRejected: (Decoded.Rejected) -> Unit,
) : WebViewCompat.WebMessageListener {
    @SuppressLint("RequiresFeature")
    fun attachTo(view: WebView) = WebViewCompat.addWebMessageListener(view, NAME, setOf(origin), this)

    override fun onPostMessage(
        view: WebView,
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy,
    ) {
        val text = if (message.type == WebMessageCompat.TYPE_STRING) message.data else null
        val reason = when {
            sourceOrigin.toString() != origin -> RejectReason.WRONG_ORIGIN
            !isMainFrame -> RejectReason.NOT_MAIN_FRAME
            text == null -> RejectReason.NOT_JSON
            else -> return onText(text, replyProxy)
        }
        onRejected(Decoded.Rejected(reason, null, sizeOf(message)))
    }

    private fun sizeOf(message: WebMessageCompat): Int =
        if (message.type == WebMessageCompat.TYPE_STRING) {
            message.data.orEmpty().encodeToByteArray().size
        } else {
            message.arrayBuffer.size
        }

    private companion object {
        const val NAME = "waslHost"
    }
}
