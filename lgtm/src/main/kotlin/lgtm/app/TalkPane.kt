package lgtm.app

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wasl.android.ChatPane

private const val SHORTEST = 240
private const val SHORTEST_WITH_CARD = 420

@Composable
internal fun TalkPane(
    talk: Talk,
    offers: List<String>,
    message: String,
    onMessage: (String) -> Unit,
    connection: Connection,
    hasWallet: Boolean,
    onConnect: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSaveAnswer: ((String) -> Unit)? = null,
) {
    val isOn = connection is Connection.On
    val content = @Composable { size: Modifier ->
        Column(size) {
            ConnectCard(connection, hasWallet, onConnect, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            Chat(talk, offers, message, onMessage, isOn, onOpen, onSaveAnswer, Modifier.weight(1f))
        }
    }
    BoxWithConstraints(modifier) {
        val shortest = ((if (isOn) SHORTEST else SHORTEST_WITH_CARD) * LocalDensity.current.fontScale).dp
        if (maxHeight < shortest) {
            Box(Modifier.verticalScroll(rememberScrollState())) { content(Modifier.height(shortest)) }
        } else {
            content(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Chat(
    talk: Talk,
    offers: List<String>,
    message: String,
    onMessage: (String) -> Unit,
    isOn: Boolean,
    onOpen: (String) -> Unit,
    onSaveAnswer: ((String) -> Unit)?,
    modifier: Modifier,
) {
    val chat by talk.session.chat.ui.collectAsStateWithLifecycle()
    val onSend = if (isOn) talk.session::send else onSaveAnswer
    ChatPane(
        controller = talk.session.chat,
        toolContent = { call, result -> ToolCard(call, result, onOpen) },
        composer = {
            Offers(offers, isEnabled = isOn && !chat.isAnswering, onPick = talk.session::send)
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
                        Text(stringResource(if (onSaveAnswer != null) R.string.design_message else R.string.message))
                    },
                    maxLines = 4,
                )
                Button(
                    {
                        onSend?.invoke(message)
                        onMessage("")
                    },
                    Modifier.heightIn(min = 48.dp),
                    enabled = onSend != null && message.isNotBlank() && !chat.isAnswering,
                ) {
                    Text(stringResource(if (isOn || onSaveAnswer == null) R.string.send else R.string.save_answer))
                }
            }
        },
        modifier = modifier,
        onRetry = if (isOn) talk.session::retry else null,
        assistantContent = { AnswerText(it) },
    )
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
