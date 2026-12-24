package wasl.android

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow

@Composable
public fun EngineSurface(
    engine: WebViewAiEngine,
    modifier: Modifier = Modifier,
    background: Color = Color.White,
    cover: @Composable BoxScope.() -> Unit,
) {
    EngineSurface(engine.webView, modifier, background, cover)
}

@Composable
internal fun EngineSurface(
    webView: StateFlow<WebView?>,
    modifier: Modifier = Modifier,
    background: Color = Color.White,
    cover: @Composable BoxScope.() -> Unit,
) {
    val view by webView.collectAsStateWithLifecycle()
    Box(modifier) {
        AndroidView(
            factory = ::PageHolder,
            modifier = Modifier.matchParentSize(),
            onRelease = { it.show(null) },
            update = { it.show(view) },
        )
        Box(Modifier.fillMaxSize().background(background.copy(alpha = 1f)), content = cover)
    }
}

private class PageHolder(context: Context) : FrameLayout(context) {
    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
    }

    fun show(view: WebView?) {
        if (view != null && view.parent === this) return
        removeAllViews()
        if (view != null) {
            (view.parent as? ViewGroup)?.removeView(view)
            addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(event: MotionEvent): Boolean = false
}
