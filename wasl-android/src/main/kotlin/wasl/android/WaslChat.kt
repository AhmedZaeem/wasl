package wasl.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wasl.core.ToolCall
import wasl.core.ToolResult
import wasl.core.Wasl
import wasl.core.WaslConnection

private const val SHORTEST = 130

@Composable
public fun WaslChat(
    wasl: Wasl,
    modifier: Modifier = Modifier,
    greeting: String? = null,
    suggestions: List<String> = emptyList(),
    assistantContent: @Composable (String) -> Unit = { MarkdownText(it) },
    toolContent: @Composable (ToolCall, ToolResult?) -> Unit = { call, result ->
        WaslToolLine(wasl.titleOf(call), result)
    },
    connectContent: @Composable (WaslConnection) -> Unit = { WaslConnectCard(it, wasl::connect) },
    composer: @Composable () -> Unit = { WaslMessageField(wasl) },
) {
    WaslAttachment(wasl)
    val chat by wasl.chat.collectAsStateWithLifecycle()
    val connection by wasl.connection.collectAsStateWithLifecycle()
    val isConnected = connection is WaslConnection.Connected
    BoxWithConstraints(modifier) {
        val shortest = (SHORTEST * LocalDensity.current.fontScale).dp
        val height = max(maxHeight, shortest)
        Box(Modifier.verticalScroll(rememberScrollState())) {
            ChatPane(
                controller = wasl.controller,
                toolContent = toolContent,
                composer = composer,
                modifier = Modifier.height(height),
                onRetry = if (isConnected) wasl::retry else null,
                assistantContent = assistantContent,
                footer = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (chat.items.isEmpty() && greeting != null) {
                            Text(greeting, style = MaterialTheme.typography.bodyLarge.byContent())
                        }
                        if (!isConnected) connectContent(connection)
                        if (chat.items.isEmpty() && isConnected) Suggestions(suggestions, wasl::send)
                    }
                },
            )
        }
    }
    ApprovalSheet(chat.card, wasl::answerCard)
}

@Composable
private fun Suggestions(suggestions: List<String>, onPick: (String) -> Unit) {
    Column {
        for (suggestion in suggestions) {
            SuggestionChip({ onPick(suggestion) }, {
                Text(
                    suggestion,
                    Modifier.padding(vertical = 8.dp),
                    style = LocalTextStyle.current.byContent(),
                )
            })
        }
    }
}

@Composable
public fun WaslMessageField(
    wasl: Wasl,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.wasl_message),
) {
    val chat by wasl.chat.collectAsStateWithLifecycle()
    val connection by wasl.connection.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            text,
            { text = it },
            Modifier.weight(1f),
            placeholder = { Text(placeholder) },
            maxLines = 4,
        )
        Button(
            {
                wasl.send(text)
                text = ""
            },
            Modifier.heightIn(min = 48.dp),
            enabled = connection is WaslConnection.Connected && text.isNotBlank() && !chat.isAnswering,
        ) {
            Text(stringResource(R.string.wasl_send))
        }
    }
}

@Composable
public fun WaslConnectCard(
    connection: WaslConnection,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val browser = LocalUriHandler.current
    val (text, action) = when (connection) {
        is WaslConnection.Connected -> return
        WaslConnection.Off -> stringResource(R.string.wasl_connect_text) to R.string.wasl_connect
        WaslConnection.Unavailable -> stringResource(R.string.wasl_connect_missing) to R.string.wasl_connect_get
        WaslConnection.Connecting -> stringResource(R.string.wasl_connect_waiting) to R.string.wasl_connect_open
        is WaslConnection.Failed -> stringResource(WaslStrings.failure(connection.code)) to R.string.wasl_connect_again
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                {
                    if (connection == WaslConnection.Unavailable) browser.openUri(WalletApp.STORE_PAGE) else onConnect()
                },
                Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(action))
            }
        }
    }
}

@Composable
public fun WaslToolLine(title: String, result: ToolResult?, modifier: Modifier = Modifier) {
    val text = when (result) {
        null -> R.string.wasl_tool_running
        is ToolResult.Ok -> R.string.wasl_tool_done
        is ToolResult.Error -> if (result.code == "declined") R.string.wasl_tool_declined else R.string.wasl_tool_failed
    }
    Text(
        stringResource(text, title),
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}
