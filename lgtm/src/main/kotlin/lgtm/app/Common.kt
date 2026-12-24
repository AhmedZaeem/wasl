package lgtm.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import lgtm.core.Challenge
import lgtm.core.ChallengeKind

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun skillText(skill: String, level: Int): String = stringResource(R.string.skill_level, skill, "$level")

@Composable
private fun kindText(kind: ChallengeKind): String = stringResource(
    when (kind) {
        ChallengeKind.REVIEW -> R.string.kind_review
        ChallengeKind.BUG -> R.string.kind_bug
        ChallengeKind.DESIGN -> R.string.kind_design
    },
)

@Composable
internal fun aboutText(challenge: Challenge): String = if (challenge.kind == ChallengeKind.DESIGN) {
    stringResource(R.string.skill_level, kindText(challenge.kind), "${challenge.level}")
} else {
    kindText(challenge.kind) + " · " + skillText(challenge.skill, challenge.level)
}

@Composable
internal fun linesText(lines: IntRange): String = if (lines.first == lines.last) {
    stringResource(R.string.one_line, "${lines.first}")
} else {
    stringResource(R.string.many_lines, "${lines.first}", "${lines.last}")
}

@Composable
internal fun weekday(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("EEEE", LocalConfiguration.current.locales[0]))

@Composable
internal fun shortDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("d MMMM", LocalConfiguration.current.locales[0]))
