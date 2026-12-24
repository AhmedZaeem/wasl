package wasl.android

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import wasl.core.EngineState

@RunWith(AndroidJUnit4::class)
class AccountScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun show(state: EngineState, accounts: List<String> = listOf("openrouter")) = rule.setContent {
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                events += "open $uri"
            }
        }
        CompositionLocalProvider(LocalUriHandler provides browser) {
            MaterialTheme {
                AccountScreen(
                    state = state,
                    onSignIn = { events += "in $it" },
                    onCancel = { events += "cancel" },
                    onSignOut = { events += "out" },
                    onRetry = { events += "retry" },
                    accounts = accounts,
                )
            }
        }
    }

    private fun press(text: String) = rule.onNodeWithText(text).assertHeightIsAtLeast(48.dp).performClick()

    @Test
    fun `loading says so`() {
        show(EngineState.Loading)

        rule.onNodeWithText("Starting…").assertIsDisplayed()
    }

    @Test
    fun `each account has a button`() {
        show(EngineState.NeedsAccount(), listOf("openrouter", "tensorpass"))
        press("Sign in with OpenRouter")
        press("Sign in with TensorPass")

        assertEquals(listOf("in openrouter", "in tensorpass"), events)
    }

    @Test
    fun `a failed sign in is explained in our words`() {
        show(EngineState.NeedsAccount(failure = "sign_in_lost"))

        rule.onNodeWithText("Sign-in didn't finish. Try again.").assertIsDisplayed()
    }

    @Test
    fun `the key page opens on openrouter`() {
        show(EngineState.NeedsAccount(keyPage = "https://openrouter.ai/keys/abc"))
        press("Delete it on OpenRouter")

        assertEquals(listOf("open https://openrouter.ai/keys/abc"), events)
    }

    @Test
    fun `another key page is not offered`() {
        for (page in listOf(
            "https://openrouter.ai.example.com/keys/abc", "http://openrouter.ai/keys/abc",
            "https://openrouter.ai/keys", "https://openrouter.ai/auth", "intent://openrouter.ai/keys/abc",
            "https://openrouter.ai/keys/../auth?callback_url=x", "https://openrouter.ai/keys/a\\b",
        )) {
            assertEquals(false, isKeyPage(page), page)
        }
        show(EngineState.NeedsAccount(keyPage = "https://example.com/keys/abc"))

        rule.onNodeWithText("Delete it on OpenRouter").assertDoesNotExist()
    }

    @Test
    fun `signing in can be cancelled`() {
        show(EngineState.SigningIn("openrouter"))
        press("Cancel")

        assertEquals(listOf("cancel"), events)
    }

    @Test
    fun `a ready account names the provider and signs out`() {
        show(EngineState.Ready("OpenRouter", "openrouter/free"))
        rule.onNodeWithText("Connected to OpenRouter").assertIsDisplayed()
        rule.onNodeWithText("Model: openrouter/free").assertIsDisplayed()
        press("Sign out")

        assertEquals(listOf("out"), events)
    }

    @Test
    fun `a broken engine can be retried`() {
        show(EngineState.Broken("engine_timeout"))
        rule.onNodeWithText("The chat took too long to start.").assertIsDisplayed()
        press("Try again")

        assertEquals(listOf("retry"), events)
    }

    @Test
    fun `an outdated webview offers no retry`() {
        show(EngineState.Broken("webview_outdated"))

        rule.onNodeWithText("Update Android System WebView to use the chat.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertDoesNotExist()
    }
}
