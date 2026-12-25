package wasl.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

public sealed interface ChatItem {
    public data class User(val text: String) : ChatItem
    public data class Assistant(val text: String) : ChatItem
    public data class Tool(val call: ToolCall, val result: ToolResult?) : ChatItem
}

public data class ChatFailure(val code: String, val message: String)

public data class ChatUi(
    val items: List<ChatItem> = emptyList(),
    val transcript: List<ChatMessage> = emptyList(),
    val isAnswering: Boolean = false,
    val card: OpenCard? = null,
    val failure: ChatFailure? = null,
)

public class ChatController(
    private val engine: AiEngine,
    private val scope: CoroutineScope,
    private val desk: CardDesk = CardDesk(),
    history: List<ChatMessage> = emptyList(),
) : Approver by desk {
    private val state = MutableStateFlow(ChatUi(items = history.flatMap(::itemsOf), transcript = history))
    private var turn: Job? = null

    public val ui: StateFlow<ChatUi> = state.asStateFlow()

    init {
        scope.launch {
            desk.open.collect { card -> state.update { it.copy(card = card) } }
        }
    }

    public fun send(request: TurnRequest): Unit = start(request) { it + ChatItem.User(request.userText) }

    public fun retry(request: TurnRequest): Unit = start(request) { items ->
        items.take(items.indexOfLast { it is ChatItem.User }.coerceAtLeast(0)) + ChatItem.User(request.userText)
    }

    private fun start(request: TurnRequest, shown: (List<ChatItem>) -> List<ChatItem>) {
        if (state.value.isAnswering) return
        state.update { it.copy(items = shown(it.items), isAnswering = true, failure = null) }
        turn = scope.launch {
            var ended = false
            engine.ask(request).collect { event ->
                ended = ended || event is TurnEvent.Done || event is TurnEvent.Failed
                state.update { it.after(event, request) }
            }
            if (!ended) {
                state.update { it.failed("answer_interrupted", "The answer was interrupted") }
            }
        }
    }

    public fun stop() {
        turn?.cancel()
        turn = null
        desk.dismiss()
        state.update { it.copy(isAnswering = false) }
    }

    public fun replace(history: List<ChatMessage>) {
        stop()
        state.update { it.copy(items = history.flatMap(::itemsOf), transcript = history, failure = null) }
    }

    public fun answerCard(card: OpenCard, approved: Boolean) {
        desk.answer(card, approved)
    }

    private fun ChatUi.after(event: TurnEvent, request: TurnRequest): ChatUi = when (event) {
        is TurnEvent.Text -> copy(items = items.withText(event.delta))
        is TurnEvent.ToolStarted -> copy(items = items + ChatItem.Tool(event.call, null))
        is TurnEvent.ToolFinished -> copy(items = items.withResult(event))
        is TurnEvent.Done -> copy(
            isAnswering = false,
            transcript = transcript + ChatMessage.User(request.userText) + event.added,
        )
        is TurnEvent.Failed -> failed(event.code, event.message)
    }

    private fun ChatUi.failed(code: String, message: String): ChatUi =
        copy(isAnswering = false, failure = ChatFailure(code, message))

    private fun List<ChatItem>.withText(delta: String): List<ChatItem> {
        val last = lastOrNull()
        return if (last is ChatItem.Assistant) {
            dropLast(1) + ChatItem.Assistant(last.text + delta)
        } else {
            this + ChatItem.Assistant(delta)
        }
    }

    private fun List<ChatItem>.withResult(event: TurnEvent.ToolFinished): List<ChatItem> {
        val index = indexOfLast { it is ChatItem.Tool && it.call == event.call }
        val finished = ChatItem.Tool(event.call, event.result)
        return if (index < 0) this + finished else toMutableList().also { it[index] = finished }
    }
}

private fun itemsOf(message: ChatMessage): List<ChatItem> = when (message) {
    is ChatMessage.User -> listOf(ChatItem.User(message.content))
    is ChatMessage.Assistant -> if (message.content.isEmpty()) emptyList() else listOf(ChatItem.Assistant(message.content))
    is ChatMessage.Tool -> emptyList()
}
