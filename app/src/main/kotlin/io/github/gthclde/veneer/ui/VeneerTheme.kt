package io.github.gthclde.veneer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Brand: bright neon green, used sparingly so it stays recognisable (logo, progress bars, the
 * seek bar, the selected tab, what is playing now). Everything else is calm: a dark or light
 * base with neutral buttons. The app follows the system's dark/light setting.
 */

/** The brand neon as is, for marks drawn over video or thumbnails (always dark behind them). */
val NeonOnMedia = Color(0xFF39FF14)

@Immutable
private data class BrandColors(
    /** Bars, indicators, switches on the app's own background. */
    val mark: Color,
    /** Small text in the brand colour; on light backgrounds a deeper green stays readable. */
    val markText: Color,
    /** Section titles (Settings): green, but quieter than the neon (issue #61). */
    val section: Color,
)

private val DarkBrand = BrandColors(mark = NeonOnMedia, markText = NeonOnMedia, section = Color(0xFF8FCF84))

// Pure neon is nearly invisible on white; a slightly deeper green keeps the look and shows.
private val LightBrand = BrandColors(mark = Color(0xFF22D30A), markText = Color(0xFF0D7A00), section = Color(0xFF0D7A00))

private val LocalBrand = staticCompositionLocalOf { DarkBrand }

/** Brand neon for bars, indicators and switches on the app background. */
val Neon: Color
    @Composable @ReadOnlyComposable
    get() = LocalBrand.current.mark

/** Brand neon for small text ("Now playing", the current chapter). */
val NeonText: Color
    @Composable @ReadOnlyComposable
    get() = LocalBrand.current.markText

/** Section titles: a quieter green than [NeonText]. */
val SectionText: Color
    @Composable @ReadOnlyComposable
    get() = LocalBrand.current.section

private val DarkBase = Color(0xFF0B0F0D)
private val DarkInk = Color(0xFFE8EEEA)

private val DarkColors = darkColorScheme(
    primary = DarkInk,
    onPrimary = DarkBase,
    primaryContainer = Color(0xFF26302B),
    onPrimaryContainer = DarkInk,
    secondary = Color(0xFFB7C4BC),
    onSecondary = DarkBase,
    // Selected rows and chips: a dark green tint, the quiet echo of the brand colour.
    secondaryContainer = Color(0xFF17261A),
    onSecondaryContainer = Color(0xFFC9FFBC),
    tertiary = NeonOnMedia,
    onTertiary = DarkBase,
    background = DarkBase,
    onBackground = DarkInk,
    surface = DarkBase,
    onSurface = DarkInk,
    surfaceVariant = Color(0xFF222A26),
    onSurfaceVariant = Color(0xFF9DA9A2),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF070A08),
    surfaceContainerLow = Color(0xFF111613),
    surfaceContainer = Color(0xFF151B18),
    surfaceContainerHigh = Color(0xFF1B221E),
    surfaceContainerHighest = Color(0xFF232B27),
    inverseSurface = DarkInk,
    inverseOnSurface = DarkBase,
    outline = Color(0xFF3B4741),
    outlineVariant = Color(0xFF26302B),
    error = Color(0xFFFF6B6B),
    onError = DarkBase,
)

private val LightBase = Color(0xFFF7FAF8)
private val LightInk = Color(0xFF111613)

private val LightColors = lightColorScheme(
    primary = LightInk,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E9E5),
    onPrimaryContainer = LightInk,
    secondary = Color(0xFF4A5650),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF6D5),
    onSecondaryContainer = Color(0xFF0C3A05),
    tertiary = Color(0xFF0D7A00),
    onTertiary = Color.White,
    background = LightBase,
    onBackground = LightInk,
    surface = LightBase,
    onSurface = LightInk,
    surfaceVariant = Color(0xFFE3E9E5),
    onSurfaceVariant = Color(0xFF505B55),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F2),
    surfaceContainer = Color(0xFFEBF0EC),
    surfaceContainerHigh = Color(0xFFE5EBE7),
    surfaceContainerHighest = Color(0xFFDFE6E1),
    inverseSurface = Color(0xFF26302B),
    inverseOnSurface = LightBase,
    outline = Color(0xFFB9C4BE),
    outlineVariant = Color(0xFFD5DDD8),
    error = Color(0xFFC62828),
    onError = Color.White,
)

/** Veneer's own colours (not the wallpaper's), dark or light as the system is set. */
@Composable
fun VeneerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = colors) {
        // Text outside a Surface takes this colour; without it, it was black on the dark base.
        CompositionLocalProvider(
            LocalBrand provides if (dark) DarkBrand else LightBrand,
            LocalContentColor provides colors.onBackground,
            content = content,
        )
    }
}
