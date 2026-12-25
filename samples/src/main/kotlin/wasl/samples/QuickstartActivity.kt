package wasl.samples

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import wasl.android.WaslScreen
import wasl.android.rememberWasl

class QuickstartActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                val wasl = rememberWasl {
                    instructions = "You help people plan trips. Keep answers short."
                }
                WaslScreen(wasl, title = "Trip helper")
            }
        }
    }
}
