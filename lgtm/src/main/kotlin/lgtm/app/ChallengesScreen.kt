package lgtm.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import lgtm.core.Challenge
import lgtm.core.Progress

internal const val CHALLENGES_TAG = "challenges"

internal fun challengeTag(id: String): String = "challenge_$id"

@Composable
internal fun ChallengesScreen(model: LgtmViewModel, progress: Progress) {
    val (own, builtIn) = model.packOf(progress).challenges.partition { it.isOwn }
    val request = stringResource(R.string.ask_for_challenge)
    Page(CHALLENGES_TAG) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(stringResource(R.string.written_for_you))
            if (own.isEmpty()) {
                Quiet(stringResource(R.string.written_empty))
            } else {
                Challenges(own.asReversed(), progress, model::openChallenge)
            }
            OutlinedButton({ model.askCoach(request) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.new_challenge))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(stringResource(R.string.built_in))
            Challenges(builtIn, progress, model::openChallenge)
        }
    }
}

@Composable
private fun Challenges(challenges: List<Challenge>, progress: Progress, onOpen: (String) -> Unit) {
    Column {
        challenges.forEachIndexed { index, challenge ->
            if (index > 0) HorizontalDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag(challengeTag(challenge.id))
                    .clickable(role = Role.Button) { onOpen(challenge.id) }
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(challenge.title, style = MaterialTheme.typography.bodyLarge)
                    Quiet(aboutText(challenge))
                }
                progress.results.lastOrNull { it.challengeId == challenge.id }?.let {
                    Text(stringResource(R.string.score, "${it.score}"), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
