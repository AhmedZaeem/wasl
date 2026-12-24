package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val WIDE = 840.dp

@Composable
internal fun TaskFrame(
    title: String,
    first: Int,
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
    talk: @Composable (Modifier) -> Unit,
    task: @Composable ColumnScope.(onTalk: (() -> Unit)?) -> Unit,
) {
    var isTalking by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val page = @Composable { modifier: Modifier, onTalk: (() -> Unit)? ->
        Column(
            modifier.verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            task(onTalk)
        }
    }
    Column(Modifier.fillMaxSize()) {
        TitleBar(title, onBack, onDelete)
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= WIDE) {
                Row {
                    page(Modifier.weight(1.2f).fillMaxHeight(), null)
                    VerticalDivider()
                    talk(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column {
                    PrimaryTabRow(if (isTalking) 1 else 0) {
                        TaskTab(!isTalking, first) { isTalking = false }
                        TaskTab(isTalking, R.string.tab_talk) { isTalking = true }
                    }
                    if (isTalking) talk(Modifier.weight(1f)) else page(Modifier.weight(1f)) { isTalking = true }
                }
            }
        }
    }
}

@Composable
private fun TaskTab(isOpen: Boolean, title: Int, onOpen: () -> Unit) {
    Tab(
        isOpen,
        onOpen,
        text = { Text(stringResource(title)) },
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun TitleBar(title: String, onBack: () -> Unit, onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
        }
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge,
        )
        if (onDelete != null) {
            IconButton(onDelete) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.delete))
            }
        }
    }
}
