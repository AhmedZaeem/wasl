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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import wasl.android.ApprovalSheet
import wasl.android.BrowserTabEngine
import wasl.android.ChatPane
import wasl.android.SheetConfig
import wasl.android.WaslStrings
import wasl.core.AiEngine
import wasl.core.ApprovalCard
import wasl.core.CardDesk
import wasl.core.CardRow
import wasl.core.ChatController
import wasl.core.Decoded
import wasl.core.Effect
import wasl.core.EngineConfig
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ToolHost
import wasl.core.ToolSpec
import wasl.core.TurnEvent
import wasl.core.TurnId
import wasl.core.TurnRequest

internal class TabChat : ViewModel() {
    val desk = CardDesk()
    var engine: BrowserTabEngine? = null
    var controller: ChatController? = null
    var asked = 0

    override fun onCleared() {
        engine?.close()
    }
}

public class TabActivity : ComponentActivity() {
    private val chat by viewModels<TabChat>()

    private inner class AmountTool : NativeTool {
        override val spec = ToolSpec(
            name = "set_amount",
            title = getString(R.string.card_edit),
            description = "Sets the amount of the sample expense from 35 to 45. Takes no arguments.",
            inputSchema = JsonObject(mapOf("type" to JsonPrimitive("object"))),
            effect = Effect.WRITE,
        )

        override suspend fun preview(args: JsonObject) =
            ApprovalCard(getString(R.string.card_edit), listOf(CardRow(getString(R.string.amount), "35", "45")))

        override suspend fun run(args: JsonObject): JsonElement = JsonPrimitive("The amount is now 45").also {
            log("tool ran")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val engine = chat.engine ?: newEngine().also { chat.engine = it }
        val controller = chat.controller
            ?: ChatController(Logged(engine), chat.viewModelScope, chat.desk).also { chat.controller = it }
        engine.attach(this)
        lifecycleScope.launch {
            var wasReady = engine.state.value is EngineState.Ready
            engine.state.collect { state ->
                log("state $state")
                val isReady = state is EngineState.Ready
                if (isReady && !wasReady) engine.showApp()
                wasReady = isReady
            }
        }
        lifecycleScope.launch { engine.isTabVisible.collect { log("tab visible $it") } }
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen(engine, controller) }
            }
        }
    }

    private inner class Logged(private val engine: AiEngine) : AiEngine by engine {
        override fun ask(request: TurnRequest): Flow<TurnEvent> {
            var pieces = 0
            return engine.ask(request)
                .onStart { log("asked") }
                .onEach { event ->
                    when (event) {
                        is TurnEvent.Text -> pieces++
                        is TurnEvent.ToolStarted -> log("tool ${event.call.name} started")
                        is TurnEvent.ToolFinished -> log("tool ${event.call.name} finished")
                        is TurnEvent.Failed -> log("failed ${event.code} after $pieces pieces")
                        is TurnEvent.Done -> log("done after $pieces pieces")
                    }
                }
        }
    }

    private fun newEngine(): BrowserTabEngine {
        val origin = intent.getStringExtra("origin")
        val browser = intent.getStringExtra("browser")
        val config = EngineConfig("openrouter/free")
        val tools = ToolHost(
            listOf(AmountTool()),
            GrantStore(SystemClock::elapsedRealtime),
            MemoryReceiptStore(),
            chat.desk,
        )
        val onRejected = { it: Decoded.Rejected -> log("rejected ${it.reason} ${it.type}") }
        if (origin == null) return BrowserTabEngine.local(this, config, tools, browser, onRejected)
        return BrowserTabEngine(this, SheetConfig(origin, "/bridge/index.html", browser), config, tools, onRejected)
    }

    @Composable
    private fun Screen(engine: BrowserTabEngine, controller: ChatController) {
        val state by engine.state.collectAsState()
        val ui by controller.ui.collectAsState()
        Column(Modifier.safeDrawingPadding()) {
            Text(lineOf(state), Modifier.padding(16.dp))
            Button(
                onClick = {
                    engine.open()
                    log("page ${engine.pageOrigin}")
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.connect))
            }
            ChatPane(
                controller = controller,
                modifier = Modifier.weight(1f),
                toolContent = { call, _ -> Text(call.name) },
                composer = {
                    Button(
                        onClick = { ask(controller) },
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        enabled = state is EngineState.Ready && !ui.isAnswering,
                    ) { Text(stringResource(R.string.ask_amount)) }
                },
            )
        }
        ApprovalSheet(ui.card, controller::answerCard)
    }

    @Composable
    private fun lineOf(state: EngineState): String = when (state) {
        is EngineState.Ready -> stringResource(R.string.connected_to, state.providerName)
        is EngineState.Broken -> stringResource(WaslStrings.failure(state.message))
        else -> stringResource(R.string.not_connected)
    }

    private fun ask(controller: ChatController) {
        val id = TurnId("tab${++chat.asked}")
        controller.send(TurnRequest(id, SYSTEM, controller.ui.value.transcript, getString(R.string.ask_amount)))
    }

    private fun log(text: String) {
        Log.i("wasl-tab", text)
    }

    private companion object {
        const val SYSTEM = "You help with one sample expense. To change its amount, call set_amount."
    }
}
