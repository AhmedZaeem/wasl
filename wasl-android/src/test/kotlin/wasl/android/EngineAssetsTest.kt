package wasl.android

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import kotlin.test.Test
import kotlin.test.assertContains
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineAssetsTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets

    @Test
    fun `the built web engine is packaged under wasl`() {
        assertContains(assets.list("wasl").orEmpty().toList(), "engine.js")
        assertContains(assets.open("wasl/index.html").reader().readText(), "engine.js")
    }
}
