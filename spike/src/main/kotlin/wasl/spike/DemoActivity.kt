package wasl.spike

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import wasl.android.AccountScreen
import wasl.android.ApprovalSheet
import wasl.android.ChatPane
import wasl.core.ApprovalCard
import wasl.core.CardRow
import wasl.core.ChatController
import wasl.core.Effect
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ScriptStep
import wasl.core.ScriptedAiEngine
import wasl.core.ToolHost
import wasl.core.ToolResult
import wasl.core.ToolSpec
import wasl.core.TurnId
import wasl.core.TurnRequest

public class DemoActivity : ComponentActivity() {
    private var asked by mutableIntStateOf(0)
    private var showsAccount by mutableStateOf(false)
    private var account by mutableStateOf<EngineState>(ACCOUNTS.getValue("needs"))

    private inner class DemoTool(name: String, private val card: () -> ApprovalCard) : NativeTool {
        override val spec = ToolSpec(name, name, name, JsonObject(emptyMap()), Effect.WRITE)

        override suspend fun preview(args: JsonObject) = card()

        override suspend fun run(args: JsonObject): JsonElement = JsonPrimitive(getString(R.string.tool_done))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = demoChat()
        intent.getStringExtra("account")?.let {
            showsAccount = true
            account = ACCOUNTS.getValue(it)
        }
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding()) {
                        TextButton({ showsAccount = !showsAccount }) {
                            Text(stringResource(if (showsAccount) R.string.chat else R.string.account))
                        }
                        if (showsAccount) Account() else Chat(controller)
                    }
                }
            }
        }
        if (intent.getBooleanExtra("ask", false)) ask(controller)
    }

    @Composable
    private fun Account() {
        AccountScreen(
            state = account,
            onSignIn = { account = EngineState.SigningIn(it) },
            onCancel = { account = ACCOUNTS.getValue("needs") },
            onSignOut = { account = ACCOUNTS.getValue("needs") },
            onRetry = { account = EngineState.Loading },
            accounts = listOf("openrouter", "tensorpass"),
        )
    }

    @Composable
    private fun Chat(controller: ChatController) {
        val ui by controller.ui.collectAsState()
        ChatPane(
            controller = controller,
            toolContent = { call, result ->
                val status = when (result) {
                    null -> R.string.tool_running
                    is ToolResult.Ok -> R.string.tool_done
                    is ToolResult.Error -> R.string.tool_not_run
                }
                Text(
                    "${call.name}: " + stringResource(status),
                    style = MaterialTheme.typography.labelLarge,
                )
            },
            composer = {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Button({ ask(controller) }, Modifier.weight(1f), enabled = !ui.isAnswering) {
                        Text(stringResource(R.string.next))
                    }
                }
            },
        )
        ApprovalSheet(ui.card, controller::answerCard)
    }

    private fun demoChat(): ChatController {
        lateinit var controller: ChatController
        val host = ToolHost(
            listOf(DemoTool("edit_expense", ::editCard), DemoTool("delete_expense", ::deleteCard)),
            GrantStore(SystemClock::elapsedRealtime),
            MemoryReceiptStore(),
        ) { call, card -> controller.ask(call, card) }
        controller = ChatController(ScriptedAiEngine(host, script()), lifecycleScope)
        return controller
    }

    private fun script(): List<List<ScriptStep>> = listOf(
        listOf(ScriptStep.Say(getString(R.string.say_list))),
        change(R.string.say_edit, "edit_expense"),
        change(R.string.say_delete, "delete_expense"),
    )

    private fun change(say: Int, tool: String): List<ScriptStep> = listOf(
        ScriptStep.Say(getString(say)),
        ScriptStep.Call(tool, JsonObject(emptyMap()), listOf(ScriptStep.Say(getString(R.string.say_kept)))),
        ScriptStep.Say(getString(R.string.say_done)),
    )

    private fun editCard() = ApprovalCard(
        getString(R.string.card_edit),
        listOf(
            CardRow(getString(R.string.amount), "35", "45"),
            CardRow(getString(R.string.note), getString(R.string.note_before), getString(R.string.note_after)),
        ),
    )

    private fun deleteCard() = ApprovalCard(
        getString(R.string.card_delete),
        listOf(CardRow(getString(R.string.expense), null, getString(R.string.expense_value))),
        irreversible = true,
    )

    private fun ask(controller: ChatController) {
        val question = QUESTIONS.getOrNull(asked) ?: R.string.ask
        asked++
        controller.send(TurnRequest(TurnId("d$asked"), "", controller.ui.value.transcript, getString(question)))
    }

    private companion object {
        val QUESTIONS = listOf(R.string.ask, R.string.ask_edit, R.string.ask_delete)
        val ACCOUNTS = mapOf(
            "loading" to EngineState.Loading,
            "needs" to EngineState.NeedsAccount("sign_in_lost", "https://openrouter.ai/keys/demo"),
            "signing" to EngineState.SigningIn("openrouter"),
            "ready" to EngineState.Ready("OpenRouter", "openrouter/free"),
            "broken" to EngineState.Broken("engine_timeout"),
        )
    }
}
