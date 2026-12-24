package lgtm.app

import androidx.activity.ComponentActivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import wasl.core.AiEngine
import wasl.core.EngineState
import wasl.core.ScriptStep
import wasl.core.ScriptedAiEngine
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnRequest

internal fun say(text: String): ScriptStep = ScriptStep.Say(text)

internal fun use(tool: String, args: String = "{}", ifDeclined: List<ScriptStep> = emptyList()): ScriptStep =
    ScriptStep.Call(tool, Json.parseToJsonElement(args).jsonObject, ifDeclined)

internal class FakeLink(private val tools: ToolHost) : AiLink {
    private val turns = mutableListOf<List<ScriptStep>>()
    private val scripted = ScriptedAiEngine(tools, turns, wordDelayMs = 0)
    val state = MutableStateFlow<EngineState>(EngineState.Loading)
    val asked = mutableListOf<TurnRequest>()
    var offered = emptyList<String>()
    var hasWallet = true
    var opens = 0
    var appShown = 0
    var signOuts = 0
    var isClosed = false

    override val engine: AiEngine = object : AiEngine by scripted {
        override val state = this@FakeLink.state

        override fun ask(request: TurnRequest): Flow<TurnEvent> {
            asked += request
            offered = tools.specs().map { it.name }
            return scripted.ask(request)
        }

        override suspend fun signOut() {
            signOuts++
        }
    }

    fun answers(vararg steps: ScriptStep) {
        turns += steps.toList()
    }

    override fun isInstalled(): Boolean = hasWallet

    override fun attach(activity: ComponentActivity) = Unit

    override fun open() {
        opens++
    }

    override fun showApp() {
        appShown++
    }

    override fun close() {
        isClosed = true
    }
}
