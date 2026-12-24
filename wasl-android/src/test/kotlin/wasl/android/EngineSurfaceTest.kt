package wasl.android

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineSurfaceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val views = MutableStateFlow<WebView?>(WebView(context))

    private fun show() = rule.setContent {
        EngineSurface(views) { Box(Modifier.fillMaxSize().testTag("cover")) }
    }

    @Test
    fun `the page is attached under the cover and hidden from talkback`() {
        show()

        rule.onNodeWithTag("cover").assertIsDisplayed()
        val holder = assertNotNull(views.value?.parent) as ViewGroup
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, holder.importantForAccessibility)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, holder.descendantFocusability)
    }

    @Test
    fun `touches never reach the page`() {
        var touches = 0
        views.value?.setOnTouchListener { _, _ ->
            touches++
            true
        }
        show()
        rule.onNodeWithTag("cover").performTouchInput { click() }

        assertEquals(0, touches)
    }

    @Test
    fun `a new webview takes the place of the old one`() {
        show()
        val old = assertNotNull(views.value)
        val holder = old.parent
        views.value = WebView(context)
        rule.waitForIdle()

        assertNull(old.parent)
        assertSame(holder, views.value?.parent)
    }

    @Test
    fun `leaving the screen releases the webview`() {
        var shown by mutableStateOf(true)
        rule.setContent { if (shown) EngineSurface(views) {} }
        rule.waitForIdle()
        shown = false
        rule.waitForIdle()

        assertNull(views.value?.parent)
    }
}
