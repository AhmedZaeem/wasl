package wasl.android

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.InputStream

internal class EgressGate(private val allowed: Set<String>) {
    fun refusalOf(url: Uri): WebResourceResponse? =
        if (isAllowed(url)) null else refused()

    fun refused(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), emptyBody())

    private fun isAllowed(url: Uri): Boolean =
        url.scheme == "https" && url.host in allowed && (url.port == -1 || url.port == 443)
}

internal fun emptyBody(): InputStream = ByteArrayInputStream(ByteArray(0))
