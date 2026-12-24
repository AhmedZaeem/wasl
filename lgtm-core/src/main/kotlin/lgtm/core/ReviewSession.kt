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

public class ReviewSession(
    private val challenge: Challenge,
    private val language: Language,
    private val desk: ReviewDesk,
    private val store: ProgressStore,
    engine: AiEngine,
    cards: CardDesk,
    private val scope: CoroutineScope,
) {
    private var starting: Job? = null

    public val chat: ChatController = ChatController(
        engine = Remembering(engine),
        scope = scope,
        desk = cards,
        history = store.progress.value.stateOf(challenge.id).messages,
    )

    public fun send(text: String) {
        if (text.isBlank() || starting?.isActive == true || chat.ui.value.isAnswering) return
        starting = scope.launch {
            if (challenge.kind == ChallengeKind.DESIGN && !store.read().stateOf(challenge.id).isFinished) {
                desk.answer(challenge, text)
            }
            val state = store.read().stateOf(challenge.id)
            chat.send(
                TurnRequest(
                    turnId = TurnId(UUID.randomUUID().toString()),
                    system = instructions(challenge, state, language),
                    history = lastQuestions(state.messages, SENT_QUESTIONS),
                    userText = text.trim(),
                ),
            )
        }
    }

    private inner class Remembering(private val engine: AiEngine) : AiEngine by engine {
        override fun ask(request: TurnRequest): Flow<TurnEvent> = engine.ask(request).onEach { event ->
            if (event is TurnEvent.Done) {
                store.update { progress ->
                    val state = progress.stateOf(challenge.id)
                    val messages = state.messages + ChatMessage.User(request.userText) + event.added
                    progress.with(challenge.id, state.copy(messages = lastQuestions(messages, KEPT_QUESTIONS)))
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
