package wasl.android

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import androidx.core.net.toUri

internal const val SHEET_HEIGHT = 0.55f
private const val CARD_ROOM_DP = 240
private const val MESSAGE_ORIGIN = "androidx.browser.customtabs.POST_MESSAGE_ORIGIN"

internal fun sheetBrowserOf(context: Context, chosen: String? = null, onlyDefault: Boolean = false): String? {
    val offered = context.packageManager
        .queryIntentServices(Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION), 0)
        .map { it.serviceInfo.packageName }
    if (chosen != null) return chosen.takeIf(offered::contains)
    return CustomTabsClient.getPackageName(context, emptyList()) ?: offered.firstOrNull().takeUnless { onlyDefault }
}

internal fun sheetIntent(config: SheetConfig, browser: String, session: CustomTabsSession?, height: Int): Intent {
    val tab = CustomTabsIntent.Builder(session)
        .setInitialActivityHeightPx(height, CustomTabsIntent.ACTIVITY_HEIGHT_FIXED)
        .setBackgroundInteractionEnabled(true)
        .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
        .build()
    return tab.intent
        .setPackage(browser)
        .setData(config.url.toUri())
        .putExtra(StartActivityForResult.EXTRA_ACTIVITY_OPTIONS_BUNDLE, tab.startAnimationBundle)
}

internal fun tabIntent(address: String, browser: String, session: CustomTabsSession?): Intent =
    CustomTabsIntent.Builder(session)
        .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
        .build().intent
        .setPackage(browser)
        .setData(address.toUri())

internal fun hasRoomAbove(top: Int, state: Int, density: Float): Boolean =
    state != CustomTabsCallback.ACTIVITY_LAYOUT_STATE_FULL_SCREEN && top >= CARD_ROOM_DP * density

internal class CustomTabBrowser(
    private val context: Context,
    private val chosen: String?,
    site: String?,
    private val screenHeight: () -> Int,
    private val launch: (Intent) -> Unit,
    private val intentFor: (String, CustomTabsSession) -> Intent,
) : SheetBrowser {
    private var connection: Connection? = null
    private var session: CustomTabsSession? = null
    private val origin = site?.toUri()

    override fun open(events: SheetEvents): Boolean {
        close()
        val browser = sheetBrowserOf(context, chosen, onlyDefault = origin == null) ?: return false
        val next = Connection(browser, events)
        connection = next
        return CustomTabsClient.bindCustomTabsService(context, browser, next)
    }

    fun again(): Intent? {
        val opened = session ?: return null
        return connection?.let { intentFor(it.browser, opened) }
    }

    override fun requestChannel(): Boolean =
        origin != null && session?.requestPostMessageChannel(origin, origin, Bundle()) == true

    override fun post(text: String): Boolean =
        session?.postMessage(text, null) == CustomTabsService.RESULT_SUCCESS

    override fun close() {
        connection?.let(context::unbindService)
        connection = null
        session = null
    }

    private inner class Connection(
        val browser: String,
        private val events: SheetEvents,
    ) : CustomTabsServiceConnection() {
        private var isOpened = false

        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            if (connection !== this || isOpened) return
            isOpened = true
            client.warmup(0)
            val opened = client.newSession(Callback(this, events)) ?: return events.refused()
            session = opened
            try {
                launch(intentFor(browser, opened))
            } catch (_: ActivityNotFoundException) {
                return events.refused()
            }
            if (origin == null) return events.verified(true)
            if (!opened.validateRelationship(CustomTabsService.RELATION_USE_AS_ORIGIN, origin, null)) {
                events.verified(false)
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (connection === this) events.disconnected()
        }
    }

    private inner class Callback(
        private val owner: Connection,
        private val events: SheetEvents,
    ) : CustomTabsCallback() {
        private inline fun whenCurrent(block: () -> Unit) {
            if (connection === owner) block()
        }

        override fun onNavigationEvent(navigationEvent: Int, extras: Bundle?) = whenCurrent {
            when (navigationEvent) {
                NAVIGATION_STARTED -> events.navigated(SheetEvent.STARTED)
                NAVIGATION_FINISHED -> events.navigated(SheetEvent.FINISHED)
                NAVIGATION_FAILED -> events.navigated(SheetEvent.FAILED)
                NAVIGATION_ABORTED -> Unit
                TAB_SHOWN -> events.navigated(SheetEvent.SHOWN)
                TAB_HIDDEN -> events.navigated(SheetEvent.HIDDEN)
            }
        }

        override fun onRelationshipValidationResult(
            relation: Int,
            requestedOrigin: Uri,
            result: Boolean,
            extras: Bundle?,
        ) = whenCurrent {
            if (relation == CustomTabsService.RELATION_USE_AS_ORIGIN && requestedOrigin == origin) {
                events.verified(result)
            }
        }

        override fun onMessageChannelReady(extras: Bundle?) = whenCurrent { events.channelReady() }

        override fun onPostMessage(message: String, extras: Bundle?) = whenCurrent {
            events.message(message, extras?.getString(MESSAGE_ORIGIN))
        }

        override fun onActivityLayout(left: Int, top: Int, right: Int, bottom: Int, state: Int, extras: Bundle) =
            whenCurrent {
                val density = context.resources.displayMetrics.density
                events.laidOut(screenHeight() - top, hasRoomAbove(top, state, density))
            }
    }
}
