package lgtm.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal const val SETTINGS_TAG = "settings"

@Composable
internal fun SettingsScreen(model: LgtmViewModel) {
    val connection by model.connection.collectAsStateWithLifecycle()
    var isAsking by rememberSaveable { mutableStateOf(false) }
    BackHandler { model.showAccount(false) }
    Column(Modifier.fillMaxSize()) {
        TitleBar(stringResource(R.string.settings), { model.showAccount(false) })
        Page(SETTINGS_TAG) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading(stringResource(R.string.ai_account))
                ConnectCard(connection, model.hasWallet, model::connect)
                (connection as? Connection.On)?.let { Connected(it, model::disconnect) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading(stringResource(R.string.your_data))
                Quiet(stringResource(R.string.privacy))
                OutlinedButton(
                    { isAsking = true },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.delete_all))
                }
            }
            Quiet(stringResource(R.string.unofficial))
        }
    }
    if (isAsking) {
        Confirm(
            title = stringResource(R.string.delete_all_title),
            text = stringResource(R.string.delete_all_text),
            yes = stringResource(R.string.delete),
            no = stringResource(R.string.keep),
            onYes = model::deleteEverything,
            onClose = { isAsking = false },
        )
    }
}

@Composable
private fun Connected(connection: Connection.On, onDisconnect: () -> Unit) {
    Text(stringResource(R.string.connected, connection.provider), style = MaterialTheme.typography.bodyLarge)
    connection.model?.let { Quiet(stringResource(R.string.model, it)) }
    OutlinedButton(onDisconnect, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.disconnect))
    }
}
