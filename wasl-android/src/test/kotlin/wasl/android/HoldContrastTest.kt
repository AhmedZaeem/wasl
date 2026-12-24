package wasl.android

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertTrue

class HoldContrastTest {
    @Test
    fun `the hold label stays readable over its progress in both themes`() {
        for (colors in listOf(lightColorScheme(), darkColorScheme())) {
            assertTrue(labelContrast(colors) >= 4.5f, "contrast was ${labelContrast(colors)}")
        }
    }

    private fun labelContrast(colors: ColorScheme): Float {
        val fill = colors.error.copy(alpha = HOLD_FILL_ALPHA).compositeOver(colors.errorContainer)
        val lights = listOf(fill.luminance(), colors.onErrorContainer.luminance()).sorted()
        return (lights[1] + 0.05f) / (lights[0] + 0.05f)
    }
}
