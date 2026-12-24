package lgtm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wasl.android.ApprovalSheet

@Composable
internal fun LgtmApp(model: LgtmViewModel) {
    val progress by model.progress.collectAsStateWithLifecycle()
    val review = model.review
    val week = model.week
    LgtmTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                if (model.cannotSave) CannotSave()
                if (review != null) {
                    key(review.challenge.id) { ChallengeScreen(model, review, progress.stateOf(review.challenge.id)) }
                } else if (week != null) {
                    TodayScreen(model.pack, progress, week, model.day, model::open)
                }
            }
            if (review != null) {
                val chat by review.session.chat.ui.collectAsStateWithLifecycle()
                ApprovalSheet(chat.card, review.session.chat::answerCard)
            }
        }
    }
}

@Composable
private fun CannotSave() {
    Text(
        stringResource(R.string.cannot_save),
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodyMedium,
    )
}
