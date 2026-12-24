package wasl.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalPagesTest {
    private val pages = LocalPages(ApplicationProvider.getApplicationContext<Context>().assets)

    @Test
    fun `the page and its script come from the bundle`() {
        val page = checkNotNull(pages("/index.html"))
        assertEquals("text/html; charset=utf-8", page.type)
        assertTrue("/static/local.js" in page.body.decodeToString())
        assertEquals("text/javascript", pages("/static/local.js")?.type)
        assertEquals("text/css", pages("/static/local.css")?.type)
    }

    @Test
    fun `other files are not served`() {
        for (path in listOf("/engine.js", "/../wasl/engine.js", "/static/../../wasl/engine.js", "/static", "", "//x")) {
            assertNull(pages(path), path)
        }
    }
}
