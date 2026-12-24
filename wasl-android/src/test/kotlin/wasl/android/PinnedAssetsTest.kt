package wasl.android

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.runner.RunWith
import wasl.core.PagePolicy

@RunWith(AndroidJUnit4::class)
class PinnedAssetsTest {
    private val policy = PagePolicy(hasSiteKey = false)
    private val assets =
        PinnedAssets(ApplicationProvider.getApplicationContext<Context>().assets, testConfig(), policy)

    private fun get(address: String) = assets.responseFor(Uri.parse(address))

    @Test
    fun `the page comes from the app with the policy as a header`() {
        val page = assertNotNull(get("$PAGE?code=abc&state=def"))

        assertEquals(200, page.statusCode)
        assertEquals("text/html", page.mimeType)
        assertEquals(policy.contentSecurityPolicy, page.responseHeaders["Content-Security-Policy"])
        assertEquals("nosniff", page.responseHeaders["X-Content-Type-Options"])
    }

    @Test
    fun `the script has a script type`() {
        assertEquals("text/javascript", get("$ORIGIN/assets/wasl/engine.js")?.mimeType)
    }

    @Test
    fun `anything else on the origin is an empty 404 and never reaches the network`() {
        val missing = listOf(
            "$ORIGIN/assets/wasl/missing.js",
            "$ORIGIN/assets/wasl/licenses",
            "$ORIGIN/assets/wasl/",
            "$ORIGIN/assets/wasl/%2e%2e/secret.txt",
            "$ORIGIN/assets/wasl/a%2f..%2f..%2fsecret.txt",
            "$ORIGIN/assets/other.html",
            "$ORIGIN/",
            ORIGIN,
        )
        for (address in missing) {
            val response = assertNotNull(get(address), address)
            assertEquals(404, response.statusCode, address)
            assertEquals(0, response.data.readBytes().size, address)
            assertEquals(policy.contentSecurityPolicy, response.responseHeaders["Content-Security-Policy"])
        }
    }

    @Test
    fun `other hosts and plain http are not answered here`() {
        assertNull(get("https://openrouter.ai/assets/wasl/index.html"))
        assertNull(get("http://wasl.example/assets/wasl/index.html"))
    }
}
