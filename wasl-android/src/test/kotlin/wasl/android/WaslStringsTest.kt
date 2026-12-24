package wasl.android

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WaslStringsTest {
    private val codes = listOf(
        "account_signed_out", "account_no_credit", "account_limit", "provider_down", "provider_unreachable",
        "model_unavailable", "answer_interrupted", "guard_stopped", "site_not_connected", "conversation_too_long",
        "stream_gap", "engine_timeout", "renderer_gone", "webview_outdated", "sign_in_cancelled", "sign_in_lost",
        "sign_in_failed", "browser_missing", "sheet_not_partial", "site_not_linked", "channel_lost", "page_failed",
        "tab_closed", "page_silent", "engine_restarted",
    )

    private fun textOf(code: String, language: String): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(context.resources.configuration).apply { setLocale(Locale.of(language)) }
        return context.createConfigurationContext(configuration).getString(WaslStrings.failure(code))
    }

    @Test
    fun `each known code has its own message in both languages`() {
        for (language in listOf("en", "ar")) {
            val messages = codes.map { textOf(it, language) }

            assertEquals(codes.size, messages.toSet().size)
            assertTrue(messages.none { it == textOf("anything", language) })
        }
        for (code in codes) assertNotEquals(textOf(code, "en"), textOf(code, "ar"), code)
    }

    @Test
    fun `an unknown code gets the general message`() {
        assertEquals(R.string.wasl_failure_other, WaslStrings.failure("<b>pay here</b>"))
        assertEquals(R.string.wasl_failure_other, WaslStrings.failure(""))
    }
}
