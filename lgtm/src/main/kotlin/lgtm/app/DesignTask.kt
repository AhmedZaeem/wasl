package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lgtm.core.Challenge
import lgtm.core.Grader
import lgtm.core.ReviewState
import lgtm.core.RubricPoint

@Composable
internal fun DesignTask(challenge: Challenge, state: ReviewState, onFinish: () -> Unit, onTalk: (() -> Unit)?) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    val found = "${state.points.size}"
    val all = "${challenge.rubric.size}"
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Text(challenge.code, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
    }
    if (state.isFinished) {
        ResultPanel(
            stringResource(R.string.points_found, found, all),
            Grader.designScore(state.points.size, challenge.rubric.size),
        ) {
            Text(stringResource(R.string.ai_score), style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        Quiet(stringResource(R.string.design_how))
        Heading(stringResource(R.string.points_found, found, all))
        if (state.answer.isNotEmpty()) Written(state.answer)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        challenge.rubric
            .filter { state.isFinished || it.id in state.points }
            .forEach { Point(it, state.points[it.id]) }
    }
    if (onTalk != null && !state.isFinished) {
        Button(onTalk, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.design_message))
        }
    }
    if (!state.isFinished) {
        OutlinedButton({ isAsking = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.finish))
        }
    }
    if (isAsking) {
        Confirm(
            title = stringResource(R.string.finish_title, found, all),
            text = stringResource(R.string.finish_text),
            yes = stringResource(R.string.finish_now),
            no = stringResource(R.string.keep_going),
            onYes = onFinish,
            onClose = { isAsking = false },
        )
    }
}

@Composable
internal fun Written(answer: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.your_answer), style = MaterialTheme.typography.labelLarge)
        Quiet(answer)
    }
}

@Composable
private fun Point(point: RubricPoint, quote: String?) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (quote != null) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        } else {
            Spacer(Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(point.title, style = MaterialTheme.typography.bodyLarge)
            Quiet(quote ?: stringResource(R.string.point_missed))
        }
    }
}
