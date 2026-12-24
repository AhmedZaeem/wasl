package lgtm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lgtm.core.ChallengeKind
import lgtm.core.ReviewState
import wasl.android.ChatPane

private const val SHORTEST = 240

@Composable
internal fun TalkPane(
    review: Review,
    state: ReviewState,
    message: String,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val shortest = (SHORTEST * LocalDensity.current.fontScale).dp
        val talk = @Composable { size: Modifier -> Talk(review, state, message, onMessage, size) }
        if (maxHeight < shortest) {
            Box(Modifier.verticalScroll(rememberScrollState())) { talk(Modifier.height(shortest)) }
        } else {
            talk(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Talk(
    review: Review,
    state: ReviewState,
    message: String,
    onMessage: (String) -> Unit,
    modifier: Modifier,
) {
    val chat by review.session.chat.ui.collectAsStateWithLifecycle()
    val offers = remember(review, state, chat.isAnswering) { review.engine.offer() }
    Column(modifier) {
        Text(
            stringResource(R.string.demo_label),
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
        ChatPane(
            controller = review.session.chat,
            toolContent = { call, result -> ToolCard(call, result) },
            composer = {
                Offers(offers, isEnabled = !chat.isAnswering, onPick = review.session::send)
                val isDesign = review.challenge.kind == ChallengeKind.DESIGN && !state.isFinished
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        message,
                        onMessage,
                        Modifier.weight(1f),
                        placeholder = {
                            Text(stringResource(if (isDesign) R.string.design_message else R.string.message))
                        },
                        maxLines = 4,
                    )
                    Button(
                        {
                            review.session.send(message)
                            onMessage("")
                        },
                        Modifier.heightIn(min = 48.dp),
                        enabled = message.isNotBlank() && !chat.isAnswering,
                    ) {
                        Text(stringResource(R.string.send))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Offers(offers: List<String>, isEnabled: Boolean, onPick: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (offer in offers) {
            SuggestionChip(
                onClick = { onPick(offer) },
                label = { Text(offer, Modifier.padding(vertical = 8.dp)) },
                modifier = Modifier.widthIn(max = 280.dp),
                enabled = isEnabled,
            )
        }
    }
}
