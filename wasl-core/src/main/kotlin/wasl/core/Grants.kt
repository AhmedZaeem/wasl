package wasl.core

public class GrantStore(
    private val now: () -> Long,
    private val ttlMs: Long = 60_000,
) {
    private val expiries = HashMap<ToolCall, Long>()

    @Synchronized
    public fun mint(call: ToolCall) {
        val time = now()
        expiries.values.removeAll { it <= time }
        expiries[call] = time + ttlMs
    }

    @Synchronized
    public fun consume(call: ToolCall): Boolean {
        val expiry = expiries.remove(call) ?: return false
        return now() < expiry
    }

    @Synchronized
    public fun revoke(turnId: TurnId) {
        expiries.keys.removeAll { it.turnId == turnId }
    }
}
