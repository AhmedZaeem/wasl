package wasl.android

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class ManifestTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun excludedIn(id: Int): Map<String, Set<String>> {
        val found = mutableMapOf<String, Set<String>>()
        var section = ""
        val xml: XmlResourceParser = context.resources.getXml(id)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            if (xml.name == "exclude") {
                val entry = "${xml.getAttributeValue(null, "domain")}:${xml.getAttributeValue(null, "path")}"
                found[section] = found[section].orEmpty() + entry
            } else {
                section = xml.name
            }
        }
        return found
    }

    @Test
    fun `cleartext traffic is off`() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }

    @Test
    fun `the library leaves the backup rules to the app`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertEquals(false, "android:dataExtractionRules" in manifest || "android:fullBackupContent" in manifest)
    }

    @Test
    fun `backups leave out the page storage and the databases`() {
        val secret = setOf("root:app_webview", "database:.")

        assertEquals(
            mapOf("cloud-backup" to secret, "device-transfer" to secret),
            excludedIn(R.xml.wasl_data_extraction_rules),
        )
        assertEquals(mapOf("full-backup-content" to secret), excludedIn(R.xml.wasl_backup_rules))
    }
}
