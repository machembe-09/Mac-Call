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

val BrandBlue = Color(0xFF123B70)
val BrandRed = Color(0xFFD71920)
val CallGreen = Color(0xFF1E9E4A)
val Gold = Color(0xFFE8B931)

/** Mandhari ya skrini ya simu (pia rangi ya Kadi ya simu). */
val gradients: List<List<Color>> = listOf(
    listOf(Color(0xFF1B4F93), Color(0xFF123B70), Color(0xFF07182F)),
    listOf(Color(0xFF263244), Color(0xFF111827), Color(0xFF000000)),
    listOf(Color(0xFFE0353B), Color(0xFFA3141A), Color(0xFF3D0709)),
    listOf(Color(0xFF0E8FA6), Color(0xFF0E7490), Color(0xFF062A35)),
    listOf(Color(0xFF1F8A4C), Color(0xFF166534), Color(0xFF052E16)),
    listOf(Color(0xFF7C3AED), Color(0xFF5B21B6), Color(0xFF1E1B4B)),
    listOf(Color(0xFF123B70), Color(0xFF5A1A3A), Color(0xFFD71920))
)
fun gradientNames() = listOf(
    t("Bluu ya Machembe", "Machembe Blue"), t("Usiku", "Night"), t("Nyekundu", "Red"), t("Bahari", "Ocean"),
    t("Msitu", "Forest"), t("Zambarau", "Purple"), t("Machembe Bluu-Nyekundu", "Machembe Blue-Red")
)

val avatarColors = listOf(
    Color(0xFF123B70), Color(0xFFD71920), Color(0xFF0E7490), Color(0xFF7C3AED), Color(0xFF166534),
    Color(0xFFB45309), Color(0xFF9D174D), Color(0xFF334155), Color(0xFF1D4ED8)
)

@Composable
fun MacTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val dark = forceDark || when (Prefs.theme.intValue) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF9DBEF2), onPrimary = Color(0xFF07182F),
        primaryContainer = Color(0xFF1C4A86), onPrimaryContainer = Color.White,
        secondary = Color(0xFFFF7A7E), onSecondary = Color(0xFF3D0709),
        secondaryContainer = Color(0xFF5A1216), onSecondaryContainer = Color(0xFFFFDAD8),
        tertiary = Gold,
        error = Color(0xFFFF7A7E),
        background = Color(0xFF0D131B), onBackground = Color(0xFFE6EAF0),
        surface = Color(0xFF0D131B), onSurface = Color(0xFFE6EAF0),
        surfaceVariant = Color(0xFF1C2530), onSurfaceVariant = Color(0xFFB7C0CC),
        surfaceContainer = Color(0xFF151D27), surfaceContainerHigh = Color(0xFF1C2530),
        surfaceContainerLow = Color(0xFF121922), surfaceContainerHighest = Color(0xFF232E3B),
        outlineVariant = Color(0xFF2B3644)
    ) else lightColorScheme(
        primary = BrandBlue, onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE7F7), onPrimaryContainer = BrandBlue,
        secondary = BrandRed, onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE1DF), onSecondaryContainer = Color(0xFF5A0A0D),
        tertiary = Color(0xFFB8860B),
        error = BrandRed,
        background = Color.White, onBackground = Color(0xFF111827),
        surface = Color.White, onSurface = Color(0xFF111827),
        surfaceVariant = Color(0xFFEEF2F8), onSurfaceVariant = Color(0xFF4B5563),
        surfaceContainer = Color(0xFFF2F5FA), surfaceContainerHigh = Color(0xFFEAEFF6),
        surfaceContainerLow = Color(0xFFF7F9FC), surfaceContainerHighest = Color(0xFFE3E9F2),
        outlineVariant = Color(0xFFD9E0EA)
    )
    val d = LocalDensity.current
    val scale = if (Prefs.largeText.value) 1.18f else 1f
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * scale)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
