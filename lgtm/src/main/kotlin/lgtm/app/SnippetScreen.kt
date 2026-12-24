package lgtm.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lgtm.core.Note
import lgtm.core.Progress
import lgtm.core.Snippet
import lgtm.core.Verdict
import lgtm.core.Weight
import lgtm.core.snippet
import wasl.android.WaslStrings
import wasl.core.ChatUi

@Composable
internal fun SnippetScreen(model: LgtmViewModel, place: Place.Code, progress: Progress) {
    val snippet = progress.snippet(place.id) ?: return
    val connection by model.connection.collectAsStateWithLifecycle()
    val chat by place.talk.session.chat.ui.collectAsStateWithLifecycle()
    var message by rememberSaveable { mutableStateOf("") }
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = model::leave)

    TaskFrame(
        title = stringResource(R.string.my_code),
        first = R.string.tab_code,
        onBack = model::leave,
        onDelete = { isDeleting = true },
        talk = { modifier ->
            TalkPane(
                talk = place.talk,
                offers = place.talk.session.topic.offers(progress),
                message = message,
                onMessage = { message = it },
                connection = connection,
                hasWallet = model.hasWallet,
                onConnect = model::connect,
                onOpen = model::openChallenge,
                modifier = modifier,
            )
        },
    ) {
        ConnectCard(connection, model.hasWallet, model::connect)
        snippet.verdict?.let { VerdictPanel(it) }
        ReviewStep(snippet, chat, connection is Connection.On, model::reviewCode)
        NotedCode(snippet.lines, snippet.verdict?.notes.orEmpty())
    }
    if (isDeleting) {
        Confirm(
            title = stringResource(R.string.delete_code_title),
            text = stringResource(R.string.delete_code_text),
            yes = stringResource(R.string.delete),
            no = stringResource(R.string.keep),
            onYes = { model.removeSnippet(snippet.id) },
            onClose = { isDeleting = false },
        )
    }
}

@Composable
private fun ReviewStep(snippet: Snippet, chat: ChatUi, isOn: Boolean, onReview: () -> Unit) {
    val failure = chat.failure
    when {
        chat.isAnswering -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Quiet(
                stringResource(R.string.reviewing),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        failure != null -> Text(
            stringResource(WaslStrings.failure(failure.code)),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyLarge,
        )
        snippet.verdict == null && snippet.messages.isNotEmpty() -> Quiet(stringResource(R.string.no_notes))
    }
    if (!isOn || chat.isAnswering) return
    val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    if (snippet.verdict == null) {
        Button(onReview, size) { Text(stringResource(R.string.review_code)) }
    } else {
        OutlinedButton(onReview, size) { Text(stringResource(R.string.review_again)) }
    }
}

@Composable
private fun VerdictPanel(verdict: Verdict) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = if (verdict.isGood) colors.primaryContainer else colors.tertiaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (verdict.isGood) R.string.looks_good else R.string.needs_changes),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(verdict.summary, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.ai_review), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun NotedCode(lines: List<String>, notes: List<Note>) {
    val noted = notes.flatMap { it.lines }.toSet()
    val ends = (notes.map { it.last } + lines.size).distinct().sorted()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ends.forEachIndexed { index, end ->
            val before = ends.getOrElse(index - 1) { 0 }
            CodeView(
                lines = lines.subList(before, end),
                picked = null,
                answer = null,
                onTap = null,
                first = before + 1,
                noted = noted,
                lineHeight = 28.dp,
            )
            notes.filter { it.last == end }.forEach { NoteCard(it) }
        }
    }
}

@Composable
private fun NoteCard(note: Note) {
    val colors = MaterialTheme.colorScheme
    val (label, back, front) = when (note.weight) {
        Weight.MUST -> Triple(R.string.weight_must, colors.errorContainer, colors.onErrorContainer)
        Weight.SHOULD -> Triple(R.string.weight_should, colors.tertiaryContainer, colors.onTertiaryContainer)
        Weight.NIT -> Triple(R.string.weight_nit, colors.secondaryContainer, colors.onSecondaryContainer)
    }
    Surface(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(label),
                Modifier.clip(MaterialTheme.shapes.small).background(back).padding(horizontal = 8.dp, vertical = 2.dp),
                color = front,
                style = MaterialTheme.typography.labelLarge,
            )
            Quiet(linesText(note.lines))
            Text(note.title, style = MaterialTheme.typography.titleMedium)
            Text(note.why, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
