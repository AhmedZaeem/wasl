package lgtm.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lgtm.core.ChallengeKind
import lgtm.core.Progress
import lgtm.core.ReviewState

private val RangeSaver = listSaver<IntRange?, Int>(
    save = { range -> range?.let { listOf(it.first, it.last) }.orEmpty() },
    restore = { ends -> if (ends.isEmpty()) null else ends[0]..ends[1] },
)

@Composable
internal fun ChallengeScreen(model: LgtmViewModel, place: Place.Task, progress: Progress) {
    val challenge = place.challenge
    val state: ReviewState = progress.stateOf(challenge.id)
    val isDesign = challenge.kind == ChallengeKind.DESIGN
    val connection by model.connection.collectAsStateWithLifecycle()
    var picked by rememberSaveable(stateSaver = RangeSaver) { mutableStateOf(null) }
    var why by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = model::leave)

    TaskFrame(
        title = challenge.title,
        first = if (isDesign) R.string.tab_brief else R.string.tab_code,
        onBack = model::leave,
        onDelete = if (challenge.isOwn) ({ isDeleting = true }) else null,
        talk = { modifier ->
            TalkPane(
                talk = place.talk,
                offers = place.talk.session.topic.offers(progress),
                message = message,
                onMessage = { message = it },
                connection = connection,
                hasWallet = model.hasWallet,
                onConnect = model::connect,
                onOpen = model::openChallenge,
                modifier = modifier,
                onSaveAnswer = if (isDesign && !state.isFinished) model::saveAnswer else null,
                note = if (isDesign && connection !is Connection.On && state.answer.isNotEmpty()) {
                    { Written(state.answer) }
                } else {
                    null
                },
            )
        },
    ) { onTalk ->
        Quiet(aboutText(challenge))
        if (challenge.isOwn) Quiet(stringResource(R.string.written_by_ai))
        if (isDesign) {
            DesignTask(challenge, state, model::finish, onTalk)
        } else {
            CodeTask(
                challenge = challenge,
                state = state,
                picked = picked,
                onTap = { picked = picked.tapped(it) },
                why = why,
                onWhy = { why = it },
                onCheck = {
                    picked?.let { model.check(it, why) }
                    picked = null
                    why = ""
                },
                onHint = model::openHint,
                onOpenAnswer = model::openAnswer,
                onTalk = onTalk,
            )
        }
    }
    if (isDeleting) {
        Confirm(
            title = stringResource(R.string.delete_challenge_title),
            text = stringResource(R.string.delete_challenge_text),
            yes = stringResource(R.string.delete),
            no = stringResource(R.string.keep),
            onYes = { model.removeChallenge(challenge) },
            onClose = { isDeleting = false },
        )
    }
}
