package lgtm.app

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import lgtm.core.Challenge
import lgtm.core.ChallengePack
import lgtm.core.ChallengeTopic
import lgtm.core.CoachTopic
import lgtm.core.Language
import lgtm.core.Progress
import lgtm.core.ProgressFile
import lgtm.core.ReviewDesk
import lgtm.core.Snippet
import lgtm.core.SnippetDesk
import lgtm.core.SnippetTopic
import lgtm.core.TalkSession
import lgtm.core.Topic
import lgtm.core.reviewRequest
import lgtm.core.snippet
import wasl.core.CardDesk
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.ToolHost

internal enum class Tab { TODAY, CHALLENGES, CODE, COACH }

internal class Talk(val session: TalkSession, private val scope: CoroutineScope) {
    fun close() {
        session.chat.stop()
        scope.cancel()
    }
}

internal sealed interface Place {
    val talk: Talk

    class Task(val challenge: Challenge, override val talk: Talk) : Place

    class Code(val id: String, override val talk: Talk) : Place
}

internal class LgtmViewModel(
    private val saved: SavedStateHandle,
    private val file: ProgressFile,
    private val today: () -> LocalDate = LocalDate::now,
    linkOf: (ToolHost) -> AiLink,
) : ViewModel() {
    private val scope = viewModelScope + CoroutineExceptionHandler { _, error ->
        if (error !is IOException) throw error
        cannotSave = true
        talk?.session?.chat?.stop()
    }
    private var language = Language.EN
    private var desk by mutableStateOf(deskIn(language))
    private val snippets = SnippetDesk(file, today)
    private val cards = CardDesk()
    private val link = linkOf(
        ToolHost(GrantStore(SystemClock::elapsedRealtime), file, cards) { talk?.session?.topic?.tools().orEmpty() },
    )
    private val isWanted = MutableStateFlow(false)
    private var loading: Job? = null

    val progress: StateFlow<Progress> = file.progress
    val connection: StateFlow<Connection> = combine(isWanted, link.engine.state, ::connectionOf)
        .stateIn(scope, SharingStarted.Eagerly, Connection.Off)

    var isReady by mutableStateOf(false)
        private set
    var day: LocalDate by mutableStateOf(today())
        private set
    var hasWallet by mutableStateOf(false)
        private set
    var tab by mutableStateOf(saved.get<String>(TAB)?.let(Tab::valueOf) ?: Tab.TODAY)
        private set
    var isAccountOpen by mutableStateOf(saved.get<Boolean>(ACCOUNT) ?: false)
        private set
    var place by mutableStateOf<Place?>(null)
        private set
    var coach by mutableStateOf<Talk?>(null)
        private set
    var codeDraft by mutableStateOf(saved.get<String>(CODE_DRAFT).orEmpty())
        private set
    var coachDraft by mutableStateOf(saved.get<String>(COACH_DRAFT).orEmpty())
        private set
    var cannotSave by mutableStateOf(false)
        private set

    val talk: Talk? get() = place?.talk ?: coach

    init {
        scope.launch {
            link.engine.state.collect { if (it is EngineState.Ready) link.showApp() }
        }
    }

    fun packOf(progress: Progress): ChallengePack = desk.packOf(progress)

    fun attach(activity: ComponentActivity): Unit = link.attach(activity)

    fun refresh(spoken: Language) {
        val isNew = spoken != language
        if (isNew) {
            language = spoken
            desk = deskIn(spoken)
        }
        day = today()
        hasWallet = link.isInstalled()
        scope.launch {
            desk.plan()
            isReady = true
            if (isNew || talk == null) load()
        }
    }

    fun welcome(): Unit = save { file.update { it.copy(isWelcomed = true) } }

    fun show(next: Tab) {
        if (next == tab) return
        saved[TAB] = next.name
        tab = next
        load()
    }

    fun showAccount(isOpen: Boolean) {
        saved[ACCOUNT] = isOpen
        isAccountOpen = isOpen
    }

    fun openChallenge(id: String) {
        saved[SNIPPET] = null
        saved[CHALLENGE] = id
        load()
    }

    fun openSnippet(id: String) {
        saved[CHALLENGE] = null
        saved[SNIPPET] = id
        load()
    }

    fun leave() {
        saved[CHALLENGE] = null
        saved[SNIPPET] = null
        load()
    }

    fun connect() {
        isWanted.value = true
        link.open()
    }

    fun disconnect() {
        talk?.session?.chat?.stop()
        isWanted.value = false
        scope.launch { link.engine.signOut() }
    }

    fun check(lines: IntRange, why: String): Unit = change { desk.pick(it, lines, why) }

    fun openHint(): Unit = change { desk.openHint(it) }

    fun openAnswer(): Unit = change { desk.openAnswer(it) }

    fun saveAnswer(text: String): Unit = change { desk.answer(it, text) }

    fun finish(): Unit = change { desk.finish(it) }

    fun removeChallenge(challenge: Challenge) {
        leave()
        save { desk.remove(challenge) }
    }

    fun writeCode(text: String) {
        codeDraft = text.take(Snippet.MAX_LENGTH + 1)
        saved[CODE_DRAFT] = codeDraft
    }

    fun addSnippet() {
        val code = codeDraft
        if (!Snippet.fits(code)) return
        save {
            val snippet = snippets.add(code)
            writeCode("")
            openSnippet(snippet.id)
            loading?.join()
            if (connection.value is Connection.On) reviewCode()
        }
    }

    fun reviewCode() {
        (place as? Place.Code)?.talk?.session?.send(reviewRequest(language))
    }

    fun removeSnippet(id: String) {
        leave()
        save { snippets.remove(id) }
    }

    fun writeToCoach(text: String) {
        coachDraft = text
        saved[COACH_DRAFT] = text
    }

    fun askCoach(text: String) {
        writeToCoach(text)
        show(Tab.COACH)
    }

    fun clearCoach() {
        coach?.close()
        coach = null
        save {
            file.update { it.copy(coach = emptyList()) }
            load()
        }
    }

    fun deleteEverything() {
        disconnect()
        writeCode("")
        writeToCoach("")
        showAccount(false)
        show(Tab.TODAY)
        leave()
        save {
            file.clear()
            desk.plan()
        }
    }

    override fun onCleared(): Unit = link.close()

    private fun change(action: suspend (Challenge) -> Unit) {
        val challenge = (place as? Place.Task)?.challenge ?: return
        save { action(challenge) }
    }

    private fun save(action: suspend () -> Unit) {
        scope.launch {
            action()
            cannotSave = false
        }
    }

    private fun load() {
        loading?.cancel()
        loading = scope.launch {
            val progress = file.read()
            val challenge = saved.get<String>(CHALLENGE)?.takeIf { it in desk.pack }?.let(desk.pack::find)
            val snippet = saved.get<String>(SNIPPET)?.let(progress::snippet)
            if (challenge != null) desk.open(challenge)
            talk?.close()
            place = when {
                challenge != null -> Place.Task(challenge, talkOn(ChallengeTopic(challenge, desk, file, language)))
                snippet != null ->
                    Place.Code(snippet.id, talkOn(SnippetTopic(snippet, snippets, desk, file, language)))
                else -> null
            }
            coach = if (place == null && tab == Tab.COACH) {
                talkOn(CoachTopic(desk, file, language, today))
            } else {
                null
            }
        }
    }

    private fun talkOn(topic: Topic): Talk {
        val own = scope + SupervisorJob(scope.coroutineContext.job)
        return Talk(TalkSession(topic, file, link.engine, cards, own), own)
    }

    private fun deskIn(language: Language) = ReviewDesk(ChallengePack.builtIn(language), file, today)

    private companion object {
        const val TAB = "tab"
        const val ACCOUNT = "account"
        const val CHALLENGE = "challenge"
        const val SNIPPET = "snippet"
        const val CODE_DRAFT = "code_draft"
        const val COACH_DRAFT = "coach_draft"
    }
}
