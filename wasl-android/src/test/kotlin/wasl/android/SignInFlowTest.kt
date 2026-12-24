package wasl.android

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowActivity
import wasl.core.CardDesk
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.ToolHost

@RunWith(AndroidJUnit4::class)
class SignInFlowTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = WebViewAiEngine(
        context = context,
        config = testConfig(),
        tools = ToolHost(emptyList(), GrantStore({ 0 }), MemoryReceiptStore(), CardDesk()),
        scope = scope,
        onRejected = {},
        now = { 0 },
        isSupported = true,
        attach = { _, _ -> },
    )
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).create()
    private val flow = SignInFlow(activity.get(), engine)

    private fun installBrowser(authTab: Boolean) {
        val packages = shadowOf(context.packageManager)
        val browser = ComponentName("browser", "browser.Main")
        packages.addActivityIfNotPresent(browser)
        packages.addIntentFilterForActivity(browser, IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("http")
            addDataScheme("https")
        })
        val service = ComponentName("browser", "browser.Tabs")
        packages.addServiceIfNotPresent(service)
        packages.addIntentFilterForService(
            service,
            IntentFilter(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION).apply {
                if (authTab) addCategory("androidx.browser.auth.category.AuthTab")
            },
        )
    }

    private fun open(): ShadowActivity.IntentForResult {
        engine.start()
        activity.start().resume()
        assertNotNull(engine.openSignIn).invoke(Uri.parse("https://openrouter.ai/auth?x=1"))
        return shadowOf(activity.get()).nextStartedActivityForResult
    }

    private fun loaded() = shadowOf(engine.webView.value).lastLoadedUrl

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun `a browser with auth tab gets one for the callback address`() {
        installBrowser(authTab = true)
        val intent = open().intent

        assertTrue(intent.getBooleanExtra(AuthTabIntent.EXTRA_LAUNCH_AUTH_TAB, false))
        assertEquals("wasl.example", intent.getStringExtra(AuthTabIntent.EXTRA_HTTPS_REDIRECT_HOST))
        assertEquals("/assets/wasl/index.html", intent.getStringExtra(AuthTabIntent.EXTRA_HTTPS_REDIRECT_PATH))
    }

    @Test
    fun `the auth tab answer loads in the page`() {
        installBrowser(authTab = true)
        val started = open()
        shadowOf(activity.get()).receiveResult(
            started.intent,
            Activity.RESULT_OK,
            Intent().setData(Uri.parse("$PAGE?code=a")),
        )

        assertEquals("$PAGE?code=a", loaded())
    }

    @Test
    fun `a browser without auth tab gets a custom tab and answers with a link`() {
        installBrowser(authTab = false)
        val intent = open().intent
        assertFalse(intent.hasExtra(AuthTabIntent.EXTRA_LAUNCH_AUTH_TAB))

        activity.pause()
        activity.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("$PAGE?code=a")))
        activity.resume()

        assertEquals("$PAGE?code=a", loaded())
    }

    @Test
    fun `a link without a sign in is ignored`() {
        engine.start()
        activity.start().resume().newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("$PAGE?code=a")))

        assertEquals(PAGE, loaded())
    }

    @Test
    fun `a destroyed activity lets go of the engine`() {
        activity.start().resume().pause().stop().destroy()

        assertNull(engine.openSignIn)
    }

    @Test
    fun `each auth tab result has one meaning`() {
        assertEquals(SignInFlow.Ending.ANSWERED, flow.endingOf(AuthTabIntent.RESULT_OK))
        assertEquals(SignInFlow.Ending.CANCELLED, flow.endingOf(AuthTabIntent.RESULT_CANCELED))
        for (code in listOf(
            AuthTabIntent.RESULT_VERIFICATION_FAILED,
            AuthTabIntent.RESULT_VERIFICATION_TIMED_OUT,
            AuthTabIntent.RESULT_UNKNOWN_CODE,
        )) {
            assertEquals(SignInFlow.Ending.LOST, flow.endingOf(code))
        }
    }
}
