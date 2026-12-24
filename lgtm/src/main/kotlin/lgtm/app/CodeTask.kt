package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lgtm.core.Challenge
import lgtm.core.Grader
import lgtm.core.Hints
import lgtm.core.ReviewState

@Composable
internal fun CodeTask(
    challenge: Challenge,
    state: ReviewState,
    picked: IntRange?,
    onTap: (Int) -> Unit,
    why: String,
    onWhy: (String) -> Unit,
    onCheck: () -> Unit,
    onHint: () -> Unit,
    onOpenAnswer: () -> Unit,
    onTalk: (() -> Unit)?,
) {
    val isFinished = state.isFinished
    CodeView(
        lines = challenge.lines,
        picked = picked.takeIf { !isFinished },
        answer = challenge.issue?.lines?.takeIf { isFinished },
        onTap = onTap.takeIf { !isFinished },
    )
    challenge.issue?.hints?.take(state.hints)?.forEach { HintCard(it) }
    if (isFinished) {
        Result(challenge, state, onOpenAnswer, onTalk)
    } else {
        Search(state, picked, why, onWhy, onCheck, onHint, onOpenAnswer)
    }
}

@Composable
private fun Search(
    state: ReviewState,
    picked: IntRange?,
    why: String,
    onWhy: (String) -> Unit,
    onCheck: () -> Unit,
    onHint: () -> Unit,
    onOpenAnswer: () -> Unit,
) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    if (state.wrong > 0 && picked == null) {
        Text(
            stringResource(
                R.string.wrong_try,
                "${state.wrong}",
                "${Grader.score(state.wrong, state.hints, revealed = false)}",
            ),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    Text(
        if (picked == null) {
            stringResource(R.string.find_lines, "${Grader.MAX_PICKED}")
        } else {
            stringResource(R.string.picked, linesText(picked))
        },
        style = MaterialTheme.typography.bodyLarge,
    )
    OutlinedTextField(why, onWhy, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.why)) })
    Button(onCheck, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = picked != null) {
        Text(stringResource(R.string.check))
    }
    if (state.hints < Hints.MAX) {
        OutlinedButton(onHint, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.take_hint, "$HINT_COST"))
        }
    }
    TextButton({ isAsking = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.give_up))
    }
    if (isAsking) {
        Confirm(
            title = stringResource(R.string.give_up_title),
            text = stringResource(R.string.give_up_text),
            yes = stringResource(R.string.open_answer),
            no = stringResource(R.string.keep_trying),
            onYes = onOpenAnswer,
            onClose = { isAsking = false },
        )
    }
}

@Composable
private fun Result(challenge: Challenge, state: ReviewState, onOpenAnswer: () -> Unit, onTalk: (() -> Unit)?) {
    val issue = challenge.issue ?: return
    val score = Grader.score(state.wrong, state.hints, revealed = !state.isSolved)
    ResultPanel(
        stringResource(if (state.isSolved) R.string.solved else R.string.answer_opened),
        score,
    ) {
        Text(linesText(issue.lines), style = MaterialTheme.typography.labelLarge)
        Text(issue.title, style = MaterialTheme.typography.titleMedium)
        if (state.isRevealed) Text(issue.why, style = MaterialTheme.typography.bodyLarge)
    }
    if (!state.isRevealed) {
        OutlinedButton(onOpenAnswer, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.show_why))
        }
    }
    if (onTalk != null) {
        OutlinedButton(onTalk, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.talk_about_it))
        }
    }
}

@Composable
internal fun ResultPanel(title: String, score: Int, content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.score, "$score"), style = MaterialTheme.typography.headlineMedium)
            content()
        }
    }
}

@Composable
internal fun Confirm(
    title: String,
    text: String,
    yes: String,
    no: String,
    onYes: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({
                onClose()
                onYes()
            }) { Text(yes) }
        },
        dismissButton = { TextButton(onClose) { Text(no) } },
        title = { Text(title) },
        text = { Text(text) },
    )
}
