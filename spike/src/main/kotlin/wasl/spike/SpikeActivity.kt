package wasl.spike

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import wasl.android.EngineSurface
import wasl.android.SignInFlow
import wasl.android.WaslConfig
import wasl.android.WebViewAiEngine
import wasl.core.ApprovalCard
import wasl.core.ChatController
import wasl.core.Effect
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ToolHost
import wasl.core.ToolSpec
import wasl.core.TurnId
import wasl.core.TurnRequest

public class SpikeActivity : ComponentActivity() {
    private var writes = 0
    private var turns = 0

    private val note = object : NativeTool {
        override val spec = ToolSpec("write_note", "Write a note", "Writes a note", JsonObject(emptyMap()), Effect.WRITE)

        override suspend fun preview(args: JsonObject) = ApprovalCard("Write a note", emptyList())

        override suspend fun run(args: JsonObject): JsonElement {
            writes++
            report("write ran, writes=$writes")
            return JsonPrimitive(writes)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = SystemClock.elapsedRealtime()
        var controller: ChatController? = null
        val tools = ToolHost(listOf(note), GrantStore(SystemClock::elapsedRealtime), MemoryReceiptStore()) { call, card ->
            controller?.ask(call, card) ?: false
        }
        val engine = WebViewAiEngine(
            context = this,
            config = WaslConfig(origin = "https://wasl.example", model = "openrouter/free"),
            tools = tools,
            scope = lifecycleScope,
            onRejected = { report("rejected $it") },
        )
        val chat = ChatController(engine, lifecycleScope).also { controller = it }
        SignInFlow(this, engine)
        engine.start()
        lifecycleScope.launch {
            engine.state.collect { report("state $it at ${SystemClock.elapsedRealtime() - started} ms") }
        }
        lifecycleScope.launch {
            chat.ui.collect { report("chat answering=${it.isAnswering} failure=${it.failure?.code} items=${it.items}") }
        }
        setContent {
            val state by engine.state.collectAsState()
            val ui by chat.ui.collectAsState()
            EngineSurface(engine, Modifier.safeDrawingPadding()) {
                Column {
                    BasicText("state: $state")
                    BasicText("failure: ${ui.failure?.message}")
                    BasicText("items: ${ui.items}")
                    BasicText("writes: $writes")
                }
            }
        }
        window.decorView.postDelayed({ reportSettings(window.decorView) }, SETTINGS_DELAY_MS)
        askWhenTold(chat)
    }

    private fun askWhenTold(chat: ChatController) {
        addOnNewIntentListener { intent ->
            val question = intent.getStringExtra("ask") ?: return@addOnNewIntentListener
            chat.send(TurnRequest(TurnId("t${++turns}"), "", chat.ui.value.transcript, question))
        }
    }

    private fun reportSettings(view: View) {
        when (view) {
            is WebView -> with(view.settings) {
                report(
                    "settings safeBrowsing=$safeBrowsingEnabled file=$allowFileAccess content=$allowContentAccess " +
                        "windows=${supportMultipleWindows()} mixed=$mixedContentMode size=${view.width}x${view.height}",
                )
            }
            is ViewGroup -> repeat(view.childCount) { reportSettings(view.getChildAt(it)) }
        }
    }

    private fun report(text: String) {
        Log.i("WaslSpike", text)
    }

    private companion object {
        const val SETTINGS_DELAY_MS = 3_000L
    }
}
