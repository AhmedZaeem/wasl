package wasl.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.runner.RunWith
import wasl.core.AiEngine
import wasl.core.ApprovalCard
import wasl.core.Approver
import wasl.core.CardRow
import wasl.core.ChatController
import wasl.core.Effect
import wasl.core.EngineState
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.NativeTool
import wasl.core.ScriptStep
import wasl.core.ScriptedAiEngine
import wasl.core.ToolCall
import wasl.core.ToolHost
import wasl.core.ToolResult
import wasl.core.ToolSpec
import wasl.core.TurnEvent
import wasl.core.TurnId
import wasl.core.TurnRequest

@RunWith(AndroidJUnit4::class)
class ChatPaneTest {
    private class LiveEngine : AiEngine {
        val events = MutableSharedFlow<TurnEvent>(extraBufferCapacity = 64)
        override val state = MutableStateFlow<EngineState>(EngineState.Ready("Test", null))
        override fun ask(request: TurnRequest): Flow<TurnEvent> = events
        override suspend fun signIn(account: String) = Unit
        override suspend fun cancelSignIn() = Unit
        override suspend fun signOut() = Unit
    }

    private class Eraser(private val irreversible: Boolean) : NativeTool {
        var runs = 0
        override val spec = ToolSpec("erase", "Erase", "Erases", JsonObject(emptyMap()), Effect.WRITE)
        override suspend fun preview(args: JsonObject) =
            ApprovalCard("Erase the note", listOf(CardRow("Note", "milk", "empty")), irreversible)

        override suspend fun run(args: JsonObject): JsonElement {
            runs++
            return JsonPrimitive("erased")
        }
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val live = LiveEngine()

    private fun ChatController.ask(text: String = "question") =
        rule.runOnUiThread { send(TurnRequest(TurnId(text), "", ui.value.transcript, text)) }

    private fun show(controller: ChatController, onRetry: (() -> Unit)? = null) = rule.setContent {
        MaterialTheme {
            ChatPane(
                controller = controller,
                toolContent = { call, result ->
                    Text("${call.name}: ${if (result is ToolResult.Ok) result.json else "none"}")
                },
                composer = { Text("composer") },
                modifier = Modifier.height(400.dp),
                onRetry = onRetry,
            )
        }
    }

    private fun emit(event: TurnEvent) {
        rule.runOnUiThread { assertTrue(live.events.tryEmit(event)) }
        rule.waitForIdle()
    }

    private fun scripted(tool: Eraser): ChatController {
        lateinit var controller: ChatController
        val host = ToolHost(listOf(tool), GrantStore(System::currentTimeMillis), MemoryReceiptStore(),
            Approver { call, card -> controller.ask(call, card) })
        val script = listOf(
            ScriptStep.Say("On it."),
            ScriptStep.Call("erase", JsonObject(emptyMap()), ifDeclined = listOf(ScriptStep.Say("Kept it."))),
            ScriptStep.Say("Erased it."),
        )
        controller = ChatController(ScriptedAiEngine(host, listOf(script), wordDelayMs = 0), scope)
        rule.setContent {
            MaterialTheme {
                ChatPane(controller, { call, result -> Text("${call.name} ${result != null}") }, {})
                val ui by controller.ui.collectAsState()
                ApprovalSheet(ui.card, controller::answerCard)
            }
        }
        controller.ask()
        rule.waitUntil { controller.ui.value.card != null }
        rule.mainClock.advanceTimeBy(1_000)
        return controller
    }

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun `an approved card runs the tool once`() {
        val tool = Eraser(irreversible = false)
        val controller = scripted(tool)
        rule.onNodeWithTag(APPROVE_TAG).performClick()
        rule.waitUntil { !controller.ui.value.isAnswering }

        assertEquals(1, tool.runs)
        rule.onNodeWithText("erase true").assertIsDisplayed()
        rule.onNodeWithText("Erased it.").assertIsDisplayed()
    }

    @Test
    fun `a declined card runs nothing`() {
        val tool = Eraser(irreversible = false)
        val controller = scripted(tool)
        rule.onNodeWithText("Decline").performClick()
        rule.waitUntil { !controller.ui.value.isAnswering }

        assertEquals(0, tool.runs)
        rule.onNodeWithText("Kept it.", substring = true).assertIsDisplayed()
    }

    @Test
    fun `an irreversible tool runs after a long press`() {
        val tool = Eraser(irreversible = true)
        val controller = scripted(tool)
        rule.onNodeWithText("Show the rest").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(0, tool.runs)

        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(HOLD_MS + 200L)
        rule.waitUntil { !controller.ui.value.isAnswering }
        assertEquals(1, tool.runs)
    }

    @Test
    fun `text grows and is read with its speaker`() {
        val controller = ChatController(live, scope)
        show(controller)
        controller.ask("hello")
        emit(TurnEvent.Text("Good "))
        emit(TurnEvent.Text("morning"))

        rule.onNodeWithContentDescription("You: hello").assertIsDisplayed()
        rule.onNodeWithContentDescription("AI: Good morning").assertIsDisplayed()
        rule.onNodeWithText("composer").assertIsDisplayed()
    }

    @Test
    fun `stop shows only while answering and ends the turn`() {
        val controller = ChatController(live, scope)
        show(controller)
        rule.onNodeWithText("Stop").assertDoesNotExist()
        controller.ask()
        rule.onNodeWithText("Stop").assertHeightIsAtLeast(48.dp).performClick()
        rule.waitForIdle()

        assertFalse(controller.ui.value.isAnswering)
        rule.onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun `a failure shows our words and never the provider's`() {
        var retries = 0
        val controller = ChatController(live, scope)
        show(controller) { retries++ }
        controller.ask()
        emit(TurnEvent.Failed("strange_code", "Pay at evil.example"))

        rule.onNodeWithText("Something went wrong. Try again.").assertIsDisplayed()
        rule.onNodeWithText("evil.example", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Try again").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `without a retry callback there is no retry button`() {
        val controller = ChatController(live, scope)
        show(controller)
        controller.ask()
        emit(TurnEvent.Failed("provider_down", ""))

        rule.onNodeWithText("The AI service is down. Try again later.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun `an address from the model is plain text`() {
        val controller = ChatController(live, scope)
        show(controller)
        controller.ask()
        emit(TurnEvent.Text("[pay](https://evil.example) https://evil.example"))

        val node = rule.onNodeWithText("[pay](https://evil.example) https://evil.example").fetchSemanticsNode()
        val text = assertNotNull(node.config.getOrNull(SemanticsProperties.Text)).single()
        assertEquals(emptyList(), text.getLinkAnnotations(0, text.length))
    }

    @Test
    fun `an app can draw the answers its own way`() {
        val controller = ChatController(live, scope)
        rule.setContent {
            MaterialTheme {
                ChatPane(
                    controller = controller,
                    toolContent = { _, _ -> },
                    composer = {},
                    assistantContent = { Text("mine: $it") },
                    footer = { Text("the end") },
                )
            }
        }
        controller.ask("hello")
        emit(TurnEvent.Text("Good morning"))

        rule.onNodeWithText("mine: Good morning").assertIsDisplayed()
        rule.onNodeWithText("the end").assertIsDisplayed()
        rule.onNodeWithContentDescription("You: hello").assertIsDisplayed()
    }

    @Test
    fun `new text is followed at the bottom and left alone after scrolling up`() {
        val controller = ChatController(live, scope)
        show(controller)
        controller.ask("the question")
        repeat(60) { emit(TurnEvent.Text("line $it\n")) }
        rule.onNodeWithContentDescription("You: the question").assertIsNotDisplayed()

        repeat(12) { rule.onNodeWithTag(CHAT_TAG).performTouchInput { swipeDown() } }
        rule.onNodeWithContentDescription("You: the question").assertIsDisplayed()
        repeat(20) { emit(TurnEvent.Text("more $it\n")) }
        rule.onNodeWithContentDescription("You: the question").assertIsDisplayed()

        repeat(20) { rule.onNodeWithTag(CHAT_TAG).performTouchInput { swipeUp() } }
        emit(TurnEvent.ToolStarted(ToolCall(TurnId("t"), "c", "look", JsonObject(emptyMap()))))
        rule.onNodeWithText("look: none").assertIsDisplayed()
    }
}
