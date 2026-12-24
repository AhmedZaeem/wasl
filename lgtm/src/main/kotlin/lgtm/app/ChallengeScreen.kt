package lgtm.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lgtm.core.ChallengeKind
import lgtm.core.ReviewState

private val WIDE = 840.dp

private val RangeSaver = listSaver<IntRange?, Int>(
    save = { range -> range?.let { listOf(it.first, it.last) }.orEmpty() },
    restore = { ends -> if (ends.isEmpty()) null else ends[0]..ends[1] },
)

@Composable
internal fun ChallengeScreen(model: LgtmViewModel, review: Review, state: ReviewState) {
    val challenge = review.challenge
    var isTalking by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable(stateSaver = RangeSaver) { mutableStateOf(null) }
    var why by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = model::leave)

    val task = @Composable { modifier: Modifier, onTalk: (() -> Unit)? ->
        Column(
            modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Quiet(aboutText(challenge))
            if (challenge.kind == ChallengeKind.DESIGN) {
                DesignTask(challenge, state, model::finish, onTalk)
            } else {
                CodeTask(
                    challenge = challenge,
                    state = state,
                    picked = picked,
                    onTap = { picked = picked.tapped(it) },
                    why = why,
                    onWhy = { why = it },
                    onCheck = {
                        picked?.let { model.check(it, why) }
                        picked = null
                        why = ""
                    },
                    onOpenAnswer = model::openAnswer,
                    onTalk = onTalk,
                )
            }
        }
    }
    val talk = @Composable { modifier: Modifier ->
        TalkPane(review, state, message, { message = it }, modifier)
    }

    Column(Modifier.fillMaxSize()) {
        TitleBar(challenge.title, model::leave)
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= WIDE) {
                Row {
                    task(Modifier.weight(1.2f).fillMaxHeight(), null)
                    VerticalDivider()
                    talk(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column {
                    val first = if (challenge.kind == ChallengeKind.DESIGN) R.string.tab_brief else R.string.tab_code
                    PrimaryTabRow(if (isTalking) 1 else 0) {
                        TaskTab(!isTalking, first) { isTalking = false }
                        TaskTab(isTalking, R.string.tab_talk) { isTalking = true }
                    }
                    if (isTalking) talk(Modifier.weight(1f)) else task(Modifier.weight(1f)) { isTalking = true }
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
private fun TitleBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
        }
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
    }
}
