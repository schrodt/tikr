package app.tikr.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import android.os.Build
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.data.ThemeMode

/** Markenfarben (siehe docs/brand). */
object Brand {
    val Ink = Color(0xFF141414)
    val Green = Color(0xFF5FFF00)
    val Paper = Color(0xFFFFFFFF)

    /** Dunkleres Grün für Grafiken auf hellem Grund; #5FFF00 hat auf Weiß zu wenig Kontrast. */
    val GreenOnLight = Color(0xFF2E8A00)
}

/** Ob gerade das dunkle Design aktiv ist (nach Einstellung, nicht nur nach System). */
val LocalDarkTheme = staticCompositionLocalOf { false }

// Grün nur als Akzent: auf hellem Grund nie als Text- oder Flächenfarbe mit weißer Schrift.
private val LightColors = lightColorScheme(
    primary = Brand.Ink,
    onPrimary = Brand.Paper,
    primaryContainer = Color(0xFFE4FFD1),
    onPrimaryContainer = Brand.Ink,
    inversePrimary = Brand.Green,
    secondary = Color(0xFF4A4A4A),
    onSecondary = Brand.Paper,
    secondaryContainer = Color(0xFFE4FFD1),
    onSecondaryContainer = Brand.Ink,
    tertiary = Color(0xFF9A5B00),
    onTertiary = Brand.Paper,
    tertiaryContainer = Color(0xFFFFE6C2),
    onTertiaryContainer = Color(0xFF2E1A00),
    background = Color(0xFFFAFAFA),
    onBackground = Brand.Ink,
    surface = Color(0xFFFAFAFA),
    onSurface = Brand.Ink,
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF4A4A4A),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFFFAFAFA),
    surfaceDim = Color(0xFFDADADA),
    surfaceContainerLowest = Brand.Paper,
    surfaceContainerLow = Color(0xFFF4F4F4),
    surfaceContainer = Color(0xFFEEEEEE),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE2E2E2),
    inverseSurface = Color(0xFF2A2A2A),
    inverseOnSurface = Color(0xFFF2F2F2),
    outline = Color(0xFF757575),
    outlineVariant = Color(0xFFC9C9C9),
)

private val DarkColors = darkColorScheme(
    primary = Brand.Green,
    onPrimary = Brand.Ink,
    primaryContainer = Color(0xFF1F3A0A),
    onPrimaryContainer = Color(0xFFD4FFB8),
    inversePrimary = Brand.GreenOnLight,
    secondary = Color(0xFFC4C4C4),
    onSecondary = Brand.Ink,
    secondaryContainer = Color(0xFF26331C),
    onSecondaryContainer = Color(0xFFE4FFD1),
    tertiary = Color(0xFFFFB95C),
    onTertiary = Color(0xFF2E1A00),
    tertiaryContainer = Color(0xFF4A3000),
    onTertiaryContainer = Color(0xFFFFE6C2),
    background = Color(0xFF0E0E0E),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF0E0E0E),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2E2E2E),
    onSurfaceVariant = Color(0xFFC4C4C4),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFF333333),
    surfaceDim = Color(0xFF0E0E0E),
    surfaceContainerLowest = Color(0xFF080808),
    surfaceContainerLow = Brand.Ink,
    surfaceContainer = Color(0xFF1B1B1B),
    surfaceContainerHigh = Color(0xFF242424),
    surfaceContainerHighest = Color(0xFF2E2E2E),
    inverseSurface = Color(0xFFF2F2F2),
    inverseOnSurface = Brand.Ink,
    outline = Color(0xFF8E8E8E),
    outlineVariant = Color(0xFF3A3A3A),
)

@Composable
fun TikrTheme(content: @Composable () -> Unit) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        val context = LocalContext.current
        val scheme = when {
            settings.dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> DarkColors
            else -> LightColors
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
