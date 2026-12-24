package wasl.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.util.Consumer
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

public class SignInFlow(
    private val activity: ComponentActivity,
    private val engine: WebViewAiEngine,
) {
    internal enum class Ending { ANSWERED, CANCELLED, LOST }

    private val opener: (Uri) -> Unit = ::open
    private val launcher = AuthTabIntent.registerActivityResultLauncher(activity) { result ->
        when (endingOf(result.resultCode)) {
            Ending.ANSWERED -> engine.signIns.returned(result.resultUri?.toString())
            Ending.CANCELLED -> engine.signIns.cancelled()
            Ending.LOST -> engine.signIns.lost()
        }
    }

    init {
        engine.openSignIn = opener
        val links = Consumer<Intent>(::offer)
        activity.addOnNewIntentListener(links)
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = engine.signIns.resumed()

            override fun onDestroy(owner: LifecycleOwner) {
                activity.removeOnNewIntentListener(links)
                if (engine.openSignIn === opener) engine.openSignIn = null
            }
        })
        activity.intent?.let(::offer)
    }

    internal fun endingOf(resultCode: Int): Ending = when (resultCode) {
        AuthTabIntent.RESULT_OK -> Ending.ANSWERED
        AuthTabIntent.RESULT_CANCELED -> Ending.CANCELLED
        else -> Ending.LOST
    }

    private fun offer(intent: Intent) {
        intent.dataString?.let(engine.signIns::offered)
    }

    private fun open(url: Uri) {
        val browser = CustomTabsClient.getPackageName(activity, emptyList())
        val hasAuthTab = browser != null && CustomTabsClient.isAuthTabSupported(activity, browser)
        engine.signIns.opened(inCustomTab = !hasAuthTab)
        try {
            if (hasAuthTab) openAuthTab(url, browser) else openCustomTab(url, browser)
        } catch (_: ActivityNotFoundException) {
            engine.signIns.lost()
        }
    }

    private fun openAuthTab(url: Uri, browser: String?) {
        val tab = AuthTabIntent.Builder().build()
        tab.intent.setPackage(browser)
        tab.launch(launcher, url, engine.config.host, engine.config.pagePath)
    }

    private fun openCustomTab(url: Uri, browser: String?) {
        val tab = CustomTabsIntent.Builder().build()
        tab.intent.setPackage(browser)
        tab.launchUrl(activity, url)
    }
}
