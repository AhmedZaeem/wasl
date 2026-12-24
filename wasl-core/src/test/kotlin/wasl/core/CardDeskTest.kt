@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class CardDeskTest {
    private val desk = CardDesk()
    private val card = ApprovalCard("Write", emptyList())

    @Test
    fun approving_the_open_card_resumes_the_question() = runTest {
        val answer = async { desk.ask(callOf("write_note"), card) }
        runCurrent()

        desk.answer(assertNotNull(desk.open.value), approved = true)

        assertTrue(answer.await())
        assertNull(desk.open.value)
    }

    @Test
    fun card_hidden_counts_as_declined() = runTest {
        val answer = async { desk.ask(callOf("write_note"), card) }
        runCurrent()

        desk.dismiss()

        assertFalse(answer.await())
        assertNull(desk.open.value)
    }

    @Test
    fun unanswered_card_is_declined_after_10_minutes() = runTest {
        val answer = async { desk.ask(callOf("write_note"), card) }
        advanceTimeBy(600_001)

        assertFalse(answer.await())
        assertNull(desk.open.value)
    }

    @Test
    fun second_tap_does_not_answer_the_next_card() = runTest {
        val first = async { desk.ask(callOf("write_note", callId = "c1"), card) }
        val second = async { desk.ask(callOf("write_note", callId = "c2"), card) }
        runCurrent()
        val shown = assertNotNull(desk.open.value)

        desk.answer(shown, approved = true)
        runCurrent()
        desk.answer(shown, approved = true)
        runCurrent()

        assertTrue(first.await())
        assertFalse(second.isCompleted)
        assertEquals("c2", desk.open.value?.call?.callId)
        desk.dismiss()
    }

    @Test
    fun cancelled_question_closes_its_card() = runTest {
        val answer = async { desk.ask(callOf("write_note"), card) }
        runCurrent()

        answer.cancel()
        runCurrent()

        assertNull(desk.open.value)
    }
}
