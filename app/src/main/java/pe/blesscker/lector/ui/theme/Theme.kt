package pe.blesscker.lector.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import pe.blesscker.lector.R

/** Colores de los mockups (CLAUDE.md, "Estilo visual"). */
@Immutable
data class LectorColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val textMuted: Color,
    val line: Color,
    val accent: Color,
    val accentSoft: Color,
    val guide: Color,
    val isDark: Boolean,
)

val LightLectorColors = LectorColors(
    bg = Color(0xFFF6F6F3), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFECECE8),
    text = Color(0xFF1B1C1E), textMuted = Color(0xFF5C6066), line = Color(0xFFDEDED9),
    accent = Color(0xFF0F766E), accentSoft = Color(0xFFD7EEEB), guide = Color(0xFFD9480F),
    isDark = false,
)

val DarkLectorColors = LectorColors(
    bg = Color(0xFF121314), surface = Color(0xFF1C1D20), surface2 = Color(0xFF26282B),
    text = Color(0xFFECECEC), textMuted = Color(0xFFA3A7AD), line = Color(0xFF2E3034),
    accent = Color(0xFF5CCFC2), accentSoft = Color(0xFF173A37), guide = Color(0xFFFF8A4C),
    isDark = true,
)

val LocalLectorColors = staticCompositionLocalOf { LightLectorColors }

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: FontWeight) = Font(
    R.font.inter,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Inter = FontFamily(
    inter(FontWeight.Normal),
    inter(FontWeight.Medium),
    inter(FontWeight.SemiBold),
    inter(FontWeight.Bold),
)

private fun scheme(c: LectorColors): ColorScheme {
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.accent,
        onPrimary = if (c.isDark) Color(0xFF0B2B28) else Color.White,
        primaryContainer = c.accentSoft,
        onPrimaryContainer = c.text,
        secondary = c.accent,
        background = c.bg,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.surface2,
        onSurfaceVariant = c.textMuted,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface,
        surfaceContainerHighest = c.surface2,
        surfaceContainerLow = c.surface,
        outline = c.line,
        outlineVariant = c.line,
        error = if (c.isDark) Color(0xFFFF8A80) else Color(0xFFB3261E),
    )
}

private fun typography(): Typography {
    val t = Typography()
    fun TextStyle.inter() = copy(fontFamily = Inter)
    return Typography(
        displayLarge = t.displayLarge.inter(), displayMedium = t.displayMedium.inter(), displaySmall = t.displaySmall.inter(),
        headlineLarge = t.headlineLarge.inter(), headlineMedium = t.headlineMedium.inter(),
        headlineSmall = t.headlineSmall.inter().copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.inter().copy(fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
        titleSmall = t.titleSmall.inter(),
        bodyLarge = t.bodyLarge.inter(), bodyMedium = t.bodyMedium.inter(),
        bodySmall = TextStyle(fontFamily = Inter, fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = t.labelLarge.inter().copy(fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
        labelSmall = TextStyle(fontFamily = Inter, fontSize = 11.sp, lineHeight = 14.sp),
    )
}

@Composable
fun LectorTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkLectorColors else LightLectorColors
    CompositionLocalProvider(LocalLectorColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors), typography = typography(), content = content)
    }
}

object LectorTheme {
    val colors: LectorColors @Composable get() = LocalLectorColors.current
}
