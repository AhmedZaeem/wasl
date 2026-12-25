package wasl.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import wasl.core.Wasl
import wasl.core.WaslConnection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun WaslScreen(
    wasl: Wasl,
    title: String,
    modifier: Modifier = Modifier,
    greeting: String? = null,
    suggestions: List<String> = emptyList(),
    onBack: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit = { WaslChat(wasl, it, greeting, suggestions) },
) {
    val connection by wasl.connection.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onBack) {
                            Icon(painterResource(R.drawable.wasl_ic_back), stringResource(R.string.wasl_back))
                        }
                    }
                },
                actions = { Menu(wasl, connection) },
            )
        },
    ) { padding ->
        content(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding())
    }
}

@Composable
private fun Menu(wasl: Wasl, connection: WaslConnection) {
    val chat by wasl.chat.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    val canClear = chat.items.isNotEmpty()
    val canDisconnect = connection is WaslConnection.Connected && !wasl.link.isAlwaysOn
    if (!canClear && !canDisconnect) return
    Box {
        IconButton({ isOpen = true }) {
            Icon(painterResource(R.drawable.wasl_ic_more), stringResource(R.string.wasl_more))
        }
        DropdownMenu(isOpen, { isOpen = false }) {
            if (canDisconnect) {
                Text(
                    stringResource(R.string.wasl_connected, connection.provider),
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (canClear) {
                DropdownMenuItem(
                    { Text(stringResource(R.string.wasl_new_chat)) },
                    {
                        isOpen = false
                        wasl.clear()
                    },
                )
            }
            if (canDisconnect) {
                DropdownMenuItem(
                    { Text(stringResource(R.string.wasl_disconnect)) },
                    {
                        isOpen = false
                        wasl.disconnect()
                    },
                )
            }
        }
    }
}
