package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import wasl.android.WalletApp
import wasl.android.WaslStrings

@Composable
internal fun ConnectCard(
    connection: Connection,
    hasWallet: Boolean,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val browser = LocalUriHandler.current
    val text = when {
        connection is Connection.On -> return
        !hasWallet -> stringResource(R.string.connect_no_wallet)
        connection is Connection.Failed -> stringResource(WaslStrings.failure(connection.code))
        connection is Connection.Connecting -> stringResource(R.string.connect_waiting)
        else -> stringResource(R.string.connect_text)
    }
    val action = when {
        !hasWallet -> R.string.connect_get
        connection is Connection.Connecting -> R.string.connect_open
        connection is Connection.Failed -> R.string.connect_again
        else -> R.string.connect
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                { if (hasWallet) onConnect() else browser.openUri(WalletApp.STORE_PAGE) },
                Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(action))
            }
        }
    }
}
