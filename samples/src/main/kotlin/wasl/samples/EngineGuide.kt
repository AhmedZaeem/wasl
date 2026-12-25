package wasl.samples

import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import wasl.android.AccountScreen
import wasl.android.ApprovalSheet
import wasl.android.ChatPane
import wasl.android.EngineSurface
import wasl.android.SignInFlow
import wasl.android.WaslConfig
import wasl.android.WaslToolLine
import wasl.android.WebViewAiEngine
import wasl.core.AiEngine
import wasl.core.CardDesk
import wasl.core.ChatController
import wasl.core.ChatMessage
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnId
import wasl.core.TurnRequest
import wasl.core.Wasl
import wasl.core.WaslBuilder
import wasl.core.WaslLink

class ServerEngine(private val answer: suspend (String) -> String) : AiEngine {
    override val state = MutableStateFlow<EngineState>(EngineState.Ready("My server", null))

    override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
        val text = answer(request.userText)
        emit(TurnEvent.Text(text))
        emit(TurnEvent.Done(listOf(ChatMessage.Assistant(text))))
    }

    override suspend fun signIn(account: String) = Unit
    override suspend fun cancelSignIn() = Unit
    override suspend fun signOut() = Unit
}

class ServerLink(override val engine: AiEngine) : WaslLink {
    override val isAlwaysOn get() = true

    override fun open() = Unit
    override fun showApp() = Unit
    override fun close() = Unit
}

fun serverWasl(
    scope: CoroutineScope,
    answer: suspend (String) -> String,
    configure: WaslBuilder.() -> Unit,
): Wasl = Wasl(scope, configure) { ServerLink(ServerEngine(answer)) }

class AccountViewModel(app: Application) : AndroidViewModel(app) {
    private val desk = CardDesk()
    private val tools =
        ToolHost(emptyList(), GrantStore(SystemClock::elapsedRealtime), MemoryReceiptStore(), desk)
    val engine = WebViewAiEngine(
        app,
        WaslConfig(origin = "https://chat.example.com", model = "openrouter/free"),
        tools,
        viewModelScope,
    )
    val chat = ChatController(engine, viewModelScope, desk)

    init {
        engine.start()
    }

    fun ask(text: String) {
        chat.send(
            TurnRequest(
                turnId = TurnId(UUID.randomUUID().toString()),
                system = "You help people plan trips.",
                history = chat.ui.value.transcript,
                userText = text,
            ),
        )
    }

    override fun onCleared() = engine.close()
}

class AccountActivity : ComponentActivity() {
    private val model by viewModels<AccountViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SignInFlow(this, model.engine)
        setContent {
            MaterialTheme {
                val state by model.engine.state.collectAsStateWithLifecycle()
                val chat by model.chat.ui.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                EngineSurface(model.engine) {
                    if (state is EngineState.Ready) {
                        ChatPane(
                            controller = model.chat,
                            toolContent = { call, result -> WaslToolLine(call.name, result) },
                            composer = { AskField(model::ask) },
                        )
                    } else {
                        AccountScreen(
                            state = state,
                            onSignIn = { scope.launch { model.engine.signIn(it) } },
                            onCancel = { scope.launch { model.engine.cancelSignIn() } },
                            onSignOut = { scope.launch { model.engine.signOut() } },
                            onRetry = model.engine::start,
                        )
                    }
                }
                ApprovalSheet(chat.card, model.chat::answerCard)
            }
        }
    }
}
