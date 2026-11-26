package io.github.gthclde.veneer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The brand mark: bright neon green, used sparingly so it stays recognisable (logo, progress
 * bars, the seek bar, the selected tab, what is playing now). Everything else is a calm dark
 * base with light text; regular buttons are light, not green.
 */
val Neon = Color(0xFF39FF14)

private val Base = Color(0xFF0B0F0D)

private val VeneerColors = darkColorScheme(
    primary = Color(0xFFE8EEEA),
    onPrimary = Base,
    primaryContainer = Color(0xFF26302B),
    onPrimaryContainer = Color(0xFFE8EEEA),
    secondary = Color(0xFFB7C4BC),
    onSecondary = Base,
    // Selected rows and chips: a dark green tint, the quiet echo of the brand colour.
    secondaryContainer = Color(0xFF17261A),
    onSecondaryContainer = Color(0xFFC9FFBC),
    tertiary = Neon,
    onTertiary = Base,
    background = Base,
    onBackground = Color(0xFFE8EEEA),
    surface = Base,
    onSurface = Color(0xFFE8EEEA),
    surfaceVariant = Color(0xFF222A26),
    onSurfaceVariant = Color(0xFF9DA9A2),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF070A08),
    surfaceContainerLow = Color(0xFF111613),
    surfaceContainer = Color(0xFF151B18),
    surfaceContainerHigh = Color(0xFF1B221E),
    surfaceContainerHighest = Color(0xFF232B27),
    inverseSurface = Color(0xFFE8EEEA),
    inverseOnSurface = Base,
    outline = Color(0xFF3B4741),
    outlineVariant = Color(0xFF26302B),
    error = Color(0xFFFF6B6B),
    onError = Base,
)

/** Veneer always uses its own dark scheme (not the wallpaper colours), for a consistent brand. */
@Composable
fun VeneerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = VeneerColors, content = content)
}
