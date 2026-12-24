package lgtm.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.runner.RunWith
import wasl.core.ToolCall
import wasl.core.ToolErrors
import wasl.core.ToolResult
import wasl.core.TurnId

@RunWith(AndroidJUnit4::class)
class ToolCardTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(name: String, result: ToolResult?) {
        val call = ToolCall(TurnId("t"), "c", name, JsonObject(emptyMap()))
        rule.setContent { MaterialTheme { ToolCard(call, result) } }
    }

    private fun sees(text: String) = rule.onNodeWithText(text).assertIsDisplayed()

    @Test
    fun `an answer that opens too early says what to do`() {
        show("reveal_issue", ToolResult.Error("try_first", "The user must try two times."))
        sees("Try two times or give up before the answer opens.")
    }

    @Test
    fun `a third hint says that both are used`() {
        show("get_hint", ToolResult.Error("no_more_hints", "Both hints were used."))
        sees("Both hints are used.")
    }

    @Test
    fun `an unknown error is still shown`() {
        show("change_plan", ToolErrors.toolFailed)
        sees("This step did not finish.")
    }

    @Test
    fun `an open card is announced in the chat`() {
        show("change_plan", null)
        sees("The plan change waits for your answer.")
    }

    @Test
    fun `an answer shows its lines and reason`() {
        show("reveal_issue", ToolResult.Ok("""{"first_line":5,"last_line":7,"title":"Hidden","why":"It hides"}"""))
        sees("Lines 5 to 7")
        sees("Hidden")
        sees("It hides")
    }
}
