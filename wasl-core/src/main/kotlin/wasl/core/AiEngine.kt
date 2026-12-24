package wasl.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

public data class TurnRequest(
    val turnId: TurnId,
    val system: String,
    val history: List<ChatMessage>,
    val userText: String,
)

public interface AiEngine {
    public val state: StateFlow<EngineState>
    public fun ask(request: TurnRequest): Flow<TurnEvent>
    public suspend fun signIn(account: String)
    public suspend fun cancelSignIn()
    public suspend fun signOut()
}

public sealed interface EngineState {
    public data object Loading : EngineState
    public data class NeedsAccount(val failure: String? = null, val keyPage: String? = null) : EngineState
    public data class SigningIn(val account: String) : EngineState
    public data class Ready(val providerName: String, val model: String?) : EngineState
    public data class Broken(val message: String) : EngineState
}

public sealed interface TurnEvent {
    public data class Text(val delta: String) : TurnEvent
    public data class ToolStarted(val call: ToolCall) : TurnEvent
    public data class ToolFinished(val call: ToolCall, val result: ToolResult) : TurnEvent
    public data class Done(val added: List<ChatMessage>) : TurnEvent
    public data class Failed(val code: String, val message: String) : TurnEvent
}
