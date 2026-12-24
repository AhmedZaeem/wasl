package lgtm.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF1B6B45),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEFD9),
    onPrimaryContainer = Color(0xFF00391F),
    inversePrimary = Color(0xFF7FD8A4),
    secondary = Color(0xFF4A635A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE8E2),
    onSecondaryContainer = Color(0xFF1C2B25),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE8A3),
    onTertiaryContainer = Color(0xFF3D2E00),
    background = Color(0xFFF7F9F8),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF7F9F8),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDFE4E1),
    onSurfaceVariant = Color(0xFF404944),
    surfaceTint = Color(0xFF1B6B45),
    inverseSurface = Color(0xFF2C322E),
    inverseOnSurface = Color(0xFFEEF2EF),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF707974),
    outlineVariant = Color(0xFFC0C9C3),
    surfaceBright = Color(0xFFF7F9F8),
    surfaceDim = Color(0xFFD7DCD9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F2),
    surfaceContainer = Color(0xFFEBEFEC),
    surfaceContainerHigh = Color(0xFFE5E9E7),
    surfaceContainerHighest = Color(0xFFDFE4E1),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD8A4),
    onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0B5232),
    onPrimaryContainer = Color(0xFFC3F2D4),
    inversePrimary = Color(0xFF1B6B45),
    secondary = Color(0xFFB1CCC0),
    onSecondary = Color(0xFF1C352C),
    secondaryContainer = Color(0xFF2B3833),
    onSecondaryContainer = Color(0xFFD5E3DC),
    tertiary = Color(0xFFF0C44C),
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF574200),
    onTertiaryContainer = Color(0xFFFFE08A),
    background = Color(0xFF101512),
    onBackground = Color(0xFFDFE4E0),
    surface = Color(0xFF101512),
    onSurface = Color(0xFFDFE4E0),
    surfaceVariant = Color(0xFF313633),
    onSurfaceVariant = Color(0xFFBFC9C2),
    surfaceTint = Color(0xFF7FD8A4),
    inverseSurface = Color(0xFFDFE4E0),
    inverseOnSurface = Color(0xFF2C322E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF89938D),
    outlineVariant = Color(0xFF404944),
    surfaceBright = Color(0xFF363B38),
    surfaceDim = Color(0xFF101512),
    surfaceContainerLowest = Color(0xFF0B0F0D),
    surfaceContainerLow = Color(0xFF181D1A),
    surfaceContainer = Color(0xFF1C211E),
    surfaceContainerHigh = Color(0xFF262B28),
    surfaceContainerHighest = Color(0xFF313633),
)

@Composable
internal fun LgtmTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
