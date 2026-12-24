package lgtm.core

import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import wasl.core.AiEngine
import wasl.core.CardDesk
import wasl.core.ChatController
import wasl.core.ChatMessage
import wasl.core.TurnEvent
import wasl.core.TurnId
import wasl.core.TurnRequest

public class TalkSession(
    public val topic: Topic,
    private val store: ProgressStore,
    engine: AiEngine,
    cards: CardDesk,
    private val scope: CoroutineScope,
) {
    private var starting: Job? = null
    private var lastText: String? = null

    public val chat: ChatController = ChatController(
        engine = Remembering(engine),
        scope = scope,
        desk = cards,
        history = topic.messages(store.progress.value),
    )

    public fun send(text: String) {
        if (text.isBlank()) return
        start {
            lastText = text.trim()
            topic.heard(text)
            chat.send(requestOf(text.trim()))
        }
    }

    public fun retry() {
        val text = lastText ?: return
        start { chat.retry(requestOf(text)) }
    }

    private fun start(action: suspend () -> Unit) {
        if (starting?.isActive == true || chat.ui.value.isAnswering) return
        starting = scope.launch { action() }
    }

    private suspend fun requestOf(text: String): TurnRequest {
        val progress = store.read()
        return TurnRequest(
            turnId = TurnId(UUID.randomUUID().toString()),
            system = topic.instructions(progress),
            history = lastQuestions(topic.messages(progress), SENT_QUESTIONS),
            userText = text,
        )
    }

    private inner class Remembering(private val engine: AiEngine) : AiEngine by engine {
        override fun ask(request: TurnRequest): Flow<TurnEvent> = engine.ask(request).onEach { event ->
            if (event is TurnEvent.Done) {
                store.update { progress ->
                    val messages = topic.messages(progress) + ChatMessage.User(request.userText) + event.added
                    topic.remember(progress, lastQuestions(messages, KEPT_QUESTIONS))
                }
            }
        }
    }

    private companion object {
        const val SENT_QUESTIONS = 6
        const val KEPT_QUESTIONS = 20
    }
}

internal fun lastQuestions(messages: List<ChatMessage>, count: Int): List<ChatMessage> {
    val questions = messages.indices.filter { messages[it] is ChatMessage.User }
    return messages.drop(questions.takeLast(count).firstOrNull() ?: 0)
}
