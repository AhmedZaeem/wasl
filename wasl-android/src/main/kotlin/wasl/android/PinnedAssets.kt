package wasl.android

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.IOException
import java.io.InputStream
import wasl.core.PagePolicy

internal class PinnedAssets(
    private val assets: AssetManager,
    config: WaslConfig,
    policy: PagePolicy,
) : WebViewAssetLoader.PathHandler {
    private val folder = config.pagePath.substringBeforeLast('/').removePrefix("/")
    private val page = config.pagePath.substringAfterLast('/')
    private val headers = mapOf(
        "Content-Security-Policy" to policy.contentSecurityPolicy,
        "X-Content-Type-Options" to "nosniff",
    )
    private val loader = WebViewAssetLoader.Builder()
        .setDomain(config.host)
        .addPathHandler("/", this)
        .build()
    private val origin = config.host

    fun responseFor(url: Uri): WebResourceResponse? =
        loader.shouldInterceptRequest(url) ?: if (isOrigin(url)) missing() else null

    override fun handle(path: String): WebResourceResponse {
        val name = nameOf(path) ?: return missing()
        val body = open(name) ?: return missing()
        return WebResourceResponse(typeOf(name), "utf-8", 200, "OK", headers, body)
    }

    private fun isOrigin(url: Uri) = url.scheme == "https" && url.authority == origin

    private fun nameOf(path: String): String? {
        val name = if (folder.isEmpty()) path else path.removePrefix("$folder/").takeIf { it != path }
        return when {
            name == null || !NAME.matches(name) -> null
            name == page -> "index.html"
            else -> name
        }
    }

    private fun open(name: String): InputStream? = try {
        assets.open("wasl/$name")
    } catch (_: IOException) {
        null
    }

    private fun missing() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, emptyBody())

    private fun typeOf(name: String) = when (name.substringAfterLast('.')) {
        "html" -> "text/html"
        "js" -> "text/javascript"
        "css" -> "text/css"
        "txt" -> "text/plain"
        else -> "application/octet-stream"
    }

    private companion object {
        val NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*(/[A-Za-z0-9_-][A-Za-z0-9._-]*)*")
    }
}
