package wasl.android

import android.content.Context
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import wasl.core.PagePolicy

@RunWith(AndroidJUnit4::class)
class LockedWebViewClientTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val view = WebView(context)
    private val policy = PagePolicy(hasSiteKey = false)
    private val signIns = mutableListOf<String>()
    private val gone = mutableListOf<WebView>()
    private val client = LockedWebViewClient(
        policy = policy,
        host = "wasl.example",
        assets = PinnedAssets(context.assets, testConfig(), policy),
        egress = EgressGate(policy.egressHosts + "wasl.example"),
        onSignIn = { signIns += it },
        onGone = { gone += it },
    )

    private fun navigate(address: String, mainFrame: Boolean = true) =
        client.shouldOverrideUrlLoading(view, FakeRequest(address, mainFrame))

    private fun statusOf(address: String, mainFrame: Boolean = false) =
        client.shouldInterceptRequest(view, FakeRequest(address, mainFrame))?.statusCode

    @Test
    fun `a sign in address goes to the callback and not to the page`() {
        val address = "https://openrouter.ai/auth?callback_url=x"

        assertTrue(navigate(address))
        assertEquals(listOf(address), signIns)
    }

    @Test
    fun `every other navigation is refused`() {
        for (address in listOf(PAGE, "https://openrouter.ai/keys", "https://example.com/", "intent://x", "tel:1")) {
            assertTrue(navigate(address), address)
        }
        assertTrue(navigate("https://openrouter.ai/auth?x=1", mainFrame = false))
        assertEquals(emptyList(), signIns)
    }

    @Test
    fun `requests pass both gates`() {
        assertEquals(200, statusOf(PAGE, mainFrame = true))
        assertEquals(404, statusOf("$ORIGIN/favicon.ico"))
        assertEquals(403, statusOf("https://example.com/x"))
        assertNull(statusOf("https://openrouter.ai/api/v1/models"))
    }

    @Test
    fun `a provider never becomes the page`() {
        assertEquals(403, statusOf("https://openrouter.ai/", mainFrame = true))
    }

    @Test
    fun `a dead renderer is handled and reported`() {
        assertTrue(client.onRenderProcessGone(view, FakeCrash()))
        assertEquals(listOf(view), gone)
    }
}
