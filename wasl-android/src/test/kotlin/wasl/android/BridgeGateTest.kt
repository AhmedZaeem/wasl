package wasl.android

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.WebMessageCompat
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import wasl.core.Decoded
import wasl.core.RejectReason

@RunWith(AndroidJUnit4::class)
class BridgeGateTest {
    private val view = WebView(ApplicationProvider.getApplicationContext<Context>())
    private val reply = FakeReply()
    private val received = mutableListOf<String>()
    private val rejected = mutableListOf<Decoded.Rejected>()
    private val gate = BridgeGate(ORIGIN, { text, _ -> received += text }, { rejected += it })

    private fun send(message: WebMessageCompat, origin: String = ORIGIN, mainFrame: Boolean = true) =
        gate.onPostMessage(view, message, Uri.parse(origin), mainFrame, reply)

    @Test
    fun `text from the main frame of the origin passes`() {
        send(WebMessageCompat("hello"))

        assertEquals(listOf("hello"), received)
        assertEquals(emptyList(), rejected)
    }

    @Test
    fun `another origin is rejected`() {
        for (origin in listOf("https://other.example", "http://wasl.example", "https://wasl.example:8443", "null")) {
            send(WebMessageCompat("é"), origin = origin)
        }

        assertEquals(emptyList(), received)
        assertEquals(List(4) { Decoded.Rejected(RejectReason.WRONG_ORIGIN, null, 2) }, rejected)
    }

    @Test
    fun `a frame inside the page is rejected`() {
        send(WebMessageCompat("hi"), mainFrame = false)

        assertEquals(emptyList(), received)
        assertEquals(listOf(Decoded.Rejected(RejectReason.NOT_MAIN_FRAME, null, 2)), rejected)
    }

    @Test
    fun `bytes are rejected`() {
        send(WebMessageCompat(byteArrayOf(1, 2, 3)))

        assertEquals(emptyList(), received)
        assertEquals(listOf(Decoded.Rejected(RejectReason.NOT_JSON, null, 3)), rejected)
    }
}
