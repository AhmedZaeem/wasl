package lgtm.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lgtm.core.Progress

internal fun tabTag(tab: Tab): String = "tab_${tab.name}"

private val Tab.title: Int
    get() = when (this) {
        Tab.TODAY -> R.string.today
        Tab.CHALLENGES -> R.string.challenges
        Tab.CODE -> R.string.my_code
        Tab.COACH -> R.string.coach
    }

private val Tab.icon: Int
    get() = when (this) {
        Tab.TODAY -> R.drawable.ic_today
        Tab.CHALLENGES -> R.drawable.ic_challenges
        Tab.CODE -> R.drawable.ic_code
        Tab.COACH -> R.drawable.ic_coach
    }

@Composable
internal fun HomeScreen(model: LgtmViewModel, progress: Progress) {
    val connection by model.connection.collectAsStateWithLifecycle()
    val tabs = rememberSaveableStateHolder()
    var isClearing by rememberSaveable { mutableStateOf(false) }
    val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = model.tab != Tab.TODAY) { model.show(Tab.TODAY) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(if (model.tab == Tab.TODAY) R.string.app_name else model.tab.title),
                Modifier.weight(1f).semantics { heading() },
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall,
            )
            if (model.tab == Tab.COACH && progress.coach.isNotEmpty()) {
                IconButton({ isClearing = true }) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.clear_chat))
                }
            }
            IconButton({ model.showAccount(true) }) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            tabs.SaveableStateProvider(model.tab.name) {
                when (model.tab) {
                    Tab.TODAY -> TodayScreen(model, progress, connection)
                    Tab.CHALLENGES -> ChallengesScreen(model, progress)
                    Tab.CODE -> CodeScreen(model, progress)
                    Tab.COACH -> CoachScreen(model, progress, connection)
                }
            }
        }
        if (!isTyping) {
            NavigationBar(windowInsets = WindowInsets(0)) {
                for (tab in Tab.entries) {
                    NavigationBarItem(
                        selected = tab == model.tab,
                        onClick = { model.show(tab) },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.title), maxLines = 1) },
                        modifier = Modifier.testTag(tabTag(tab)),
                    )
                }
            }
        }
    }
    if (isClearing) {
        Confirm(
            title = stringResource(R.string.clear_chat_title),
            text = stringResource(R.string.clear_chat_text),
            yes = stringResource(R.string.delete),
            no = stringResource(R.string.keep),
            onYes = model::clearCoach,
            onClose = { isClearing = false },
        )
    }
}

@Composable
internal fun Page(tag: String, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(16.dp).testTag(tag),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            content = content,
        )
    }
}
