package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GraderTest {
    private val challenge = challenge("a", lines = 5..7)

    @Test
    fun overlap_is_correct() {
        assertTrue(Grader.check(challenge, 7..9))
        assertTrue(Grader.check(challenge, 5..5))
        assertTrue(Grader.check(challenge, 3..7))
    }

    @Test
    fun a_miss_is_wrong() {
        assertFalse(Grader.check(challenge, 1..4))
        assertFalse(Grader.check(challenge, 8..8))
    }

    @Test
    fun selecting_whole_file_is_wrong() {
        assertFalse(Grader.check(challenge, 1..10))
        assertFalse(Grader.check(challenge, 4..9))
    }

    @Test
    fun two_hints_one_wrong_is_50() {
        assertEquals(50, Grader.score(wrong = 1, hints = 2, revealed = false))
    }

    @Test
    fun revealed_is_zero() {
        assertEquals(0, Grader.score(wrong = 0, hints = 0, revealed = true))
    }

    @Test
    fun score_never_below_20_when_solved() {
        assertEquals(20, Grader.score(wrong = 30, hints = 2, revealed = false))
    }
}
