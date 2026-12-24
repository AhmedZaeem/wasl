package wasl.android

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.content.IntentCompat
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.PostMessageService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import wasl.core.CardDesk
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.SheetState
import wasl.core.ToolHost

@RunWith(AndroidJUnit4::class)
class BrowserSheetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val desk = CardDesk()
    private val sheet = BrowserSheet(
        context = context,
        config = SheetConfig(ORIGIN),
        system = "",
        tools = ToolHost(emptyList(), GrantStore({ 0 }), MemoryReceiptStore(), desk),
        desk = desk,
    )

    @AfterTest
    fun close() = sheet.close()

    private fun installBrowser(name: String) {
        val packages = shadowOf(context.packageManager)
        val service = ComponentName(name, "$name.Tabs")
        packages.addServiceIfNotPresent(service)
        packages.addIntentFilterForService(service, IntentFilter(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION))
    }

    @Test
    fun unsupported_browser_is_reported() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create()
        sheet.attach(activity.get())
        activity.start()

        sheet.open()

        assertEquals(SheetState.Lost("browser_missing"), sheet.state.value)
    }

    @Test
    fun `a browser that is not the default one is found`() {
        assertNull(sheetBrowserOf(context))

        installBrowser("other.browser")

        assertEquals("other.browser", sheetBrowserOf(context))
    }

    @Test
    fun `a chosen browser is used only when it offers custom tabs`() {
        installBrowser("other.browser")
        installBrowser("chosen.browser")

        assertEquals("chosen.browser", sheetBrowserOf(context, "chosen.browser"))
        assertNull(sheetBrowserOf(context, "missing.browser"))
    }

    @Test
    fun `an address with a token never goes to an app that only offers tabs`() {
        installBrowser("other.browser")

        assertNull(sheetBrowserOf(context, chosen = null, onlyDefault = true))
        assertNull(sheetBrowserOf(context, "missing.browser", onlyDefault = true))
        assertEquals("other.browser", sheetBrowserOf(context, "other.browser", onlyDefault = true))
    }

    @Test
    fun `an address with a token names its browser and lets no other app answer`() {
        val intent = tabIntent("http://127.0.0.1:50001/#wasl=secret", "other.browser", session = null)

        assertEquals("other.browser", intent.`package`)
        assertEquals("http://127.0.0.1:50001/#wasl=secret", intent.dataString)
        assertNull(intent.selector)
        assertNull(intent.clipData)
    }

    @Test
    fun `the browser is asked to keep the app awake while the tab is open`() {
        val intent = tabIntent("http://127.0.0.1:50001/", "other.browser", session = null).keepingAwake(context)

        val service = checkNotNull(
            IntentCompat.getParcelableExtra(intent, "android.support.customtabs.extra.KEEP_ALIVE", Intent::class.java),
        )
        val declared = checkNotNull(service.component)
        assertEquals(context.packageName, declared.packageName)
        assertEquals(true, context.packageManager.getServiceInfo(declared, 0).exported)
        assertNotNull(Robolectric.buildService(TabKeepAlive::class.java).create().get().onBind(service))
    }

    @Test
    fun `the tab is a fixed bottom sheet that leaves the app usable`() {
        val intent = sheetIntent(SheetConfig(ORIGIN), "other.browser", session = null, height = 1_600)

        assertEquals("$ORIGIN/sheet", intent.dataString)
        assertEquals("other.browser", intent.`package`)
        assertEquals(1_600, intent.getIntExtra(CustomTabsIntent.EXTRA_INITIAL_ACTIVITY_HEIGHT_PX, 0))
        assertEquals(
            CustomTabsIntent.ACTIVITY_HEIGHT_FIXED,
            intent.getIntExtra(CustomTabsIntent.EXTRA_ACTIVITY_HEIGHT_RESIZE_BEHAVIOR, -1),
        )
        assertFalse(intent.getBooleanExtra(CustomTabsIntent.EXTRA_DISABLE_BACKGROUND_INTERACTION, true))
        val options = intent.getBundleExtra(StartActivityForResult.EXTRA_ACTIVITY_OPTIONS_BUNDLE)
        val letsTouchesThrough = ActivityOptions.makeBasic().apply { setAllowPassThroughOnTouchOutside(true) }.toBundle()
        val name = letsTouchesThrough.keySet().single { "PassThrough" in it }
        assertEquals(true, options?.getBoolean(name))
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `a card needs 240 dp above the tab`() {
        assertTrue(hasRoomAbove(top = 720, state = CustomTabsCallback.ACTIVITY_LAYOUT_STATE_BOTTOM_SHEET, density = 3f))
        assertFalse(hasRoomAbove(top = 719, state = CustomTabsCallback.ACTIVITY_LAYOUT_STATE_BOTTOM_SHEET, density = 3f))
        assertFalse(hasRoomAbove(top = 900, state = CustomTabsCallback.ACTIVITY_LAYOUT_STATE_FULL_SCREEN, density = 3f))
    }

    @Test
    fun `the sheet address is a plain https page`() {
        assertEquals("$ORIGIN/review", SheetConfig(ORIGIN, "/review").url)
        for (origin in listOf("http://wasl.example", "$ORIGIN/", "$ORIGIN:8443", "")) {
            assertFailsWith<IllegalArgumentException>(origin) { SheetConfig(origin) }
        }
        for (path in listOf("sheet", "/sheet?x=1", "/../sheet", "//other.example")) {
            assertFailsWith<IllegalArgumentException>(path) { SheetConfig(ORIGIN, path) }
        }
    }

    @Test
    fun `the browser can reach the message service`() {
        val service = context.packageManager.getServiceInfo(
            ComponentName(context, PostMessageService::class.java),
            PackageManager.ComponentInfoFlags.of(0),
        )

        assertTrue(service.exported)
    }

    @Test
    fun `opening needs a screen`() {
        assertFailsWith<IllegalStateException> { sheet.open() }
    }
}
