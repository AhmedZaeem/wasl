package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PendingSignInTest {
    private var time = 0L
    private val accepted = mutableListOf<String>()
    private val ended = mutableListOf<String>()
    private val pending = PendingSignIn(PAGE, { time }, { accepted += it }, { ended += it })

    @Test
    fun `an auth tab answer is accepted once`() {
        pending.opened(inCustomTab = false)
        pending.returned("$PAGE?code=a")
        pending.returned("$PAGE?code=a")

        assertEquals(listOf("$PAGE?code=a"), accepted)
        assertEquals(listOf("sign_in_lost"), ended)
    }

    @Test
    fun `an auth tab answer without a sign in is lost`() {
        pending.returned("$PAGE?code=a")

        assertEquals(emptyList(), accepted)
        assertEquals(listOf("sign_in_lost"), ended)
    }

    @Test
    fun `an answer to another address is lost`() {
        pending.opened(inCustomTab = false)
        pending.returned("https://other.example/?code=a")

        assertEquals(emptyList(), accepted)
        assertEquals(listOf("sign_in_lost"), ended)
    }

    @Test
    fun `cancelling closes the gate`() {
        pending.opened(inCustomTab = false)
        pending.cancelled()

        assertFalse(pending.offered("$PAGE?code=a"))
        assertEquals(listOf("sign_in_cancelled"), ended)
    }

    @Test
    fun `a custom tab answer arrives as a link before the app resumes`() {
        pending.opened(inCustomTab = true)

        assertTrue(pending.offered("$PAGE?code=a"))
        pending.resumed()

        assertEquals(listOf("$PAGE?code=a"), accepted)
        assertEquals(emptyList(), ended)
    }

    @Test
    fun `coming back from a custom tab without an answer is a cancel`() {
        pending.opened(inCustomTab = true)
        assertFalse(pending.offered("$PAGE?other=a"))
        pending.resumed()
        pending.resumed()

        assertEquals(emptyList(), accepted)
        assertEquals(listOf("sign_in_cancelled"), ended)
    }

    @Test
    fun `resuming says nothing while an auth tab is open`() {
        pending.opened(inCustomTab = false)
        pending.resumed()

        assertEquals(emptyList(), ended)
    }

    @Test
    fun `an answer after ten minutes is lost`() {
        pending.opened(inCustomTab = false)
        time = 10 * 60_000L
        pending.returned("$PAGE?code=a")

        assertEquals(listOf("sign_in_lost"), ended)
    }
}
