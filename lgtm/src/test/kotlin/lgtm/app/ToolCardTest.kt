package lgtm.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private fun show(name: String, result: ToolResult?, onOpen: (String) -> Unit = {}) {
        val call = ToolCall(TurnId("t"), "c", name, JsonObject(emptyMap()))
        rule.setContent { MaterialTheme { ToolCard(call, result, onOpen) } }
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
        sees("This waits for your answer.")
    }

    @Test
    fun `an answer shows its lines and reason`() {
        show("reveal_issue", ToolResult.Ok("""{"first_line":5,"last_line":7,"title":"Hidden","why":"It hides"}"""))
        sees("Lines 5 to 7")
        sees("Hidden")
        sees("It hides")
    }

    @Test
    fun `a refused challenge says that nothing was added`() {
        show("write_challenge", ToolResult.Error("quote_not_unique", "The quote is there twice."))
        sees("The app refused this step because it was not valid.")
    }

    @Test
    fun `a new challenge opens from its card`() {
        var opened = ""
        show("write_challenge", ToolResult.Ok("""{"id":"own-1","title":"The last item","skill":"kotlin","level":1}""")) {
            opened = it
        }
        sees("The last item")
        rule.onNodeWithText("Open it").performClick()
        assertEquals("own-1", opened)
    }

    @Test
    fun `a review shows its verdict and notes`() {
        val note = """{"first_line":2,"last_line":3,"title":"Close `file`"}"""
        show("submit_review", ToolResult.Ok("""{"is_good":false,"summary":"One **leak**","notes":[$note]}"""))
        sees("Needs changes")
        sees("One leak")
        sees("Close file")
        sees("Lines 2 to 3")
    }
}
