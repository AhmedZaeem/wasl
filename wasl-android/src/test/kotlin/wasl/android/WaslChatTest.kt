package wasl.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.put
import org.junit.Rule
import org.junit.runner.RunWith
import wasl.core.AiEngine
import wasl.core.ChatMessage
import wasl.core.EngineState
import wasl.core.TurnEvent
import wasl.core.TurnRequest
import wasl.core.Wasl
import wasl.core.WaslBuilder
import wasl.core.demoScript

@RunWith(AndroidJUnit4::class)
class WaslChatTest {
    private class FakeLink : ActivityLink {
        val state = MutableStateFlow<EngineState>(EngineState.Loading)
        val attached = mutableListOf<ComponentActivity>()
        var opens = 0
        override var isAvailable = true

        override val engine = object : AiEngine {
            override val state = this@FakeLink.state
            override fun ask(request: TurnRequest): Flow<TurnEvent> = flowOf(
                TurnEvent.Text("**Hi** there"),
                TurnEvent.Done(listOf(ChatMessage.Assistant("**Hi** there"))),
            )

            override suspend fun signIn(account: String) = Unit
            override suspend fun cancelSignIn() = Unit
            override suspend fun signOut() {
                state.value = EngineState.NeedsAccount()
            }
        }

        override fun attach(activity: ComponentActivity) {
            attached += activity
        }

        override fun open() {
            opens++
        }

        override fun showApp() = Unit
        override fun close() = Unit
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val link = FakeLink()

    @AfterTest
    fun stop() = scope.cancel()

    private fun wasl(configure: WaslBuilder.() -> Unit = {}): Wasl =
        rule.runOnUiThread<Wasl> { Wasl(scope, configure) { link } }

    private fun ready() = rule.runOnUiThread { link.state.value = EngineState.Ready("ChatGPT", null) }

    @Test
    fun `the card leads from no wallet to a connected chat`() {
        link.isAvailable = false
        val wasl = wasl()
        rule.setContent { MaterialTheme { WaslChat(wasl) } }
        rule.onNodeWithText("Get TensorPass").assertIsDisplayed()

        link.isAvailable = true
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithText("Connect TensorPass").performClick()
        assertEquals(1, link.opens)
        rule.onNodeWithText("Open TensorPass").assertIsDisplayed()

        ready()
        rule.onNodeWithText("Open TensorPass").assertDoesNotExist()
        assertSame(rule.activity, link.attached.first())
    }

    @Test
    fun `a message is sent and the answer is drawn`() {
        val wasl = wasl()
        rule.setContent { MaterialTheme { WaslChat(wasl) } }
        rule.onNode(hasSetTextAction()).performTextInput("Hello")
        rule.onNodeWithText("Send").assertIsNotEnabled()

        rule.runOnUiThread { wasl.connect() }
        ready()
        rule.onNodeWithText("Send").assertIsEnabled().performClick()

        rule.onNodeWithText("Hello").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI: **Hi** there").assertIsDisplayed()
    }

    @Test
    fun `greeting and suggestions show only before the first question`() {
        val wasl = wasl()
        rule.setContent {
            MaterialTheme { WaslChat(wasl, greeting = "Welcome", suggestions = listOf("Plan my week")) }
        }
        rule.onNodeWithText("Welcome").assertIsDisplayed()
        rule.onNodeWithText("Plan my week").assertDoesNotExist()

        rule.runOnUiThread { wasl.connect() }
        ready()
        rule.onNodeWithText("Plan my week").performClick()

        rule.onNodeWithText("Welcome").assertDoesNotExist()
        assertEquals("Plan my week", (wasl.chat.value.transcript.first() as ChatMessage.User).content)
    }

    @Test
    fun `a tool waits for its card and shows its title`() {
        var saved = ""
        val wasl = rule.runOnUiThread<Wasl> {
            Wasl.demo(
                scope,
                demoScript { answer { call("save_note", args { put("text", "milk") }) } },
            ) {
                tool("save_note", "Saves a note.") {
                    val text = text("text", "The note")
                    run { args -> saved = args[text] }
                }
            }
        }
        rule.setContent { MaterialTheme { WaslChat(wasl) } }
        rule.runOnUiThread { wasl.send("save milk") }
        rule.waitUntil(5_000) { wasl.chat.value.card != null }
        assertEquals("", saved)

        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(APPROVE_TAG).performClick()
        rule.waitUntil(5_000) { saved == "milk" }

        rule.onNodeWithText("Save note: done").assertIsDisplayed()
    }

    @Test
    fun `parts of the chat can be replaced`() {
        val wasl = wasl()
        rule.setContent {
            MaterialTheme {
                WaslChat(wasl, connectContent = { Text("mine: $it") }, composer = { Text("my field") })
            }
        }

        rule.onNodeWithText("mine: Off").assertIsDisplayed()
        rule.onNodeWithText("my field").assertIsDisplayed()
        rule.onNodeWithText("Send").assertDoesNotExist()
    }

    @Test
    fun `the screen can start over and disconnect`() {
        val wasl = wasl()
        var backs = 0
        rule.setContent { MaterialTheme { WaslScreen(wasl, "Helper", onBack = { backs++ }) } }
        rule.onNodeWithText("Helper").assertIsDisplayed()
        rule.onNodeWithContentDescription("More").assertDoesNotExist()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)

        rule.runOnUiThread { wasl.connect() }
        ready()
        rule.runOnUiThread { wasl.send("Hello") }
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Connected to ChatGPT").assertIsDisplayed()
        rule.onNodeWithText("New chat").performClick()
        rule.onNodeWithText("Hello").assertDoesNotExist()

        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Disconnect").performClick()
        rule.onNodeWithText("Connect TensorPass").assertIsDisplayed()
    }

    @Test
    fun `a remembered chat lives through a new activity and each key has its own`() {
        val seen = mutableListOf<Wasl>()
        var other: Wasl? = null
        val content: @Composable () -> Unit = {
            seen += rememberWasl { instructions = "Be brief." }
            other = rememberWasl(key = "other") { }
        }
        rule.setContent(content)
        rule.waitForIdle()
        val first = seen.last()
        assertNotSame(first, other)

        rule.activityRule.scenario.recreate()
        rule.activityRule.scenario.onActivity { it.setContent(content = content) }
        rule.waitForIdle()

        assertSame(first, seen.last())
    }
}
