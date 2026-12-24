package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CallbackGateTest {
    private var clock = 0L
    private val callback = "https://wasl.example/assets/wasl/index.html"
    private val gate = CallbackGate(callback) { clock }

    @Test
    fun accepts_the_answer_of_a_pending_sign_in() {
        gate.begin()

        assertEquals("$callback?code=abc&state=xyz", gate.accept("$callback?code=abc&state=xyz"))
    }

    @Test
    fun accepts_a_refusal() {
        gate.begin()
        val uri = "$callback?error=access_denied&error_description=No%20thanks&iss=https%3A%2F%2Fopenrouter.ai"

        assertEquals(uri, gate.accept(uri))
    }

    @Test
    fun callback_without_pending_rejected() {
        assertNull(gate.accept("$callback?code=abc"))
    }

    @Test
    fun callback_works_once() {
        gate.begin()
        gate.accept("$callback?code=abc")

        assertNull(gate.accept("$callback?code=abc"))
    }

    @Test
    fun callback_after_10_minutes_rejected() {
        gate.begin()
        clock = 600_000

        assertNull(gate.accept("$callback?code=abc"))
    }

    @Test
    fun cancelled_sign_in_takes_no_callback() {
        gate.begin()
        gate.cancel()

        assertNull(gate.accept("$callback?code=abc"))
    }

    @Test
    fun lookalike_host_rejected() {
        gate.begin()
        val lookalikes = listOf(
            "https://wasl.example.evil.com/assets/wasl/index.html?code=a",
            "https://wasl.example@evil.com/assets/wasl/index.html?code=a",
            "https://evilwasl.example/assets/wasl/index.html?code=a",
            "https://WASL.example/assets/wasl/index.html?code=a",
            "https://wasl.example:8443/assets/wasl/index.html?code=a",
            "http://wasl.example/assets/wasl/index.html?code=a",
            "https://wasl.example/assets/wasl/index.html/?code=a",
            "https://wasl.example/assets/wasl/../wasl/index.html?code=a",
            "javascript:alert(1)//$callback?code=a",
        )

        for (uri in lookalikes) assertNull(gate.accept(uri), uri)
    }

    @Test
    fun unknown_param_rejected() {
        gate.begin()

        assertNull(gate.accept("$callback?code=abc&next=https://evil.com"))
        assertNull(gate.accept("$callback?code=abc&c%6Fde=evil"))
    }

    @Test
    fun repeated_param_rejected() {
        gate.begin()

        assertNull(gate.accept("$callback?code=abc&code=evil"))
    }

    @Test
    fun value_of_2_kb_rejected() {
        gate.begin()

        assertNull(gate.accept("$callback?code=${"a".repeat(2048)}"))
    }

    @Test
    fun malformed_queries_rejected() {
        gate.begin()
        val queries = listOf("", "code", "code=", "state=xyz", "code=a&", "code=a#x", "code=a b", "code=ع", "code=%zz", "code=%a")

        for (query in queries) assertNull(gate.accept("$callback?$query"), query)
        assertNull(gate.accept(callback))
    }

    @Test
    fun rejected_callback_does_not_end_the_sign_in() {
        gate.begin()
        gate.accept("https://evil.com?code=evil")

        assertEquals("$callback?code=abc", gate.accept("$callback?code=abc"))
    }
}
