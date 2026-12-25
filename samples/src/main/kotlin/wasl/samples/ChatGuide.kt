package wasl.samples

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.launch
import wasl.android.ApprovalSheet
import wasl.android.WaslChat
import wasl.android.WaslMessageField
import wasl.android.WaslScreen
import wasl.android.WaslStrings
import wasl.android.WaslToolLine
import wasl.android.rememberWasl
import wasl.android.wallet
import wasl.core.ChatItem
import wasl.core.ToolResult
import wasl.core.Wasl
import wasl.core.WaslConnection
import wasl.core.WaslException

@Composable
fun FullScreenChat(onBack: () -> Unit) {
    val wasl = rememberWasl { instructions = "You help people plan trips." }
    WaslScreen(
        wasl,
        title = "Trip helper",
        greeting = "Where would you like to go?",
        suggestions = listOf("Three days in Amman", "A weekend by the sea"),
        onBack = onBack,
    )
}

@Composable
fun ChatInsideAScreen() {
    val wasl = rememberWasl { instructions = "You help people plan trips." }
    Column(Modifier.safeDrawingPadding().imePadding()) {
        Text("My trip", style = MaterialTheme.typography.headlineSmall)
        WaslChat(wasl, Modifier.weight(1f))
    }
}

@Composable
fun TwoChats() {
    val trips = rememberWasl(key = "trips") { instructions = "You plan trips." }
    val recipes = rememberWasl(key = "recipes") { instructions = "You suggest recipes." }
    var showsTrips by remember { mutableStateOf(true) }
    Column {
        Button({ showsTrips = !showsTrips }) { Text(if (showsTrips) "Recipes" else "Trips") }
        WaslChat(if (showsTrips) trips else recipes, Modifier.weight(1f))
    }
}

class TripViewModel(app: Application) : AndroidViewModel(app) {
    val wasl = Wasl.wallet(app) {
        instructions = "You help people plan trips."
    }

    init {
        addCloseable(wasl)
    }
}

@Composable
fun DatedChat() {
    val wasl = rememberWasl {
        instructions { "You help people plan trips. Today is ${LocalDate.now()}." }
    }
    WaslScreen(wasl, title = "Trip helper")
}

@Composable
fun SavedChat() {
    val wasl = rememberWasl(saveAs = "trips") {
        instructions = "You help people plan trips."
        keptQuestions = 100
        sentQuestions = 20
    }
    WaslScreen(wasl, title = "Trip helper")
}

@Composable
fun BrandedChat(wasl: Wasl) {
    MaterialTheme(lightColorScheme(primary = Color(0xFF006A60), secondaryContainer = Color(0xFFCCE8E3))) {
        WaslChat(wasl)
    }
}

@Composable
fun ChatWithOwnParts(wasl: Wasl) {
    WaslChat(
        wasl,
        toolContent = { call, result ->
            if (call.name == "find_hotels" && result is ToolResult.Ok) {
                Card { Text(result.json) }
            } else {
                WaslToolLine(wasl.titleOf(call), result)
            }
        },
        composer = { WaslMessageField(wasl, placeholder = "Where to?") },
    )
}

@Composable
fun ConnectButton(wasl: Wasl) {
    val connection by wasl.connection.collectAsStateWithLifecycle()
    when (val now = connection) {
        WaslConnection.Off -> Button(wasl::connect) { Text("Connect") }
        WaslConnection.Unavailable -> Text("Install TensorPass first")
        WaslConnection.Connecting -> TextButton(wasl::connect) { Text("Open TensorPass") }
        is WaslConnection.Connected -> TextButton(wasl::disconnect) { Text("Disconnect ${now.provider}") }
        is WaslConnection.Failed -> Column {
            Text(stringResource(WaslStrings.failure(now.code)))
            Button(wasl::connect) { Text("Connect again") }
        }
    }
}

@Composable
fun SummaryButton(wasl: Wasl, note: String) {
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf("") }
    Column {
        Button({
            scope.launch {
                summary = try {
                    wasl.ask("Summarize this note in one line:\n$note")
                } catch (error: WaslException) {
                    "No summary: ${error.code}"
                }
            }
        }) { Text("Summarize") }
        Text(summary)
    }
}

@Composable
fun OwnChat(wasl: Wasl) {
    val chat by wasl.chat.collectAsStateWithLifecycle()
    Column {
        LazyColumn(Modifier.weight(1f)) {
            items(chat.items) { item ->
                when (item) {
                    is ChatItem.User -> Text("You: ${item.text}")
                    is ChatItem.Assistant -> Text(item.text)
                    is ChatItem.Tool -> Text(wasl.titleOf(item.call))
                }
            }
        }
        chat.failure?.let { Text(stringResource(WaslStrings.failure(it.code))) }
        ConnectButton(wasl)
        WaslMessageField(wasl)
    }
    ApprovalSheet(chat.card, wasl::answerCard)
}

@Preview
@Composable
fun FullScreenChatPreview() {
    MaterialTheme {
        FullScreenChat(onBack = {})
    }
}

@Composable
fun ShortChat(wasl: Wasl) {
    WaslChat(wasl, Modifier.height(320.dp))
}

@Composable
fun AskField(onAsk: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column {
        TextField(text, { text = it })
        Button({ onAsk(text) }) { Text("Ask") }
    }
}
