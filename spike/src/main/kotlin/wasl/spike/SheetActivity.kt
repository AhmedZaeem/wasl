package wasl.spike

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import wasl.android.ApprovalSheet
import wasl.android.BrowserSheet
import wasl.android.SheetConfig
import wasl.android.WaslStrings
import wasl.core.ApprovalCard
import wasl.core.CardDesk
import wasl.core.CardRow
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.SheetState
import wasl.core.ToolCall
import wasl.core.ToolHost
import wasl.core.TurnId

internal class Retained : ViewModel() {
    val desk = CardDesk()
    var sheet: BrowserSheet? = null

    override fun onCleared() {
        sheet?.close()
    }
}

public class SheetActivity : ComponentActivity() {
    private val retained by viewModels<Retained>()
    private val desk get() = retained.desk
    private var taps by mutableIntStateOf(0)
    private var answer by mutableIntStateOf(0)
    private lateinit var sheet: BrowserSheet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sheet = retained.sheet ?: BrowserSheet(
            context = this,
            config = SheetConfig(
                origin = intent.getStringExtra("origin") ?: "https://example.com",
                path = intent.getStringExtra("path") ?: "/index.html",
                browser = intent.getStringExtra("browser"),
            ),
            system = "",
            tools = ToolHost(emptyList(), GrantStore(SystemClock::elapsedRealtime), MemoryReceiptStore(), desk),
            desk = desk,
        )
        retained.sheet = sheet
        sheet.attach(this)
        lifecycleScope.launch { sheet.state.collect { log("state $it") } }
        lifecycleScope.launch { sheet.coveredHeight.collect { log("covered $it") } }
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    @Composable
    private fun Screen() {
        val state by sheet.state.collectAsState()
        val covered by sheet.coveredHeight.collectAsState()
        val card by desk.open.collectAsState()
        Column(Modifier.safeDrawingPadding()) {
            Text("state: $state")
            (state as? SheetState.Lost)?.let { Text(getString(WaslStrings.failure(it.code))) }
            Text("taps: $taps, approved: $answer")
            Button(sheet::open) { Text("Open sheet") }
            Button({ taps++ }) { Text("Tap") }
            Button(::showCard) { Text("Show card") }
        }
        ApprovalSheet(card, desk::answer, with(LocalDensity.current) { covered.toDp() })
    }

    private fun showCard() {
        lifecycleScope.launch {
            val call = ToolCall(TurnId("t"), "c", "edit_expense", JsonObject(emptyMap()))
            val rows = listOf(CardRow(getString(R.string.amount), "35", "45"))
            val approved = desk.ask(call, ApprovalCard(getString(R.string.card_edit), rows))
            log("card approved=$approved")
            if (approved) answer++
        }
    }

    private fun log(text: String) {
        Log.i("wasl-sheet", text)
    }
}
