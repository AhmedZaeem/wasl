package wasl.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class GrantStoreTest {
    private var clock = 0L
    private val grants = GrantStore(now = { clock })

    private val call = ToolCall(
        turnId = TurnId("t1"),
        callId = "c1",
        name = "commit",
        args = buildJsonObject {
            put("cash", 10)
            put("kind", "invest")
        },
    )

    @Test
    fun grant_works_once() {
        grants.mint(call)

        assertTrue(grants.consume(call))
        assertFalse(grants.consume(call))
    }

    @Test
    fun grant_expires_after_60s() {
        grants.mint(call)
        clock = 60_000

        assertFalse(grants.consume(call))
    }

    @Test
    fun grant_is_valid_just_before_60s() {
        grants.mint(call)
        clock = 59_999

        assertTrue(grants.consume(call))
    }

    @Test
    fun grant_rejects_changed_args() {
        grants.mint(call)

        assertFalse(grants.consume(call.copy(args = buildJsonObject { put("cash", 10_000); put("kind", "invest") })))
    }

    @Test
    fun grant_rejects_another_tool_call_or_turn() {
        grants.mint(call)

        assertFalse(grants.consume(call.copy(name = "other")))
        assertFalse(grants.consume(call.copy(callId = "c2")))
        assertFalse(grants.consume(call.copy(turnId = TurnId("t2"))))
    }

    @Test
    fun args_key_order_does_not_matter() {
        grants.mint(call)

        assertTrue(grants.consume(call.copy(args = buildJsonObject { put("kind", "invest"); put("cash", 10) })))
    }

    @Test
    fun revoked_turn_loses_its_grants() {
        val other = call.copy(turnId = TurnId("t2"))
        grants.mint(call)
        grants.mint(other)

        grants.revoke(TurnId("t1"))

        assertFalse(grants.consume(call))
        assertTrue(grants.consume(other))
    }
}
