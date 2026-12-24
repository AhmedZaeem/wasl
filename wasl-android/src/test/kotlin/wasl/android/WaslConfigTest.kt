package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WaslConfigTest {
    @Test
    fun `the callback is the page address on the origin`() {
        assertEquals("https://wasl.example/assets/wasl/index.html", testConfig().callback)
    }

    @Test
    fun `an origin that is not a plain https host is refused`() {
        val refused = listOf(
            "http://wasl.example",
            "https://wasl.example/",
            "https://wasl.example:8443",
            "https://user@wasl.example",
            "https://*.wasl.example",
            "https://Wasl.example",
            "*",
            "",
        )
        for (origin in refused) {
            assertFailsWith<IllegalArgumentException>(origin) { WaslConfig(origin, model = "m") }
        }
    }

    @Test
    fun `a page path that is not a plain absolute path is refused`() {
        for (path in listOf("index.html", "/a/../index.html", "/a?b", "/a#b", "/a/", "//a", "/a%2fb")) {
            assertFailsWith<IllegalArgumentException>(path) {
                WaslConfig("https://wasl.example", pagePath = path, model = "m")
            }
        }
    }
}
