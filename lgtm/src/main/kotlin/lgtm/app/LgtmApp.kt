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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lgtm.core.Progress
import wasl.android.ApprovalSheet

@Composable
internal fun LgtmApp(model: LgtmViewModel) {
    val progress by model.progress.collectAsStateWithLifecycle()
    LgtmTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                if (model.cannotSave) CannotSave()
                if (model.isReady) {
                    if (progress.isWelcomed) Screens(model, progress) else WelcomeScreen(model::welcome)
                }
            }
            model.talk?.let { talk ->
                val chat by talk.session.chat.ui.collectAsStateWithLifecycle()
                ApprovalSheet(chat.card, talk.session.chat::answerCard)
            }
        }
    }
}

@Composable
private fun Screens(model: LgtmViewModel, progress: Progress) {
    val home = rememberSaveableStateHolder()
    when (val place = model.place) {
        is Place.Task -> key(place.challenge.id) { ChallengeScreen(model, place, progress) }
        is Place.Code -> key(place.id) { SnippetScreen(model, place, progress) }
        null -> if (model.isAccountOpen) {
            SettingsScreen(model)
        } else {
            home.SaveableStateProvider("home") { HomeScreen(model, progress) }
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
