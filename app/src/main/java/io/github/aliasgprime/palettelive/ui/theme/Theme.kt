package io.github.aliasgprime.palettelive.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.store.ThemeMode

/** Couleurs propres à l'application, en plus de celles de Material. */
@Immutable
data class RinkColors(
    /** Fond de la carte principale : la nuit au-dessus de la glace. */
    val night: Color,
    val onNight: Color,
    val onNightMuted: Color,
    /** Rouge lisible sur le fond de la carte principale. */
    val onNightRed: Color,
    val nightLines: Color,
    /** Rouge lisible sur le fond de la page. */
    val red: Color,
    val blueLine: Color,
    val mine: Color,
    val win: Color,
    val loss: Color,
)

private val LightRink = RinkColors(
    night = Color(0xFF10214A),
    onNight = Color(0xFFFFFFFF),
    onNightMuted = Color(0xFFBECBEA),
    onNightRed = Color(0xFFFF8A8F),
    nightLines = Color(0x24A9BDEB),
    red = Color(0xFFB3132B),
    blueLine = Color(0xFF1F4FB8),
    mine = Color(0xFFE3EBFB),
    win = Color(0xFF1F4FB8),
    loss = Color(0xFF55617A),
)

private val DarkRink = RinkColors(
    night = Color(0xFF16295A),
    onNight = Color(0xFFFFFFFF),
    onNightMuted = Color(0xFFC3D0EE),
    onNightRed = Color(0xFFFF9499),
    nightLines = Color(0x2BA9BDEB),
    red = Color(0xFFFF8A8F),
    blueLine = Color(0xFF8FB2FF),
    mine = Color(0xFF1D3263),
    win = Color(0xFF8FB2FF),
    loss = Color(0xFFA9B5CF),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1B3F94),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE6FA),
    onPrimaryContainer = Color(0xFF0F2355),
    secondary = Color(0xFF46536F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE6FA),
    onSecondaryContainer = Color(0xFF0F2355),
    tertiary = Color(0xFFB3132B),
    onTertiary = Color.White,
    background = Color(0xFFF2F5FA),
    onBackground = Color(0xFF111B30),
    surface = Color(0xFFF2F5FA),
    onSurface = Color(0xFF111B30),
    surfaceVariant = Color(0xFFE2E8F2),
    onSurfaceVariant = Color(0xFF46526A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE9EEF7),
    surfaceContainerHighest = Color(0xFFE2E8F2),
    outline = Color(0xFF6B7891),
    outlineVariant = Color(0xFFD0D8E6),
    error = Color(0xFFB3132B),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA9C1FF),
    onPrimary = Color(0xFF0B1E4C),
    primaryContainer = Color(0xFF233C78),
    onPrimaryContainer = Color(0xFFDEE7FF),
    secondary = Color(0xFFBAC6E0),
    onSecondary = Color(0xFF1B2740),
    secondaryContainer = Color(0xFF233C78),
    onSecondaryContainer = Color(0xFFDEE7FF),
    tertiary = Color(0xFFFF8A8F),
    onTertiary = Color(0xFF4A0010),
    background = Color(0xFF0A1226),
    onBackground = Color(0xFFE8EEFB),
    surface = Color(0xFF0A1226),
    onSurface = Color(0xFFE8EEFB),
    surfaceVariant = Color(0xFF22304F),
    onSurfaceVariant = Color(0xFFB7C2DA),
    surfaceContainerLowest = Color(0xFF0A1226),
    surfaceContainerLow = Color(0xFF111C36),
    surfaceContainer = Color(0xFF111C36),
    surfaceContainerHigh = Color(0xFF1A2745),
    surfaceContainerHighest = Color(0xFF22304F),
    outline = Color(0xFF8592AE),
    outlineVariant = Color(0xFF2B3A5C),
    error = Color(0xFFFF8A8F),
    onError = Color(0xFF4A0010),
)

private val Barlow = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/** Chiffres à largeur fixe : les colonnes et l'horloge ne bougent pas. */
private const val TABULAR = "tnum"

private fun barlow(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = Barlow,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontFeatureSettings = TABULAR,
)

private val AppTypography = Typography().let { base ->
    base.copy(
        displayLarge = barlow(64, 64, FontWeight.Bold),
        displayMedium = barlow(48, 50, FontWeight.Bold),
        displaySmall = barlow(36, 40, FontWeight.Bold),
        headlineLarge = barlow(32, 36, FontWeight.Bold),
        headlineMedium = barlow(28, 32, FontWeight.Bold),
        headlineSmall = barlow(24, 28),
        titleLarge = barlow(23, 28),
        titleMedium = barlow(19, 24),
        titleSmall = barlow(17, 22),
        bodyLarge = base.bodyLarge.copy(fontFeatureSettings = TABULAR),
        bodyMedium = base.bodyMedium.copy(fontFeatureSettings = TABULAR),
        bodySmall = base.bodySmall.copy(fontFeatureSettings = TABULAR),
        labelMedium = base.labelMedium.copy(fontFeatureSettings = TABULAR),
        labelSmall = base.labelSmall.copy(fontFeatureSettings = TABULAR),
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

val LocalRink = staticCompositionLocalOf { LightRink }

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PaletteLiveTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRink provides if (dark) DarkRink else LightRink) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
