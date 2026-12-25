package wasl.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import wasl.core.Wasl
import wasl.core.WaslBuilder
import wasl.core.demoScript

@Composable
public fun rememberWasl(
    key: String = "main",
    saveAs: String? = null,
    configure: WaslBuilder.() -> Unit,
): Wasl {
    if (LocalInspectionMode.current) {
        val scope = rememberCoroutineScope()
        return remember(key) { Wasl.demo(scope, demoScript {}, configure) }
    }
    val activity = currentActivity()
    val wasl = remember(activity, key) {
        val factory = viewModelFactory { initializer { WaslHolder(Wasl.wallet(activity, saveAs, configure)) } }
        ViewModelProvider(activity, factory)["wasl.$key", WaslHolder::class.java].wasl
    }
    WaslAttachment(wasl)
    return wasl
}

@Composable
internal fun WaslAttachment(wasl: Wasl) {
    if (LocalInspectionMode.current) return
    val activity = currentActivity()
    DisposableEffect(wasl, activity) {
        wasl.attach(activity)
        onDispose { }
    }
    LifecycleResumeEffect(wasl) {
        wasl.refresh()
        onPauseOrDispose { }
    }
}

@Composable
private fun currentActivity(): ComponentActivity =
    checkNotNull(LocalActivity.current as? ComponentActivity) { "Wasl needs a ComponentActivity around it" }

internal class WaslHolder(val wasl: Wasl) : ViewModel() {
    override fun onCleared(): Unit = wasl.close()
}
