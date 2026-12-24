package wasl.core

public class PagePolicy(hasSiteKey: Boolean) {
    private val providers = if (hasSiteKey) listOf(OPENROUTER, TENSORPASS) else listOf(OPENROUTER)

    public val egressHosts: Set<String> = providers.map { it.host }.toSet()

    public val contentSecurityPolicy: String = listOf(
        "default-src 'none'",
        "script-src 'self'",
        "connect-src ${providers.joinToString(" ") { "https://${it.host}" }}",
        "frame-src 'none'",
        "object-src 'none'",
        "base-uri 'none'",
        "form-action 'none'",
        "frame-ancestors 'none'",
    ).joinToString("; ")

    public fun allowsSignIn(url: String): Boolean =
        providers.any { url.startsWith("https://${it.host}${it.signInPath}?") }

    private data class Provider(val host: String, val signInPath: String)

    internal companion object {
        private val WALLET_PORTS = 47760..47769

        fun loopback(socket: String): String {
            val hosts = listOf(OPENROUTER, TENSORPASS).map { "https://${it.host}" }
            val wallet = WALLET_PORTS.map { "ws://127.0.0.1:$it" }
            return listOf(
                "default-src 'none'",
                "script-src 'self'",
                "style-src 'self'",
                "img-src 'self' data: blob:",
                "object-src 'none'",
                "base-uri 'none'",
                "form-action 'none'",
                "frame-ancestors 'none'",
                "connect-src ${(hosts + wallet + socket).joinToString(" ")}",
            ).joinToString("; ")
        }

        private val OPENROUTER = Provider("openrouter.ai", "/auth")
        private val TENSORPASS = Provider("plan.tensorpass.app", "/signin")
    }
}
