package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import wasl.core.ChatMessage

class TopicTest {
    private val review = challenge("a")
    private val store = MemoryProgressStore()
    private val desk = ReviewDesk(ChallengePack(listOf(review, DESIGN)), store) { TODAY }
    private val snippets = SnippetDesk(store, { TODAY }) { "code-1" }
    private val coach = CoachTopic(desk, store, Language.EN) { TODAY }

    private fun topicOf(challenge: Challenge, language: Language = Language.EN) =
        ChallengeTopic(challenge, desk, store, language)

    @Test
    fun a_new_challenge_can_be_written_only_after_this_one_is_over() = runTest {
        assertFalse("write_challenge" in topicOf(review).tools().map { it.spec.name })

        desk.pick(review, 2..2, "the catch")

        assertTrue("write_challenge" in topicOf(review).tools().map { it.spec.name })
        assertTrue("write_challenge" in topicOf(review).instructions(store.read()))
    }

    @Test
    fun the_offers_follow_the_challenge() = runTest {
        fun offers() = topicOf(review).offers(store.progress.value)
        assertTrue("Give me a hint" in offers())
        assertFalse("Explain the answer" in offers())

        repeat(2) { desk.openHint(review) }
        repeat(2) { desk.pick(review, 9..9, "") }
        assertFalse("Give me a hint" in offers())
        assertTrue("Explain the answer" in offers())

        desk.pick(review, 2..2, "the catch")
        assertTrue("Was my reasoning right?" in offers())
    }

    @Test
    fun the_coach_knows_the_levels_and_the_plan_but_no_answers() = runTest {
        store.update { it.copy(own = listOf(OWN)) }
        desk.plan()
        desk.pick(review, 2..2, "the catch")

        val text = coach.instructions(store.read())

        assertTrue("kotlin 100" in text)
        assertTrue("python not tried" in text)
        assertTrue("- 2026-12-23: \"a\" (kotlin), score 100" in text)
        assertTrue("Days in a row: 1." in text)
        assertFalse("The title of the issue" in text)
        assertFalse(OWN.issue in text)
        assertEquals(listOf("change_plan", "write_challenge"), coach.tools().map { it.spec.name })
    }

    @Test
    fun the_coach_knows_which_challenges_still_exist() = runTest {
        store.update { it.copy(own = listOf(OWN)) }
        assertTrue("- \"${OWN.title}\" (${OWN.skill}, level ${OWN.level})" in coach.instructions(store.read()))

        desk.remove(desk.pack.find(OWN.id))

        val text = coach.instructions(store.read())
        assertFalse(OWN.title in text)
        assertTrue("- \"a\" (kotlin, level ${review.level})" in text)
        assertTrue("A challenge that is not in this list was deleted" in text)
    }

    @Test
    fun the_coach_keeps_its_own_talk() {
        val talk = listOf(ChatMessage.User("hi"))

        val progress = coach.remember(Progress(), talk)

        assertEquals(talk, coach.messages(progress))
        assertTrue(progress.reviews.isEmpty())
    }

    @Test
    fun a_review_talk_has_the_code_and_the_last_review() = runTest {
        val snippet = snippets.add("val a = 1\nval b = a / 0")
        val topic = SnippetTopic(snippet, snippets, desk, store, Language.AR)
        assertEquals(listOf("راجع هالكود"), topic.offers(store.read()))

        snippets.judge("code-1", Verdict(false, "Fails", listOf(Note(2, 2, Weight.MUST, "Divides by zero", "x"))))

        val text = topic.instructions(store.read())
        assertTrue("2: val b = a / 0" in text)
        assertTrue("- lines 2 to 2, must: \"Divides by zero\"" in text)
        assertTrue("حوّل هالغلط لتحدي" in topic.offers(store.read()))
    }

    @Test
    fun a_talk_about_removed_code_is_not_kept() = runTest {
        val snippet = snippets.add("val a = 1")
        snippets.remove(snippet.id)

        val after = SnippetTopic(snippet, snippets, desk, store, Language.EN)
            .remember(store.read(), listOf(ChatMessage.User("hi")))

        assertEquals(Progress(), after)
    }

    @Test
    fun a_written_challenge_admits_it_can_be_wrong() {
        assertTrue("its answer can be wrong" in topicOf(OWN.toChallenge()).instructions(Progress()))
        assertFalse("its answer can be wrong" in topicOf(review).instructions(Progress()))
    }
}
