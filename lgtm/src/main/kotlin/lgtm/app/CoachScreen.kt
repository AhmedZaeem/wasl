package lgtm.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import lgtm.core.Progress

@Composable
internal fun CoachScreen(model: LgtmViewModel, progress: Progress, connection: Connection) {
    val talk = model.coach ?: return
    TalkPane(
        talk = talk,
        offers = talk.session.topic.offers(progress),
        message = model.coachDraft,
        onMessage = model::writeToCoach,
        connection = connection,
        hasWallet = model.hasWallet,
        onConnect = model::connect,
        onOpen = model::openChallenge,
        note = if (progress.coach.isEmpty()) ({ Quiet(stringResource(R.string.coach_text)) }) else null,
    )
}
