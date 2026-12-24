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

    private companion object {
        val OPENROUTER = Provider("openrouter.ai", "/auth")
        val TENSORPASS = Provider("plan.tensorpass.app", "/signin")
    }
}
