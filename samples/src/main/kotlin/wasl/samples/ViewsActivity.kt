package wasl.samples

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.ComposeView
import wasl.android.WaslChat
import wasl.android.rememberWasl

class ViewsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_help)
        showHelpChat(findViewById(R.id.chat))
    }
}

fun showHelpChat(view: ComposeView) {
    view.setContent {
        MaterialTheme {
            val wasl = rememberWasl { instructions = "You answer questions about this app." }
            WaslChat(wasl)
        }
    }
}
