package wasl.android

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import wasl.core.Wasl
import wasl.core.WaslConnection

@RunWith(AndroidJUnit4::class)
class WalletLinkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a wallet chat attaches to an activity that already runs`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val wasl = Wasl.wallet(activity) { }

                wasl.attach(activity)
                wasl.attach(activity)

                assertEquals(WaslConnection.Unavailable, wasl.connection.value)
                wasl.close()
            }
        }
    }

    @Test
    fun `saved chats stay out of backups and their names are plain`() {
        val file = chatFile(context, "trips")

        assertTrue(file.startsWith(context.noBackupFilesDir))
        assertEquals("trips.json", file.name)
        for (name in listOf("", "../a", "a/b", "a b")) {
            assertFailsWith<IllegalArgumentException>(name) { chatFile(context, name) }
        }
    }
}
