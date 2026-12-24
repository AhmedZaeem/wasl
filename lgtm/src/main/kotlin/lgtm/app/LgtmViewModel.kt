package lgtm.app

import android.os.SystemClock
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import lgtm.core.Challenge
import lgtm.core.ChallengePack
import lgtm.core.DemoEngine
import lgtm.core.Language
import lgtm.core.Progress
import lgtm.core.ProgressFile
import lgtm.core.ReviewDesk
import lgtm.core.ReviewSession
import lgtm.core.WeekPlan
import lgtm.core.demoTurns
import lgtm.core.reviewTools
import wasl.core.CardDesk
import wasl.core.GrantStore
import wasl.core.ToolHost

internal class Review(
    val challenge: Challenge,
    val engine: DemoEngine,
    val session: ReviewSession,
    private val scope: CoroutineScope,
) {
    fun close(): Unit = scope.cancel()
}

internal class LgtmViewModel(
    private val saved: SavedStateHandle,
    private val file: ProgressFile,
    private val today: () -> LocalDate = LocalDate::now,
    private val wordDelayMs: Long = 40,
) : ViewModel() {
    private val scope = viewModelScope + CoroutineExceptionHandler { _, error ->
        if (error is IOException) cannotSave = true else throw error
    }
    private var language = Language.EN
    private var desk = deskIn(language)
    private var isReady by mutableStateOf(false)

    val progress: StateFlow<Progress> = file.progress
    val week: WeekPlan? get() = if (isReady) progress.value.plan else null

    var pack by mutableStateOf(desk.pack)
        private set
    var day: LocalDate by mutableStateOf(today())
        private set
    var review by mutableStateOf<Review?>(null)
        private set
    var cannotSave by mutableStateOf(false)
        private set

    fun refresh(spoken: Language) {
        val isNew = spoken != language
        if (isNew) {
            language = spoken
            desk = deskIn(spoken)
            pack = desk.pack
        }
        day = today()
        scope.launch {
            desk.plan()
            if (isNew || review == null) load()
            isReady = true
        }
    }

    fun open(id: String) {
        saved[OPEN] = id
        scope.launch { load() }
    }

    fun leave() {
        saved[OPEN] = null
        review?.close()
        review = null
    }

    fun check(lines: IntRange, why: String): Unit = change { desk.pick(it, lines, why) }

    fun openAnswer(): Unit = change { desk.openAnswer(it) }

    fun finish(): Unit = change { desk.finish(it) }

    private fun change(action: suspend (Challenge) -> Unit) {
        val challenge = review?.challenge ?: return
        scope.launch {
            action(challenge)
            cannotSave = false
        }
    }

    private suspend fun load() {
        val id = saved.get<String>(OPEN)?.takeIf { it in pack } ?: return
        val challenge = pack.find(id)
        desk.open(challenge)
        if (saved.get<String>(OPEN) != id) return
        review?.close()
        review = reviewOf(challenge)
    }

    private fun reviewOf(challenge: Challenge): Review {
        val own = scope + SupervisorJob(scope.coroutineContext.job)
        val cards = CardDesk()
        val language = language
        val tools = ToolHost(
            reviewTools(challenge, desk, language),
            GrantStore(SystemClock::elapsedRealtime),
            file,
            cards,
        )
        val engine = DemoEngine(tools, language, wordDelayMs) {
            demoTurns(challenge, progress.value, pack, language, today())
        }
        return Review(challenge, engine, ReviewSession(challenge, language, desk, file, engine, cards, own), own)
    }

    private fun deskIn(language: Language) = ReviewDesk(ChallengePack.builtIn(language), file, today)

    private companion object {
        const val OPEN = "open"
    }
}
