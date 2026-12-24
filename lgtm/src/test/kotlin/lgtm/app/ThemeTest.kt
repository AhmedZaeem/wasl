package lgtm.app

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

class ThemeTest {
    private fun contrast(one: Color, other: Color): Float {
        val a = one.luminance() + 0.05f
        val b = other.luminance() + 0.05f
        return max(a, b) / min(a, b)
    }

    private fun check(colors: ColorScheme) = with(colors) {
        val pairs = mapOf(
            "primary" to (onPrimary to primary),
            "primaryContainer" to (onPrimaryContainer to primaryContainer),
            "secondaryContainer" to (onSecondaryContainer to secondaryContainer),
            "tertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
            "errorContainer" to (onErrorContainer to errorContainer),
            "surface" to (onSurface to surface),
            "surfaceVariant" to (onSurfaceVariant to surfaceContainerHighest),
            "primary text" to (primary to surfaceContainerHigh),
            "error text" to (error to surfaceContainerHigh),
        )
        for ((name, pair) in pairs) {
            val found = contrast(pair.first, pair.second)
            assertTrue(found >= 4.5f, "$name is $found")
        }
    }

    @Test
    fun `text is readable in light and dark`() {
        check(LightColors)
        check(DarkColors)
    }
}
