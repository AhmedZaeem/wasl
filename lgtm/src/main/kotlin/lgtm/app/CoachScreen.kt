package lgtm.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import lgtm.core.Progress

@Composable
internal fun CoachScreen(model: LgtmViewModel, progress: Progress, connection: Connection) {
    val talk = model.coach ?: return
    var isAsking by rememberSaveable { mutableStateOf(false) }
    Column {
        if (progress.coach.isEmpty()) {
            Quiet(stringResource(R.string.coach_text), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        } else {
            TextButton({ isAsking = true }, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.clear_chat))
            }
        }
        TalkPane(
            talk = talk,
            offers = talk.session.topic.offers(progress),
            message = model.coachDraft,
            onMessage = model::writeToCoach,
            connection = connection,
            hasWallet = model.hasWallet,
            onConnect = model::connect,
            onOpen = model::openChallenge,
            modifier = Modifier.weight(1f),
        )
    }
    if (isAsking) {
        Confirm(
            title = stringResource(R.string.clear_chat_title),
            text = stringResource(R.string.clear_chat_text),
            yes = stringResource(R.string.delete),
            no = stringResource(R.string.keep),
            onYes = model::clearCoach,
            onClose = { isAsking = false },
        )
    }
}
