package wasl.android

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.runner.RunWith
import wasl.core.PagePolicy

@RunWith(AndroidJUnit4::class)
class EgressGateTest {
    private val gate = EgressGate(PagePolicy(hasSiteKey = false).egressHosts + "wasl.example")

    @Test
    fun `allowed hosts pass over https`() {
        assertNull(gate.refusalOf(Uri.parse("https://openrouter.ai/api/v1/chat/completions")))
        assertNull(gate.refusalOf(Uri.parse("https://openrouter.ai:443/api")))
        assertNull(gate.refusalOf(Uri.parse(PAGE)))
    }

    @Test
    fun `everything else is an empty 403`() {
        val refused = listOf(
            "https://example.com/",
            "https://plan.tensorpass.app/api",
            "https://openrouter.ai.example.com/",
            "https://sub.openrouter.ai/",
            "https://openrouter.ai@example.com/",
            "https://openrouter.ai:8443/",
            "http://openrouter.ai/",
            "file:///etc/hosts",
            "content://settings/system",
            "data:text/html,hi",
        )
        for (address in refused) {
            val response = assertNotNull(gate.refusalOf(Uri.parse(address)), address)
            assertEquals(403, response.statusCode, address)
            assertEquals(0, response.data.readBytes().size, address)
        }
    }
}
