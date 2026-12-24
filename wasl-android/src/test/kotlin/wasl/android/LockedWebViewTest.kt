package wasl.android

import android.content.Context
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebSettings
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class LockedWebViewTest {
    private val view = lockedWebView(ApplicationProvider.getApplicationContext<Context>(), WebViewClient())
    private val chrome = checkNotNull(shadowOf(view).webChromeClient)

    @Test
    fun `settings give the page only scripts and storage`() {
        with(view.settings) {
            assertTrue(javaScriptEnabled)
            assertTrue(domStorageEnabled)
            assertFalse(allowFileAccess)
            assertFalse(allowContentAccess)
            assertFalse(supportMultipleWindows())
            assertFalse(javaScriptCanOpenWindowsAutomatically)
            assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, mixedContentMode)
        }
    }

    @Test
    fun `web permissions are denied`() {
        var denied = false
        chrome.onPermissionRequest(object : PermissionRequest() {
            override fun getOrigin(): Uri = Uri.parse(ORIGIN)
            override fun getResources() = arrayOf(RESOURCE_AUDIO_CAPTURE)
            override fun grant(resources: Array<String>) = error("granted")
            override fun deny() {
                denied = true
            }
        })

        assertTrue(denied)
    }

    @Test
    fun `location is denied and not remembered`() {
        val answers = mutableListOf<Pair<Boolean, Boolean>>()
        chrome.onGeolocationPermissionsShowPrompt(ORIGIN, GeolocationPermissions.Callback { _, allow, retain ->
            answers += allow to retain
        })

        assertEquals(listOf(false to false), answers)
    }

    @Test
    fun `file choosers get no file`() {
        val answers = mutableListOf<Array<Uri>?>()
        val handled = chrome.onShowFileChooser(view, ValueCallback { answers += it }, null)

        assertTrue(handled)
        assertNull(answers.single())
    }
}
