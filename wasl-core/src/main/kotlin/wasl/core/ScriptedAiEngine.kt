package wasl.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject

public sealed interface ScriptStep {
    public data class Say(val text: String) : ScriptStep
    public data class Wait(val ms: Long) : ScriptStep
    public data class Call(
        val name: String,
        val args: JsonObject,
        val ifDeclined: List<ScriptStep> = emptyList(),
    ) : ScriptStep
}

public class ScriptedAiEngine(
    private val tools: ToolHost,
    private val turns: List<List<ScriptStep>>,
    private val wordDelayMs: Long = 40,
) : AiEngine {
    private var nextTurn = 0

    override val state: StateFlow<EngineState> =
        MutableStateFlow<EngineState>(EngineState.Ready("Demo", null)).asStateFlow()

    override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
        val steps = turns.getOrNull(nextTurn++)
        if (steps == null) {
            emit(TurnEvent.Failed("script_ended", "The demo has no more turns"))
        } else {
            val playing = Playing(request.turnId, this)
            playing.play(steps)
            emit(TurnEvent.Done(playing.added))
        }
    }

    override suspend fun signIn(account: String): Unit = Unit
    override suspend fun cancelSignIn(): Unit = Unit
    override suspend fun signOut(): Unit = Unit

    private inner class Playing(
        private val turnId: TurnId,
        private val events: FlowCollector<TurnEvent>,
    ) {
        val added = mutableListOf<ChatMessage>()
        private var calls = 0

        suspend fun play(steps: List<ScriptStep>) {
            for (step in steps) {
                when (step) {
                    is ScriptStep.Say -> say(step.text)
                    is ScriptStep.Wait -> delay(step.ms)
                    is ScriptStep.Call -> if (!call(step)) return play(step.ifDeclined)
                }
            }
        }

        private suspend fun say(text: String) {
            for (word in text.split(WORD_START)) {
                delay(wordDelayMs)
                events.emit(TurnEvent.Text(word))
            }
            added += ChatMessage.Assistant(text)
        }

        private suspend fun call(step: ScriptStep.Call): Boolean {
            val call = ToolCall(turnId, "script_${++calls}", step.name, step.args)
            if (tools.needsAuthorization(call) && !tools.authorize(call)) {
                events.emit(TurnEvent.ToolFinished(call, ToolErrors.declined))
                record(call, ToolErrors.declined)
                return false
            }
            events.emit(TurnEvent.ToolStarted(call))
            val result = tools.call(call)
            events.emit(TurnEvent.ToolFinished(call, result))
            record(call, result)
            return true
        }

        private fun record(call: ToolCall, result: ToolResult) {
            val asked = ModelToolCall(call.callId, call.name, call.args)
            val last = added.lastOrNull()
            if (last is ChatMessage.Assistant) {
                added[added.lastIndex] = last.copy(toolCalls = last.toolCalls + asked)
            } else {
                added += ChatMessage.Assistant("", listOf(asked))
            }
            added += ChatMessage.Tool(call.callId, call.name, result.asText())
        }
    }

    private companion object {
        val WORD_START = Regex("(?<= )(?=[^ ])")
    }
}

internal fun ToolResult.asText(): String = when (this) {
    is ToolResult.Ok -> json
    is ToolResult.Error -> "Tool error: $code: $message"
}
