package wasl.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wasl.core.ChatController
import wasl.core.ChatItem
import wasl.core.ToolCall
import wasl.core.ToolResult

internal const val CHAT_TAG = "wasl_chat"

@Composable
public fun ChatPane(
    controller: ChatController,
    toolContent: @Composable (ToolCall, ToolResult?) -> Unit,
    composer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    assistantContent: @Composable (String) -> Unit = { AssistantText(it) },
    footer: (@Composable () -> Unit)? = null,
) {
    val ui by controller.ui.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    FollowEnd(list, ui)
    Column(modifier) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag(CHAT_TAG),
            state = list,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(ui.items, key = { index, _ -> index }) { _, item ->
                when (item) {
                    is ChatItem.User -> UserText(item.text)
                    is ChatItem.Assistant -> assistantContent(item.text)
                    is ChatItem.Tool -> toolContent(item.call, item.result)
                }
            }
            ui.failure?.let { failure ->
                item(key = "failure") { Failure(failure.code, onRetry) }
            }
            footer?.let { item(key = "footer") { it() } }
            item(key = "end") { Spacer(Modifier.height(1.dp)) }
        }
        if (ui.isAnswering) Answering(controller::stop)
        composer()
    }
}

@Composable
private fun FollowEnd(list: LazyListState, content: Any) {
    var isFollowing by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        var last = 0 to 0
        snapshotFlow {
            Triple(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, list.canScrollForward)
        }.collect { (index, offset, canScrollForward) ->
            val isBack = index < last.first || index == last.first && offset < last.second
            if (!canScrollForward) isFollowing = true else if (isBack) isFollowing = false
            last = index to offset
        }
    }
    LaunchedEffect(content) {
        snapshotFlow { list.layoutInfo.viewportSize }.collect {
            if (isFollowing) list.scrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
        }
    }
}

@Composable
private fun UserText(text: String) {
    val label = stringResource(R.string.wasl_you_said, text)
    Box(Modifier.fillMaxWidth().padding(start = 32.dp), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            Modifier
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics { contentDescription = label },
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.bodyLarge.byContent(),
        )
    }
}

@Composable
private fun AssistantText(text: String) {
    val label = stringResource(R.string.wasl_ai_said, text)
    Text(
        text,
        Modifier.widthIn(max = 640.dp).semantics { contentDescription = label },
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyLarge.byContent(),
    )
}

@Composable
private fun Failure(code: String, onRetry: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(WaslStrings.failure(code)),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (onRetry != null) {
            TextButton(onRetry, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.wasl_retry)) }
        }
    }
}

@Composable
private fun Answering(onStop: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.wasl_answering),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onStop, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.wasl_stop)) }
    }
}
