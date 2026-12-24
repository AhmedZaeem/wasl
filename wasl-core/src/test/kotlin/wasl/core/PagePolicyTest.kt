package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PagePolicyTest {
    private val openRouterOnly = PagePolicy(hasSiteKey = false)
    private val withPlan = PagePolicy(hasSiteKey = true)

    @Test
    fun policy_without_site_key_reaches_openrouter_only() {
        assertEquals(
            "default-src 'none'; script-src 'self'; connect-src https://openrouter.ai; frame-src 'none'; " +
                "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
            openRouterOnly.contentSecurityPolicy,
        )
        assertEquals(setOf("openrouter.ai"), openRouterOnly.egressHosts)
    }

    @Test
    fun site_key_adds_the_plan_gateway() {
        assertTrue("connect-src https://openrouter.ai https://plan.tensorpass.app;" in withPlan.contentSecurityPolicy)
        assertEquals(setOf("openrouter.ai", "plan.tensorpass.app"), withPlan.egressHosts)
    }

    @Test
    fun listed_auth_urls_are_allowed() {
        assertTrue(openRouterOnly.allowsSignIn("https://openrouter.ai/auth?callback_url=x&state=y"))
        assertTrue(withPlan.allowsSignIn("https://plan.tensorpass.app/signin?client_id=x"))
    }

    @Test
    fun unlisted_auth_url_rejected() {
        val urls = listOf(
            "https://plan.tensorpass.app/signin?client_id=x",
            "https://openrouter.ai/auth",
            "https://openrouter.ai/authorize?x=1",
            "https://openrouter.ai/other?x=1",
            "https://openrouter.ai.evil.com/auth?x=1",
            "https://openrouter.ai@evil.com/auth?x=1",
            "http://openrouter.ai/auth?x=1",
            "intent://openrouter.ai/auth?x=1",
        )

        for (url in urls) assertFalse(openRouterOnly.allowsSignIn(url), url)
    }
}
