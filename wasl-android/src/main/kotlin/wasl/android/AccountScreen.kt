package wasl.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import wasl.core.EngineState

@Composable
public fun AccountScreen(
    state: EngineState,
    onSignIn: (String) -> Unit,
    onCancel: () -> Unit,
    onSignOut: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    accounts: List<String> = listOf("openrouter"),
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            is EngineState.Loading -> {
                CircularProgressIndicator()
                Line(stringResource(R.string.wasl_account_loading))
            }
            is EngineState.NeedsAccount -> {
                Line(stringResource(R.string.wasl_account_needed))
                state.failure?.let { Problem(it) }
                accounts.forEach { SignIn(it, onSignIn) }
                state.keyPage?.takeIf(::isKeyPage)?.let { KeyLeft(it) }
            }
            is EngineState.SigningIn -> {
                CircularProgressIndicator()
                Line(stringResource(R.string.wasl_signing_in))
                Secondary(stringResource(R.string.wasl_cancel), onCancel)
            }
            is EngineState.Ready -> {
                Line(stringResource(R.string.wasl_connected, state.providerName))
                state.model?.let { Line(stringResource(R.string.wasl_model, it)) }
                Secondary(stringResource(R.string.wasl_sign_out), onSignOut)
            }
            is EngineState.Broken -> {
                Problem(state.message)
                if (state.message != "webview_outdated") Secondary(stringResource(R.string.wasl_retry), onRetry)
            }
        }
    }
}

internal fun isKeyPage(address: String): Boolean = KEY_PAGE.matches(address)

private val KEY_PAGE = Regex("https://openrouter\\.ai/keys/[A-Za-z0-9_-]+")

@Composable
private fun SignIn(account: String, onSignIn: (String) -> Unit) {
    val label = when (account) {
        "openrouter" -> stringResource(R.string.wasl_sign_in_openrouter)
        "tensorpass" -> stringResource(R.string.wasl_sign_in_tensorpass)
        else -> account
    }
    Button({ onSignIn(account) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun KeyLeft(page: String) {
    val browser = LocalUriHandler.current
    Line(stringResource(R.string.wasl_key_left))
    TextButton({ browser.openUri(page) }, Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.wasl_delete_key))
    }
}

@Composable
private fun Secondary(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(text) }
}

@Composable
private fun Problem(code: String) {
    Text(
        stringResource(WaslStrings.failure(code)),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun Line(text: String) {
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
}
