package lgtm.app

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import lgtm.core.Attempt
import lgtm.core.Language
import lgtm.core.OwnChallenge
import lgtm.core.Progress
import lgtm.core.ProgressFile
import lgtm.core.ReviewState
import lgtm.core.Snippet
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import wasl.core.EngineState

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
    private lateinit var link: FakeLink
    private var windowHeight by mutableStateOf(Dp.Infinity)
    private var model: LgtmViewModel? = null
    private val screen by lazy { StateRestorationTester(rule) }

    private val progress: Progress get() = store.progress.value

    private val openId: String? get() = (model?.place as? Place.Task)?.challenge?.id

    private fun state(id: String): ReviewState = progress.stateOf(id)

    private fun start(
        open: String? = null,
        language: Language = Language.EN,
        isOn: Boolean = false,
        progress: Progress = Progress(isWelcomed = true),
    ) {
        if (!file.exists()) runBlocking { ProgressFile(file).update { progress } }
        screen.setContent {
            Box(Modifier.heightIn(max = windowHeight)) { LgtmApp(remember { newModel(language) }) }
        }
        waitFor { model?.isReady == true }
        if (isOn) connect()
        if (open != null) open(open)
    }

    private fun connect() = rule.runOnUiThread {
        model?.connect()
        link.state.value = EngineState.Ready("OpenRouter", "test/model")
    }

    private fun newModel(language: Language): LgtmViewModel {
        store = ProgressFile(file)
        return LgtmViewModel(saved, store, { today }) { tools -> FakeLink(tools).also { link = it } }.also {
            it.refresh(language)
            model = it
        }
    }

    private fun open(id: String) {
        rule.runOnUiThread { model?.openChallenge(id) }
        waitFor { openId == id }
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

    private fun tapTab(tab: Tab) {
        rule.onNodeWithTag(tabTag(tab)).performClick()
        waitFor { model?.tab == tab }
    }

    private fun write(text: String) {
        rule.onNode(hasSetTextAction()).performTextInput(text)
    }

    @Test
    fun `the first start explains the app once`() {
        start(progress = Progress())
        rule.onNodeWithTag(WELCOME_TAG).assertIsDisplayed()

        scrollAndTap("Start")
        waitFor { progress.isWelcomed }

        rule.onNodeWithTag(WELCOME_TAG).assertDoesNotExist()
        rule.onNodeWithTag(TODAY_TAG).assertIsDisplayed()
    }

    @Test
    fun `today shows the challenge the week and the levels`() {
        start()

        val first = checkNotNull(progress.plan).days.first()
        val title = checkNotNull(model).packOf(progress).find(first.challengeId).title
        rule.onNodeWithText(title).assertIsDisplayed()
        rule.onNodeWithText("Days in a row", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Start").assertIsDisplayed().performClick()

        waitFor { openId == first.challengeId }
    }

    @Test
    fun `solving on two days makes a row`() {
        val results = listOf(1L, 0L).map { Attempt("page-offset", "kotlin", today.minusDays(it), 100, false) }
        start(progress = Progress(isWelcomed = true, results = results))

        rule.onNodeWithText("Days in a row: 2").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `every challenge opens from the list`() {
        start()
        tapTab(Tab.CHALLENGES)
        for (challenge in checkNotNull(model).packOf(progress).challenges) {
            rule.onNodeWithTag(CHALLENGES_TAG).assertExists()
            rule.onNodeWithTag(challengeTag(challenge.id)).performScrollTo().performClick()
            waitFor { openId == challenge.id }
            rule.onNodeWithText(challenge.title).assertIsDisplayed()
            goBack()
            waitFor { model?.place == null }
        }
        goBack()
        waitFor { model?.tab == Tab.TODAY }
    }

    private fun goBack() {
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun `without the wallet the app offers to get it`() {
        start()
        rule.runOnUiThread {
            link.hasWallet = false
            model?.refresh(Language.EN)
        }

        rule.onNodeWithText("Get TensorPass").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Connect TensorPass").assertDoesNotExist()
        assertEquals(0, link.opens)
    }

    @Test
    fun `connecting waits for the approval and then the app comes back`() {
        start()
        scrollAndTap("Connect TensorPass")
        waitForText("Approve LGTM in TensorPass, then come back here.")
        assertEquals(1, link.opens)
        assertEquals(0, link.appShown)

        rule.runOnUiThread { link.state.value = EngineState.Ready("OpenRouter", "test/model") }
        waitFor { model?.connection?.value is Connection.On }

        assertEquals(1, link.appShown)
        rule.onNodeWithText("Approve LGTM", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a lost wallet page can be connected again`() {
        start(isOn = true)
        rule.runOnUiThread { link.state.value = EngineState.Broken("channel_lost") }

        waitForText("The chat lost its link to the app.")
        scrollAndTap("Connect again")

        assertEquals(2, link.opens)
    }

    @Test
    fun `the settings disconnect the account`() {
        start(isOn = true)
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Connected through OpenRouter").assertIsDisplayed()
        rule.onNodeWithText("Model: test/model").assertIsDisplayed()

        scrollAndTap("Disconnect")
        waitForText("Connect TensorPass")

        assertEquals(1, link.signOuts)
        goBack()
        rule.onNodeWithTag(TODAY_TAG).assertIsDisplayed()
    }

    @Test
    fun `deleting everything asks first and starts over`() {
        start(isOn = true, progress = Progress(isWelcomed = true, snippets = listOf(SNIPPET)))
        rule.onNodeWithContentDescription("Settings").performClick()
        scrollAndTap("Delete everything")
        tap("Keep")
        assertEquals(1, progress.snippets.size)

        scrollAndTap("Delete everything")
        tap("Delete")
        waitFor { progress.snippets.isEmpty() }

        rule.onNodeWithTag(WELCOME_TAG).assertIsDisplayed()
        assertEquals(1, link.signOuts)
    }

    @Test
    fun `the coach writes a challenge that opens after approval`() {
        start(isOn = true)
        link.answers(use("write_challenge", WRITTEN), say("It is ready."))
        tapTab(Tab.CHALLENGES)
        scrollAndTap("Ask the coach for a new one")
        waitFor { model?.coach != null }
        assertEquals("Write me a new challenge about ", model?.coachDraft)
        write("loops")
        tap("Send")

        waitForText("Add this challenge?")
        assertTrue(progress.own.isEmpty())
        readTheCard()
        tap("Approve")
        waitForText("Challenge added")
        assertEquals("", model?.coachDraft)
        scrollAndTap("Open it")

        waitFor { openId == progress.own.single().id }
        rule.onNodeWithText("Written by AI. The answer may be wrong.").assertIsDisplayed()
    }

    private fun readTheCard() {
        while (rule.onAllNodesWithText("Show the rest").fetchSemanticsNodes().isNotEmpty()) {
            tap("Show the rest")
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
        }
    }

    @Test
    fun `a written challenge can be deleted`() {
        start(progress = Progress(isWelcomed = true, own = listOf(OWN)))
        open(OWN.id)
        rule.onNodeWithContentDescription("Delete").performClick()
        tap("Delete")
        waitFor { progress.own.isEmpty() && model?.place == null }

        tapTab(Tab.CHALLENGES)
        rule.onNodeWithTag(challengeTag(OWN.id)).assertDoesNotExist()
    }

    @Test
    fun `a long suggestion stays on one line`() {
        start(isOn = true)
        tapTab(Tab.COACH)
        waitForText("Write me a challenge for my weakest skill")
        val heights = listOf("What should I practise today?", "Write me a challenge for my weakest skill")
            .map { rule.onNodeWithText(it).fetchSemanticsNode().size.height }
        assertEquals(1, heights.toSet().size)
    }

    @Test
    fun `the coach remembers the chat until it is cleared`() {
        start(isOn = true)
        link.answers(say("Practise **sql** today."))
        tapTab(Tab.COACH)
        waitFor { model?.coach != null }
        ask("What should I practise today?")
        waitForText("Practise sql today.")
        assertEquals(setOf("change_plan", "write_challenge"), link.offered.toSet())
        waitFor { progress.coach.size == 2 }

        tapTab(Tab.TODAY)
        tapTab(Tab.COACH)
        waitForText("Practise sql today.")

        rule.onNodeWithContentDescription("Clear the chat").performClick()
        tap("Delete")
        waitFor { progress.coach.isEmpty() }
        rule.onNodeWithText("Practise sql today.").assertDoesNotExist()
    }

    @Test
    fun `pasted code gets its notes on the lines`() {
        start(isOn = true)
        link.answers(use("submit_review", REVIEW), say("Close the file."))
        tapTab(Tab.CODE)
        rule.onNodeWithText("Review it").performScrollTo().assertIsNotEnabled()
        write(CODE)
        scrollAndTap("Review it")

        waitForText("Needs changes")
        rule.onNodeWithText("Must change").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("The file stays open").assertExists()
        rule.onNodeWithText("Nothing closes file").assertExists()
        rule.onNodeWithText("Line 2").assertExists()
        assertEquals("", model?.codeDraft)
        assertEquals("Review this code", link.asked.single().userText)
        assertTrue(CODE.lines()[1] in link.asked.single().system)
    }

    @Test
    fun `code pasted offline waits for the wallet`() {
        start()
        tapTab(Tab.CODE)
        write(CODE)
        scrollAndTap("Review it")
        waitFor { model?.place is Place.Code }

        assertEquals(CODE, progress.snippets.single().code)
        assertTrue(link.asked.isEmpty())
        rule.onNodeWithText("Review this code").assertDoesNotExist()

        connect()
        link.answers(use("submit_review", GOOD), say("Good."))
        waitForText("Review this code")
        scrollAndTap("Review this code")
        waitForText("Clear and short")
        rule.onNodeWithText("LGTM").assertExists()

        rule.onNodeWithContentDescription("Delete").performClick()
        tap("Delete")
        waitFor { progress.snippets.isEmpty() && model?.place == null }
    }

    @Test
    fun `code over the limit is refused`() {
        start()
        tapTab(Tab.CODE)
        rule.runOnUiThread { model?.writeCode("x".repeat(20_000)) }

        waitForText("Too long. The limit is 300 lines and 12000 letters.")
        rule.onNodeWithText("Review it").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `a broken answer can be asked again`() {
        start("page-offset", isOn = true)
        tap("Talk")
        write("Is it the size?")
        tap("Send")
        waitForText("Try again")

        repeat(2) { link.answers(say("Look at page one.")) }
        tap("Try again")
        waitForText("Look at page one.")

        assertEquals(2, link.asked.size)
        rule.onAllNodesWithText("Is it the size?").assertCountEquals(1)
    }

    @Test
    fun `the talk needs the wallet`() {
        start("page-offset")
        tap("Talk")

        rule.onNodeWithText("Connect TensorPass").assertIsDisplayed()
        write("hello")
        rule.onNodeWithText("Send").assertIsNotEnabled()
        rule.onNodeWithText("Give me a hint").assertDoesNotExist()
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
    fun `hints open without the wallet and cost points`() {
        start("page-offset")
        scrollAndTap("Open a hint (−20 points)")
        waitForText("This hint cost 20 points.")
        scrollAndTap("Open a hint (−20 points)")
        waitFor { state("page-offset").hints == 2 }
        rule.onNodeWithText("Open a hint", substring = true).assertDoesNotExist()

        tapLine(8)
        scrollAndTap("Check")
        waitForText("Score 60")
    }

    @Test
    fun `a hint in the talk becomes a card`() {
        start("page-offset", isOn = true)
        link.answers(use("get_hint"), say("Try it on paper."))
        tap("Talk")

        ask("Give me a hint")

        waitForText("Take five items and a page size of two.")
        waitForText("Try it on paper.")
        assertEquals(1, state("page-offset").hints)
        assertTrue("get_hint" in link.offered && "write_challenge" !in link.offered)
    }

    @Test
    fun `an approved plan change is saved`() {
        start("page-offset", isOn = true)
        val before = progress.plan
        askForPlan()

        tap("Approve")
        waitForText("The plan has changed")

        assertNotEquals(before, progress.plan)
        assertEquals("sql", checkNotNull(progress.plan).days[1].skill)
    }

    @Test
    fun `a declined plan change keeps the plan`() {
        start("page-offset", isOn = true)
        val before = progress.plan
        askForPlan()

        tap("Decline")
        waitForText("You declined. Nothing changed.")

        assertEquals(before, progress.plan)
    }

    private fun askForPlan() {
        val tomorrow = checkNotNull(progress.plan).days[1]
        val level = if (tomorrow.challengeId == "quoted-author") 2 else 1
        val change = """{"day":"${tomorrow.date}","skill":"sql","level":$level}"""
        link.answers(use("change_plan", """{"changes":[$change],"reason":"More sql"}"""))
        tap("Talk")
        write("More sql please")
        tap("Send")
        waitForText("Approve")
    }

    @Test
    fun `a design marks points and is scored when finished`() {
        val answer = "A background job sends again when the network is back"
        start("offline-comments", isOn = true)
        rule.onNodeWithText("Points found: 0 of 4").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Sending is retried when the network returns").assertDoesNotExist()
        link.answers(use("mark_point", """{"point_id":"retry","quote":"$answer"}"""), say("That point counts."))
        tap("Talk")
        write(answer)
        tap("Send")
        waitForText("That point counts.")

        tap("Brief")
        rule.onNodeWithText("Points found: 1 of 4").assertExists()
        rule.onNodeWithText("Sending is retried when the network returns").assertExists()
        scrollAndTap("Finish")
        rule.onNodeWithText("Finish with 1 of 4 points?").assertIsDisplayed()
        tap("Finish now")

        waitForText("Score 25")
        rule.onNodeWithText("the score is an estimate", substring = true).assertExists()
        rule.onNodeWithText("The comment is saved on the phone before it is sent").assertExists()
    }

    @Test
    fun `a design answer is saved without the wallet`() {
        start("offline-comments")
        tap("Talk")
        write("I save it in Room first")
        tap("Save")
        waitFor { state("offline-comments").answer == "I save it in Room first" }

        assertTrue(link.asked.isEmpty())
        rule.onNodeWithText("I save it in Room first").assertIsDisplayed()
        tap("Brief")
        rule.onNodeWithText("I save it in Room first").performScrollTo().assertIsDisplayed()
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
        waitFor { model !== killed && model?.place != null }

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
        start("page-offset", isOn = true)
        val before = progress.plan
        askForPlan()

        rule.runOnUiThread { model?.leave() }
        waitFor { model?.place == null }

        assertEquals(before, progress.plan)
    }

    @Test
    @Config(qualifiers = "w900dp-h411dp-land")
    fun `large text in landscape leaves room for the chat`() {
        RuntimeEnvironment.setFontScale(2f)
        start("page-offset", isOn = true)

        rule.onNodeWithTag("wasl_chat").assertHeightIsAtLeast(160.dp)
        rule.onNodeWithText("Send").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w900dp-h411dp-land")
    fun `the coach shows its message field in landscape`() {
        start()
        tapTab(Tab.COACH)
        waitFor { model?.coach != null }

        rule.onNodeWithText("Connect TensorPass").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        rule.onNodeWithText("Send").assertIsDisplayed()
    }

    @Test
    fun `the message field keeps its focus when the window gets short`() {
        start()
        tapTab(Tab.COACH)
        waitFor { model?.coach != null }
        rule.onNode(hasSetTextAction()).performClick().assertIsFocused()

        for (height in listOf(300.dp, 200.dp, Dp.Infinity)) {
            rule.runOnUiThread { windowHeight = height }
            rule.waitForIdle()
            rule.onNode(hasSetTextAction()).assertIsFocused()
        }
    }

    @Test
    @Config(qualifiers = "ar")
    fun `the Arabic app speaks Arabic`() {
        start("page-offset", Language.AR, isOn = true)

        rule.onNodeWithText("افحص").performScrollTo().assertIsNotEnabled()
        tap("المحادثة")
        link.answers(use("get_hint"))
        ask("عطيني تلميح")
        waitForText("خد خمس عناصر")
    }

    private companion object {
        const val CODE = "fun read(path: String): String {\n    val file = File(path).bufferedReader()\n    return file.readText()\n}"
        const val REVIEW = """{"verdict":"changes","summary":"One leak","notes":[{"quote":"val file = File(path).bufferedReader()","weight":"must","title":"The `file` stays open","why":"Nothing closes `file`"}]}"""
        const val GOOD = """{"verdict":"lgtm","summary":"Clear and short","notes":[]}"""
        const val WRITTEN = """{"title":"The last item","skill":"kotlin","level":1,"language":"kotlin","code":"fun last(items: List<Int>): Int {\n    val index = items.size\n    return items[index]\n}","problem_lines":"    val index = items.size","problem":"The index is one too far","why":"Indexes start at zero","hints":["Try a list of one item","What is the last index?"]}"""
        val SNIPPET = Snippet("code-1", CODE, LocalDate.of(2026, 12, 23))
        val OWN = OwnChallenge(
            id = "own-1",
            skill = "kotlin",
            level = 1,
            title = "The last item",
            language = "kotlin",
            code = "a\nb\nc",
            first = 1,
            last = 1,
            issue = "Wrong",
            why = "Because",
            hints = listOf("One", "Two"),
        )
    }
}
