package lgtm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import lgtm.core.Challenge
import lgtm.core.ChallengePack
import lgtm.core.PlanDay
import lgtm.core.Progress
import lgtm.core.ReviewState
import lgtm.core.WeekPlan
import lgtm.core.skillLevels

internal const val TODAY_TAG = "today"

internal fun challengeTag(id: String): String = "challenge_$id"

@Composable
internal fun TodayScreen(
    pack: ChallengePack,
    progress: Progress,
    week: WeekPlan,
    today: LocalDate,
    onOpen: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).padding(16.dp).testTag(TODAY_TAG),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                Modifier.semantics { heading() },
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineMedium,
            )
            week.days.find { it.date == today }?.let { day ->
                val challenge = pack.find(day.challengeId)
                TodayChallenge(challenge, progress.stateOf(challenge.id), today) { onOpen(challenge.id) }
            }
            Week(week, progress, today)
            Levels(pack.skills, skillLevels(progress.results))
            AllChallenges(pack.challenges, progress, onOpen)
        }
    }
}

@Composable
private fun TodayChallenge(challenge: Challenge, state: ReviewState, today: LocalDate, onOpen: () -> Unit) {
    val action = when {
        state.finishedOn == today -> R.string.see_result
        state.isFinished || state == ReviewState() -> R.string.start
        else -> R.string.resume
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.today_challenge), style = MaterialTheme.typography.labelLarge)
            Text(challenge.title, style = MaterialTheme.typography.headlineSmall)
            Text(
                aboutText(challenge),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onOpen, Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) { Text(stringResource(action)) }
        }
    }
}

@Composable
private fun Week(week: WeekPlan, progress: Progress, today: LocalDate) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(stringResource(R.string.week))
        Column {
            for (day in week.days) {
                val isDone = progress.results.any { it.challengeId == day.challengeId && it.day == day.date }
                WeekDay(day, isDone, isToday = day.date == today)
            }
        }
    }
}

@Composable
private fun WeekDay(day: PlanDay, isDone: Boolean, isToday: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(if (isToday) colors.secondaryContainer else Color.Transparent)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                weekday(day.date),
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.bodyLarge,
            )
            Quiet(skillText(day.skill, day.level))
        }
        if (isDone) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.primary)
            Text(stringResource(R.string.done), color = colors.primary, style = MaterialTheme.typography.labelLarge)
        } else if (isToday) {
            Text(stringResource(R.string.today), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Levels(skills: List<String>, levels: Map<String, Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(stringResource(R.string.levels))
        for (skill in skills) {
            val level = levels[skill]
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(skill, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Quiet(level?.toString() ?: stringResource(R.string.not_tried))
                }
                LinearProgressIndicator(
                    progress = { (level ?: 0) / 100f },
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    drawStopIndicator = {},
                )
            }
        }
    }
}

@Composable
private fun AllChallenges(challenges: List<Challenge>, progress: Progress, onOpen: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(stringResource(R.string.all_challenges))
        Column {
            challenges.forEachIndexed { index, challenge ->
                if (index > 0) HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .testTag(challengeTag(challenge.id))
                        .clickable(role = Role.Button) { onOpen(challenge.id) }
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(challenge.title, style = MaterialTheme.typography.bodyLarge)
                        Quiet(aboutText(challenge))
                    }
                    progress.results.lastOrNull { it.challengeId == challenge.id }?.let {
                        Text(stringResource(R.string.score, "${it.score}"), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
