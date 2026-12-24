package wasl.android

import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import androidx.webkit.JavaScriptExecutionException
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewOutcomeReceiver

internal const val ORIGIN = "https://wasl.example"
internal const val PAGE = "$ORIGIN/assets/wasl/index.html"

internal fun testConfig(siteKey: String? = null) = WaslConfig(ORIGIN, model = "free/model", siteKey = siteKey)

internal class FakeReply : JavaScriptReplyProxy() {
    val posted = mutableListOf<String>()

    override fun postMessage(message: String) {
        posted += message
    }

    override fun postMessage(arrayBuffer: ByteArray): Unit = error("Only text is sent")

    override fun executeJavaScript(
        script: String,
        receiver: WebViewOutcomeReceiver<String, JavaScriptExecutionException>?,
    ): Unit = error("Scripts are never injected")
}

internal class FakeRequest(private val address: String, private val mainFrame: Boolean = false) : WebResourceRequest {
    override fun getUrl(): Uri = Uri.parse(address)
    override fun isForMainFrame(): Boolean = mainFrame
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = "GET"
    override fun getRequestHeaders(): Map<String, String> = emptyMap()
}

@Suppress("DEPRECATION")
internal class FakeCrash : RenderProcessGoneDetail() {
    override fun didCrash(): Boolean = true
    override fun rendererPriorityAtExit(): Int = 0
}
