package lgtm.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import lgtm.core.Note
import lgtm.core.Weight
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CodeViewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var picked by mutableStateOf<IntRange?>(null)

    private fun show(answer: IntRange? = null, isLocked: Boolean = false) {
        val lines = listOf("fun page() {", "", "    val offset = number * size + ".repeat(6), "}") + List(6) { "x" }
        rule.setContent {
            MaterialTheme {
                CodeView(
                    lines = lines,
                    picked = picked,
                    answer = answer,
                    onTap = if (isLocked) null else { line -> picked = picked.tapped(line) },
                    modifier = Modifier.width(300.dp),
                )
            }
        }
    }

    private fun left(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().left

    @Test
    fun `a second tap extends the range up to five lines`() {
        assertEquals(3..3, null.tapped(3))
        assertEquals(3..5, (3..3).tapped(5))
        assertEquals(1..3, (3..3).tapped(1))
        assertEquals(3..7, (3..3).tapped(7))
        assertEquals(8..8, (3..3).tapped(8))
        assertEquals(6..6, (1..5).tapped(6))
        assertEquals(4..4, (3..5).tapped(4))
        assertNull((3..3).tapped(3))
    }

    @Test
    fun `a line says its number its text and if it is picked`() {
        show()
        rule.onNodeWithContentDescription("Line 1: fun page() {").assertIsNotSelected().performClick()

        rule.onNodeWithContentDescription("Line 1: fun page() {").assertIsSelected()
        rule.onNodeWithContentDescription("Line 2, empty").performClick()
        assertEquals(1..2, picked)
    }

    @Test
    fun `every line is easy to hit`() {
        show()

        for (line in 1..4) rule.onNodeWithTag(lineTag(line)).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `the number picks its line too`() {
        show()

        rule.onNodeWithTag(numberTag(3), useUnmergedTree = true).performClick()

        assertEquals(3..3, picked)
    }

    @Test
    @Config(qualifiers = "ar")
    fun `code reads from the left in Arabic`() {
        show()

        assertTrue(left(numberTag(1)) < left(lineTag(1)))
        assertEquals(left(lineTag(1)), left(lineTag(3)))
        rule.onNodeWithContentDescription("السطر 1: fun page() {").assertIsNotSelected()
    }

    @Test
    fun `numbers stay while the code scrolls`() {
        show()
        val number = left(numberTag(3))
        val code = left(lineTag(3))

        rule.onNodeWithTag(CODE_TAG).performTouchInput { swipeLeft() }
        rule.waitForIdle()

        assertEquals(number, left(numberTag(3)))
        assertTrue(left(lineTag(3)) < code)
        assertEquals(left(lineTag(3)), left(lineTag(1)))
    }

    @Test
    fun `a locked view shows the answer and takes no taps`() {
        show(answer = 3..3, isLocked = true)

        rule.onNodeWithTag(lineTag(3)).assertHasNoClickAction().assertIsSelected()
        rule.onNodeWithTag(lineTag(1)).assertHasNoClickAction()
    }

    @Test
    fun `a note sits under its last line and the numbers go on`() {
        rule.setContent {
            MaterialTheme {
                NotedCode(listOf("a", "b", "c", "d"), listOf(Note(2, 3, Weight.MUST, "Leak", "Nothing closes it")))
            }
        }

        val note = rule.onNodeWithText("Leak").getUnclippedBoundsInRoot()
        assertTrue(rule.onNodeWithTag(lineTag(3)).getUnclippedBoundsInRoot().bottom <= note.top)
        assertTrue(rule.onNodeWithTag(lineTag(4)).getUnclippedBoundsInRoot().top >= note.bottom)
        rule.onNodeWithTag(lineTag(2)).assertIsSelected()
        rule.onNodeWithTag(lineTag(4)).assertIsNotSelected()
    }
}
