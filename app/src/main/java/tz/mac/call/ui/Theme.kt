package tz.mac.call.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import tz.mac.call.Prefs
import tz.mac.call.t

val BrandBlue = Color(0xFF002F94)
val BrandNavy = Color(0xFF001B57)
val BrandGreen = Color(0xFF16C955)
/** Kukata simu, makosa na spam tu. */
val BrandRed = Color(0xFFD92D20)
/** Kijani cha vitufe vyenye alama nyeupe (pokea/piga). */
val CallGreen = Color(0xFF0E9A41)
val Gold = Color(0xFFF5A524)

/** Mandhari ya skrini ya simu (pia rangi ya Kadi ya simu). */
val gradients: List<List<Color>> = listOf(
    listOf(Color(0xFF0A43BD), Color(0xFF002F94), Color(0xFF001B57)),
    listOf(Color(0xFF263244), Color(0xFF111827), Color(0xFF000000)),
    listOf(Color(0xFFE0353B), Color(0xFFA3141A), Color(0xFF3D0709)),
    listOf(Color(0xFF0E8FA6), Color(0xFF0E7490), Color(0xFF062A35)),
    listOf(Color(0xFF1F8A4C), Color(0xFF166534), Color(0xFF052E16)),
    listOf(Color(0xFF7C3AED), Color(0xFF5B21B6), Color(0xFF1E1B4B)),
    listOf(Color(0xFF002F94), Color(0xFF06566A), Color(0xFF0B7A35))
)
fun gradientNames() = listOf(
    t("Bluu ya Machembe", "Machembe Blue"), t("Usiku", "Night"), t("Nyekundu", "Red"), t("Bahari", "Ocean"),
    t("Msitu", "Forest"), t("Zambarau", "Purple"), t("Machembe Bluu-Kijani", "Machembe Blue-Green")
)

val avatarColors = listOf(
    Color(0xFF002F94), Color(0xFF0B7A35), Color(0xFF3E6FD9), Color(0xFF0E7490), Color(0xFF5B6785),
    Color(0xFF96590A), Color(0xFF334E9E), Color(0xFF0E8F43), Color(0xFF4A63B8)
)

@Composable
fun MacTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val dark = forceDark || when (Prefs.theme.intValue) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF8FB0FF), onPrimary = BrandNavy,
        primaryContainer = Color(0xFF1E4FC2), onPrimaryContainer = Color.White,
        secondary = Color(0xFF3DDC7A), onSecondary = BrandNavy,
        secondaryContainer = Color(0xFF0C4A2C), onSecondaryContainer = Color(0xFFDDF6E6),
        tertiary = Gold,
        error = Color(0xFFFF8A80),
        background = Color(0xFF000F33), onBackground = Color(0xFFEEF3FC),
        surface = Color(0xFF000F33), onSurface = Color(0xFFEEF3FC),
        surfaceVariant = Color(0xFF12275C), onSurfaceVariant = Color(0xFFA5B3D3),
        surfaceContainer = Color(0xFF0A1D4A), surfaceContainerHigh = Color(0xFF12275C),
        surfaceContainerLow = Color(0xFF061540), surfaceContainerHighest = Color(0xFF1A3270),
        outlineVariant = Color(0xFF23386F)
    ) else lightColorScheme(
        primary = BrandBlue, onPrimary = Color.White,
        primaryContainer = Color(0xFFDFE8FA), onPrimaryContainer = BrandBlue,
        secondary = Color(0xFF0B7A35), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDDF6E6), onSecondaryContainer = Color(0xFF053D1A),
        tertiary = Color(0xFF96590A),
        error = BrandRed,
        background = Color.White, onBackground = BrandNavy,
        surface = Color.White, onSurface = BrandNavy,
        surfaceVariant = Color(0xFFEEF3FC), onSurfaceVariant = Color(0xFF5B6785),
        surfaceContainer = Color(0xFFEEF3FC), surfaceContainerHigh = Color(0xFFE3EBFB),
        surfaceContainerLow = Color(0xFFF6F9FE), surfaceContainerHighest = Color(0xFFD9E3F7),
        outlineVariant = Color(0xFFD3DDF0)
    )
    val d = LocalDensity.current
    val scale = if (Prefs.largeText.value) 1.18f else 1f
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * scale)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
