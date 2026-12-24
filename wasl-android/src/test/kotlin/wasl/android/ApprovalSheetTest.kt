package wasl.android

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import wasl.core.ApprovalCard
import wasl.core.CardDesk
import wasl.core.CardRow
import wasl.core.OpenCard
import wasl.core.ToolCall
import wasl.core.TurnId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ApprovalSheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val desk = CardDesk()
    private val answers = mutableListOf<Pair<OpenCard, Boolean>>()
    private var isShown by mutableStateOf(true)
    private var covered = 0.dp

    private fun ask(
        irreversible: Boolean = false,
        title: String = "Change the note",
        rows: List<CardRow> = listOf(CardRow("Text", "old text", "new text")),
    ): Deferred<Boolean> {
        val card = ApprovalCard(title, rows, irreversible)
        return scope.async { desk.ask(ToolCall(TurnId("t"), title, "note", JsonObject(emptyMap())), card) }
    }

    private fun show() {
        rule.setContent {
            val card by desk.open.collectAsState()
            MaterialTheme {
                if (isShown) {
                    ApprovalSheet(card, { shown, approved ->
                        answers += shown to approved
                        desk.answer(shown, approved)
                    }, bottomCover = covered)
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun hold(ms: Long) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(ms)
    }

    private fun release() {
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun `a card shows what changes`() {
        ask()
        show()

        for (text in listOf("Change the note", "Text", "old text", "new text")) {
            rule.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun `a tap approves the card that was shown`() {
        val answer = ask()
        val card = assertNotNull(desk.open.value)
        show()
        rule.onNodeWithTag(APPROVE_TAG).assertHeightIsAtLeast(48.dp).performClick()
        rule.waitForIdle()

        assertTrue(answer.getCompleted())
        assertSame(card, answers.single().first)
    }

    @Test
    fun `the buttons stay above a covered bottom`() {
        covered = 200.dp
        ask()
        show()

        val bottom = rule.onNodeWithText("Decline").assertIsDisplayed().getUnclippedBoundsInRoot().bottom
        val screen = rule.onAllNodes(isRoot()).onLast().getUnclippedBoundsInRoot().bottom
        assertTrue(bottom <= screen - 200.dp, "$bottom of $screen")
    }

    private fun longChange() = List(20) { CardRow("Row $it", "old $it", "new $it") }

    private fun readToTheEnd() {
        repeat(40) {
            if (rule.onAllNodesWithText("Show the rest").fetchSemanticsNodes().isEmpty()) return
            rule.onNodeWithText("Show the rest").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
        }
    }

    @Test
    fun `a change that does not fit cannot be approved before its end was shown`() {
        val answer = ask(rows = longChange())
        show()
        rule.onNodeWithTag(APPROVE_TAG).assertDoesNotExist()
        rule.onNodeWithText("Decline").assertIsDisplayed()

        readToTheEnd()

        rule.onNodeWithText("new 19").assertIsDisplayed()
        assertFalse(answer.isCompleted)
        rule.onNodeWithTag(APPROVE_TAG).performClick()
        rule.waitForIdle()
        assertTrue(answer.getCompleted())
    }

    @Test
    fun `scrolling by hand to the end also offers approval`() {
        ask(rows = longChange())
        show()
        rule.onNodeWithText("new 19").performScrollTo()
        rule.mainClock.advanceTimeBy(1_000)

        rule.onNodeWithTag(APPROVE_TAG).assertIsEnabled()
    }

    @Test
    fun `a tap for the rest does not approve when the approve button takes its place`() {
        val answer = ask(rows = longChange())
        show()
        rule.onNodeWithText("new 18").performScrollTo()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Show the rest").performClick()
        repeat(60) {
            if (rule.onAllNodesWithTag(APPROVE_TAG).fetchSemanticsNodes().isEmpty()) rule.mainClock.advanceTimeByFrame()
        }
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { click() }
        rule.mainClock.advanceTimeBy(100)

        assertFalse(answer.isCompleted)
    }

    @Test
    fun `an irreversible change that does not fit has no hold button before its end was shown`() {
        ask(irreversible = true, rows = longChange())
        show()
        rule.onNodeWithTag(APPROVE_TAG).assertDoesNotExist()

        readToTheEnd()

        rule.onNodeWithTag(APPROVE_TAG).assertIsDisplayed()
    }

    @Test
    fun `decline declines`() {
        val answer = ask()
        show()
        rule.onNodeWithText("Decline").assertHeightIsAtLeast(48.dp).performClick()
        rule.waitForIdle()

        assertFalse(answer.getCompleted())
    }

    @Test
    fun `back declines`() {
        val answer = ask()
        show()
        rule.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        assertFalse(answer.getCompleted())
    }

    @Test
    fun `leaving the screen declines`() {
        val answer = ask()
        show()
        isShown = false
        rule.waitForIdle()

        assertFalse(answer.getCompleted())
    }

    @Test
    fun `turning the phone keeps the card open`() {
        val answer = ask()
        show()

        rule.activityRule.scenario.recreate()

        assertFalse(answer.isCompleted)
        assertNotNull(desk.open.value)
    }

    @Test
    fun `the second tap of a double tap does not approve the next card`() {
        val first = ask(title = "First")
        val second = ask(title = "Second")
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(APPROVE_TAG).performClick()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Second").assertExists()
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { click() }
        rule.mainClock.advanceTimeBy(100)

        assertTrue(first.getCompleted())
        assertFalse(second.isCompleted)

        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { click() }
        rule.mainClock.advanceTimeBy(100)
        assertTrue(second.getCompleted())
        assertNotSame(answers.first().first, answers.last().first)
    }

    @Test
    fun `an irreversible card ignores a tap and a short hold`() {
        val answer = ask(irreversible = true)
        show()
        readToTheEnd()
        rule.onNodeWithText("This can't be undone.").assertIsDisplayed()
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { click() }
        hold(HOLD_MS / 2L)
        release()
        rule.mainClock.advanceTimeBy(3_000)

        assertFalse(answer.isCompleted)
    }

    @Test
    fun `holding an irreversible card shows progress and then approves`() {
        val answer = ask(irreversible = true)
        show()
        readToTheEnd()
        hold(HOLD_MS / 2L)
        val progress = rule.onNodeWithTag(APPROVE_TAG).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertTrue(assertNotNull(progress).current in 0.3f..0.7f, "$progress")
        assertFalse(answer.isCompleted)

        rule.mainClock.advanceTimeBy(HOLD_MS.toLong())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(answer.getCompleted())
        assertEquals(1, answers.count { it.second })
    }

    @Test
    fun `sliding off the button stops the hold`() {
        val answer = ask(irreversible = true)
        show()
        readToTheEnd()
        hold(HOLD_MS / 2L)
        rule.onNodeWithTag(APPROVE_TAG).performTouchInput { moveTo(topLeft.copy(y = -400f)) }
        rule.mainClock.advanceTimeBy(HOLD_MS * 2L)

        assertFalse(answer.isCompleted)
    }

    @Test
    fun `an accessibility action approves an irreversible card and a plain click does not exist`() {
        val answer = ask(irreversible = true)
        show()
        readToTheEnd()
        val node = rule.onNodeWithTag(APPROVE_TAG)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .fetchSemanticsNode()
        val action = assertNotNull(node.config.getOrNull(SemanticsActions.CustomActions)).single()
        assertEquals("Approve", action.label)
        rule.runOnUiThread { action.action() }
        rule.waitForIdle()

        assertTrue(answer.getCompleted())
    }

    @Test
    fun `touches through another window are dropped`() {
        val answer = ask()
        show()
        val root = assertNotNull(filteringViewIn(ShadowDialog.getLatestDialog().window!!.decorView))
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            now, now, MotionEvent.ACTION_DOWN, 1,
            arrayOf(MotionEvent.PointerProperties()), arrayOf(MotionEvent.PointerCoords()),
            0, 0, 1f, 1f, 0, 0, 0, MotionEvent.FLAG_WINDOW_IS_OBSCURED,
        )

        assertFalse(rule.runOnUiThread<Boolean> { root.dispatchTouchEvent(event) })
        assertFalse(answer.isCompleted)
    }

    @Test
    fun `no card shows nothing`() {
        show()

        assertNull(ShadowDialog.getLatestDialog())
        assertEquals(emptyList(), answers)
    }

    private fun filteringViewIn(view: View): View? {
        if (view.filterTouchesWhenObscured) return view
        val group = view as? ViewGroup ?: return null
        return (0 until group.childCount).firstNotNullOfOrNull { filteringViewIn(group.getChildAt(it)) }
    }
}
