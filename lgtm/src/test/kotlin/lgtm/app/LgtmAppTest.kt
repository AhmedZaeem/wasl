package lgtm.app

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import lgtm.core.Language
import lgtm.core.Progress
import lgtm.core.ProgressFile
import lgtm.core.ReviewState
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class LgtmAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "progress.json") }
    private val saved = SavedStateHandle()
    private var today = LocalDate.of(2026, 12, 24)
    private lateinit var store: ProgressFile
    private var model: LgtmViewModel? = null
    private val screen by lazy { StateRestorationTester(rule) }

    private val progress: Progress get() = store.progress.value

    private fun state(id: String): ReviewState = progress.stateOf(id)

    private fun start(open: String? = null, language: Language = Language.EN) {
        screen.setContent { LgtmApp(remember { newModel(language) }) }
        waitFor { model?.week != null }
        if (open != null) open(open)
    }

    private fun newModel(language: Language): LgtmViewModel {
        store = ProgressFile(file)
        return LgtmViewModel(saved, store, { today }, wordDelayMs = 0).also {
            it.refresh(language)
            model = it
        }
    }

    private fun open(id: String) {
        rule.runOnUiThread { model?.open(id) }
        waitFor { model?.review?.challenge?.id == id }
    }

    private fun waitFor(condition: () -> Boolean) = rule.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun waitForText(text: String) = waitFor {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
    }

    private fun scrollAndTap(text: String) {
        rule.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun tapLine(line: Int) {
        rule.onNodeWithTag(numberTag(line), useUnmergedTree = true).performScrollTo()
        rule.onNodeWithTag(lineTag(line)).performClick()
    }

    private fun ask(question: String) {
        waitForText(question)
        rule.onNode(hasText(question) and isEnabledChip).performScrollTo().performClick()
    }

    private val isEnabledChip = SemanticsMatcher("is not text input") { !hasSetTextAction().matches(it) }

    @Test
    fun `today shows the challenge the week and the levels`() {
        start()

        val first = checkNotNull(model?.week).days.first()
        val title = checkNotNull(model?.pack).find(first.challengeId).title
        rule.onAllNodesWithText(title).onFirst().assertIsDisplayed()
        rule.onNodeWithText("Start").assertIsDisplayed().performClick()

        waitFor { model?.review?.challenge?.id == first.challengeId }
    }

    @Test
    fun `every challenge opens from the list`() {
        start()
        for (challenge in checkNotNull(model?.pack).challenges) {
            rule.onNodeWithTag(TODAY_TAG).assertIsDisplayed()
            rule.onNodeWithTag(challengeTag(challenge.id)).performScrollTo().performClick()
            waitFor { model?.review?.challenge?.id == challenge.id }
            rule.onNodeWithText(challenge.title).assertIsDisplayed()
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            waitFor { model?.review == null }
        }
    }

    @Test
    fun `a wrong pick can be tried again and a right one is scored`() {
        start("page-offset")
        rule.onNodeWithText("Check").performScrollTo().assertIsNotEnabled()

        tapLine(2)
        rule.onNodeWithText("Check").performScrollTo().assertIsEnabled().performClick()
        waitForText("Wrong tries: 1. You can still score 90.")
        rule.onNodeWithText("Check").assertIsNotEnabled()

        tapLine(8)
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("Page 1 skips items")
        scrollAndTap("Check")
        waitForText("You found it")

        rule.onNodeWithText("Score 90").performScrollTo().assertIsDisplayed()
        assertEquals("Page 1 skips items", state("page-offset").answer)
        assertEquals(1, state("page-offset").wrong)
        rule.onNodeWithText("Check").assertDoesNotExist()
    }

    @Test
    fun `picking new lines hides the message about the wrong ones`() {
        start("page-offset")
        tapLine(2)
        scrollAndTap("Check")
        waitForText("Wrong tries: 1. You can still score 90.")

        tapLine(7)

        rule.onNodeWithText("Wrong tries", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Picked: Line 7").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `giving up asks first and then opens the answer`() {
        start("cancel-swallowed")
        scrollAndTap("I give up")
        tap("Keep trying")
        assertTrue(!state("cancel-swallowed").gaveUp)

        scrollAndTap("I give up")
        tap("Open the answer")
        waitForText("CancellationException is caught and hidden")

        rule.onNodeWithText("Score 0").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Lines 5 to 7").assertExists()
    }

    @Test
    fun `the demo says it is a demo and its hint becomes a card`() {
        start("page-offset")
        tap("Talk")
        rule.onNodeWithText("Demo", substring = true).assertIsDisplayed()

        ask("Give me a hint")

        waitForText("Take five items and a page size of two.")
        rule.onNodeWithText("This hint cost 20 points.").assertExists()
        assertEquals(1, state("page-offset").hints)
    }

    @Test
    fun `an approved plan change is saved`() {
        start("page-offset")
        val before = progress.plan
        val question = askForPlan()

        tap("Approve")
        waitForText("The plan has changed")

        assertNotEquals(before, progress.plan)
        assertTrue(checkNotNull(progress.plan).days[1].skill in question)
    }

    @Test
    fun `a declined plan change keeps the plan`() {
        start("page-offset")
        val before = progress.plan
        askForPlan()

        tap("Decline")
        waitForText("You declined. The plan is the same.")

        assertEquals(before, progress.plan)
    }

    private fun askForPlan(): String {
        tap("Talk")
        val question = checkNotNull(model?.review).engine.offer().first { "next day" in it }
        ask(question)
        waitForText("Approve")
        return question
    }

    @Test
    fun `a design marks points and is scored when finished`() {
        start("offline-comments")
        rule.onNodeWithText("Points found: 0 of 4").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Sending is retried when the network returns").assertDoesNotExist()
        tap("Talk")
        ask("A background job sends again when the network is back")
        waitForText("That point counts.")

        tap("Brief")
        rule.onNodeWithText("Points found: 1 of 4").assertExists()
        rule.onNodeWithText("Sending is retried when the network returns").assertExists()
        scrollAndTap("Finish")
        rule.onNodeWithText("Finish with 1 of 4 points?").assertIsDisplayed()
        tap("Finish now")

        waitForText("Score 25")
        rule.onNodeWithText("The comment is saved on the phone before it is sent").assertExists()
    }

    @Test
    fun `a killed app comes back to the same challenge`() {
        start("page-offset")
        tapLine(2)
        scrollAndTap("Check")
        waitForText("Wrong tries: 1")
        tapLine(8)
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("The offset")

        val killed = model
        screen.emulateSavedInstanceStateRestore()
        waitFor { model !== killed && model?.review != null }

        waitForText("Picked: Line 8")
        rule.onNodeWithText("The offset").assertExists()
        scrollAndTap("Check")
        waitForText("Score 90")
    }

    @Test
    fun `a finished challenge starts over on another day`() {
        start("page-offset")
        tapLine(8)
        scrollAndTap("Check")
        waitForText("Score 100")
        rule.runOnUiThread { model?.leave() }

        today = today.plusDays(1)
        rule.runOnUiThread { model?.refresh(Language.EN) }
        waitFor { model?.day == today }
        open("page-offset")

        rule.onNodeWithText("Check").performScrollTo().assertIsNotEnabled()
        assertEquals(1, progress.results.size)
    }

    @Test
    fun `a new language keeps the place and the progress`() {
        start("page-offset")
        tapLine(2)
        scrollAndTap("Check")
        waitForText("Wrong tries: 1")

        rule.runOnUiThread { model?.refresh(Language.AR) }

        waitForText("الصفحة الأولى ناقصة")
        assertEquals(1, state("page-offset").wrong)
    }

    @Test
    fun `leaving during a card declines it`() {
        start("page-offset")
        val before = progress.plan
        askForPlan()

        rule.runOnUiThread { model?.leave() }
        rule.waitForIdle()

        assertNull(model?.review)
        assertEquals(before, progress.plan)
    }

    @Test
    @Config(qualifiers = "w900dp-h411dp-land")
    fun `large text in landscape leaves room for the chat`() {
        RuntimeEnvironment.setFontScale(2f)
        start("page-offset")

        rule.onNodeWithTag("wasl_chat").assertHeightIsAtLeast(160.dp)
        rule.onNodeWithText("Send").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar")
    fun `the Arabic app speaks Arabic`() {
        start("page-offset", Language.AR)

        rule.onNodeWithText("افحص").performScrollTo().assertIsNotEnabled()
        tap("المحادثة")
        ask("عطيني تلميح")
        waitForText("خد خمس عناصر")
    }
}
