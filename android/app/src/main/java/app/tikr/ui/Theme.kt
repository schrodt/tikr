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
import app.tikr.data.ColorVision
import app.tikr.data.ThemeMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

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

/**
 * Farben mit Bedeutung: „positiv“ (Soll erreicht, Plus-Saldo, OK) und „negativ“ steckt in
 * [ColorScheme.error], die Pause in [ColorScheme.tertiary]. Bei Farbsehschwächen werden diese drei
 * ausgetauscht; Symbole (✓, ▲/▼, Pause) tragen die Bedeutung zusätzlich.
 */
data class StatusColors(val positive: Color, val positiveContainer: Color, val onPositiveContainer: Color)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Brand.GreenOnLight, Color(0xFFE4FFD1), Brand.Ink)
}

/** Hoher Kontrast aktiv: Karten bekommen Rahmen ([hcBorder]). */
val LocalHighContrast = staticCompositionLocalOf { false }

/** Rahmen um Karten bei hohem Kontrast, sonst nichts. */
@Composable
fun Modifier.hcBorder(shape: Shape): Modifier =
    if (LocalHighContrast.current) this.border(2.dp, MaterialTheme.colorScheme.outline, shape) else this

/** Rahmen für Flächen mit `border`-Parameter bei hohem Kontrast. */
@Composable
fun hcBorderStroke(): BorderStroke? =
    if (LocalHighContrast.current) BorderStroke(2.dp, MaterialTheme.colorScheme.outline) else null

/** Austauschfarben für eine Farbsehschwäche. */
private data class VisionColors(
    val positive: Color, val positiveContainer: Color, val onPositiveContainer: Color,
    val error: Color, val errorContainer: Color, val onErrorContainer: Color,
    val pause: Color, val pauseContainer: Color, val onPauseContainer: Color,
)

// Rot-Grün-sicher nach Okabe-Ito: Blau statt Grün, Zinnober statt Rot, Rotviolett für die Pause.
private val RedGreenLight = VisionColors(
    Color(0xFF0068A3), Color(0xFFD3E8F7), Color(0xFF001E33),
    Color(0xFFB34700), Color(0xFFFFDCC8), Color(0xFF3A1400),
    Color(0xFF8E3B72), Color(0xFFF8D8EC), Color(0xFF35102B),
)
private val RedGreenDark = VisionColors(
    Color(0xFF56B4E9), Color(0xFF00344F), Color(0xFFD3E8F7),
    Color(0xFFFF9A5C), Color(0xFF5A2600), Color(0xFFFFDCC8),
    Color(0xFFE69AC8), Color(0xFF4F1F3E), Color(0xFFF8D8EC),
)
// Blau-Gelb-sicher: Türkis statt Grün, Magenta statt Rot, Grau für die Pause.
private val BlueYellowLight = VisionColors(
    Color(0xFF00737C), Color(0xFFC9EEF0), Color(0xFF002023),
    Color(0xFFC2185B), Color(0xFFFFD9E4), Color(0xFF3E0019),
    Color(0xFF5E5E5E), Color(0xFFE0E0E0), Color(0xFF1B1B1B),
)
private val BlueYellowDark = VisionColors(
    Color(0xFF4DD0E1), Color(0xFF00363D), Color(0xFFC9EEF0),
    Color(0xFFFF80AB), Color(0xFF5C0A2E), Color(0xFFFFD9E4),
    Color(0xFFBDBDBD), Color(0xFF424242), Color(0xFFF2F2F2),
)

private fun visionColors(v: ColorVision, dark: Boolean): VisionColors? = when (v) {
    ColorVision.STANDARD -> null
    ColorVision.RED_GREEN -> if (dark) RedGreenDark else RedGreenLight
    ColorVision.BLUE_YELLOW -> if (dark) BlueYellowDark else BlueYellowLight
}

/** Hoher Kontrast: reines Weiß/Schwarz, Schrift ohne Grautöne, kräftige Umrisse. */
private fun ColorScheme.highContrast(dark: Boolean): ColorScheme {
    val bg = if (dark) Color.Black else Color.White
    val fg = if (dark) Color.White else Color.Black
    return copy(
        background = bg, onBackground = fg, surface = bg, onSurface = fg,
        // Spur von Ring und Balken muss sichtbar bleiben.
        surfaceVariant = if (dark) Color(0xFF3A3A3A) else Color(0xFFCCCCCC), onSurfaceVariant = fg,
        surfaceBright = bg, surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = bg, surfaceContainer = bg,
        surfaceContainerHigh = bg, surfaceContainerHighest = bg,
        outline = fg, outlineVariant = fg,
        secondaryContainer = fg, onSecondaryContainer = bg,
        primaryContainer = if (dark) Color(0xFF2A2A2A) else Color(0xFFE0E0E0), onPrimaryContainer = fg,
    )
}

/** Farben für Werte mit Bedeutung, passend zu Design, Farbsehschwäche und Kontrast. */
fun statusColors(scheme: ColorScheme, dark: Boolean, vision: ColorVision, highContrast: Boolean): StatusColors {
    visionColors(vision, dark)?.let { v -> return StatusColors(v.positive, v.positiveContainer, v.onPositiveContainer) }
    val pos = when {
        highContrast -> if (dark) Brand.Green else Color(0xFF1B5E00)
        dark -> Brand.Green
        else -> Brand.GreenOnLight
    }
    // Auch bei hohem Kontrast grün hinterlegt, wie in den Farbsehen-Varianten; Text in voller Schriftfarbe.
    return StatusColors(pos, Color(if (dark) 0xFF1F3A0A else 0xFFE4FFD1), scheme.onSurface)
}

/** Baut das Farbschema aus Grundschema, Farbsehschwäche und Kontrast. */
fun adjustScheme(base: ColorScheme, dark: Boolean, vision: ColorVision, highContrast: Boolean): ColorScheme {
    var s = base
    visionColors(vision, dark)?.let { v ->
        s = s.copy(
            error = v.error, errorContainer = v.errorContainer, onErrorContainer = v.onErrorContainer,
            tertiary = v.pause, tertiaryContainer = v.pauseContainer, onTertiaryContainer = v.onPauseContainer,
        )
    }
    if (highContrast) {
        s = s.highContrast(dark)
        if (vision == ColorVision.STANDARD) s = s.copy(error = if (dark) Color(0xFFFF8A80) else Color(0xFF8B0000))
    }
    return s
}

@Composable
fun TikrTheme(content: @Composable () -> Unit) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val base = when {
        settings.dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val scheme = adjustScheme(base, dark, settings.colorVision, settings.highContrast)
    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion(context),
        LocalDarkTheme provides dark,
        LocalHighContrast provides settings.highContrast,
        LocalStatusColors provides statusColors(scheme, dark, settings.colorVision, settings.highContrast),
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/**
 * true, wenn in Android „Animationen entfernen“ aktiv ist (Animationsskala 0). tikr verzichtet dann auf eigene
 * Animationen wie den Fortschritt im Ring und Übergänge.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

fun reduceMotion(context: android.content.Context): Boolean {
    val r = context.contentResolver
    fun scale(name: String) = android.provider.Settings.Global.getFloat(r, name, 1f)
    return scale(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE) == 0f ||
        scale(android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE) == 0f
}
