package lgtm.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import lgtm.core.bugs.broken.Pager as BrokenPager
import lgtm.core.bugs.broken.retry as brokenRetry
import lgtm.core.bugs.fixed.Pager as FixedPager
import lgtm.core.bugs.fixed.retry as fixedRetry

class ChallengePackTest {
    private val pack = ChallengePack.builtIn()

    @Test
    fun every_issue_line_exists() {
        for (challenge in pack.challenges.filter { it.kind != ChallengeKind.DESIGN }) {
            val issue = checkNotNull(challenge.issue, { challenge.id })
            assertTrue(issue.lines.first >= 1 && issue.lines.last <= challenge.lines.size, challenge.id)
            assertTrue(issue.lines.count() in 1..Grader.MAX_PICKED, challenge.id)
            assertEquals(Hints.MAX, issue.hints.size, challenge.id)
        }
    }

    @Test
    fun ids_are_unique() {
        assertEquals(pack.challenges.size, pack.challenges.map { it.id }.toSet().size)
        assertFailsWith<IllegalArgumentException> { ChallengePack(pack.challenges + pack.challenges.first()) }
    }

    @Test
    fun the_design_brief_is_translated() {
        val arabic = ChallengePack.builtIn(Language.AR).find("offline-comments").code

        assertTrue(arabic.lines().all { line -> line.any { it in '\u0600'..'\u06FF' } }, arabic)
    }

    @Test
    fun no_links_in_code() {
        pack.challenges.forEach { assertFalse("://" in it.code, it.id) }
    }

    @Test
    fun has_each_kind_and_a_rubric_for_design() {
        assertEquals(ChallengeKind.entries.toSet(), pack.challenges.map { it.kind }.toSet())
        for (challenge in pack.challenges.filter { it.kind == ChallengeKind.DESIGN }) {
            assertTrue(challenge.rubric.size >= 3, challenge.id)
            assertEquals(null, challenge.issue)
        }
    }

    @Test
    fun the_code_that_was_tested_is_the_code_that_is_shown() {
        val sources = mapOf("page-offset" to "Pager.kt", "cancel-swallowed" to "Retry.kt")
        for ((id, file) in sources) {
            val source = File("src/test/kotlin/lgtm/core/bugs/broken/$file").readText()
            assertEquals(source.substringAfter("\n\n").trim(), pack.find(id).code, id)
        }
    }

    @Test
    fun every_bug_fails_then_passes() {
        val items = (1..5).toList()

        assertEquals(listOf("page-offset"), pack.challenges.filter { it.kind == ChallengeKind.BUG }.map { it.id })
        assertEquals(listOf(3, 4, 5), BrokenPager(items, 2).all())
        assertEquals(items, FixedPager(items, 2).all())
    }

    @Test
    fun the_retry_challenge_really_hides_cancellation() = runTest {
        var brokenReturned = false
        var fixedReturned = false
        val broken = launch(start = CoroutineStart.UNDISPATCHED) {
            brokenRetry(3) { awaitCancellation() }
            brokenReturned = true
        }
        val fixed = launch(start = CoroutineStart.UNDISPATCHED) {
            fixedRetry(3) { awaitCancellation() }
            fixedReturned = true
        }

        broken.cancelAndJoin()
        fixed.cancelAndJoin()

        assertTrue(brokenReturned)
        assertFalse(fixedReturned)
    }
}
