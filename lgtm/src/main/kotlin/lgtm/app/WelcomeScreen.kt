package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal const val WELCOME_TAG = "welcome"

@Composable
internal fun WelcomeScreen(onStart: () -> Unit) {
    Page(WELCOME_TAG) {
        Text(
            stringResource(R.string.app_name),
            Modifier.semantics { heading() },
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.displaySmall,
        )
        Text(stringResource(R.string.welcome_text), style = MaterialTheme.typography.titleLarge)
        Part(R.drawable.ic_today, R.string.welcome_today, R.string.welcome_today_text)
        Part(R.drawable.ic_coach, R.string.welcome_talk, R.string.welcome_talk_text)
        Part(R.drawable.ic_code, R.string.welcome_code, R.string.welcome_code_text)
        Quiet(stringResource(R.string.privacy))
        Quiet(stringResource(R.string.unofficial))
        Button(onStart, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.welcome_start))
        }
    }
}

@Composable
private fun Part(icon: Int, title: Int, text: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Heading(stringResource(title))
            Quiet(stringResource(text))
        }
    }
}
