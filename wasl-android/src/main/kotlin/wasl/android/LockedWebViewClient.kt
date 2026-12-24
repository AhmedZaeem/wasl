package wasl.android

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import wasl.core.PagePolicy

internal class LockedWebViewClient(
    private val policy: PagePolicy,
    private val host: String,
    private val assets: PinnedAssets,
    private val egress: EgressGate,
    private val onSignIn: (String) -> Unit,
    private val onGone: (WebView) -> Unit,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val address = request.url.toString()
        if (request.isForMainFrame && policy.allowsSignIn(address)) onSignIn(address)
        return true
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (request.isForMainFrame && url.host != host) return egress.refused()
        return egress.refusalOf(url) ?: assets.responseFor(url)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onGone(view)
        return true
    }
}
