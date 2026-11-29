package io.github.amirabbasjadidi.simplecloud.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration

private val LocalColors = staticCompositionLocalOf { LightColors }

/** Material 3 roles filled from the web tokens, so stock components match the website. */
private fun SimpleCloudColors.toScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = primarySoft, onPrimaryContainer = onPrimarySoft,
        inversePrimary = if (dark) LightColors.primary else DarkColors.primary,
        // Selected navigation items and tonal buttons use the secondary roles: same soft blue as the web.
        secondary = primary, onSecondary = onPrimary,
        secondaryContainer = primarySoft, onSecondaryContainer = onPrimarySoft,
        tertiary = accent,
        background = bg, onBackground = fg,
        surface = surface, onSurface = fg,
        surfaceVariant = surface2, onSurfaceVariant = fgMuted,
        surfaceTint = primary,
        surfaceBright = surface, surfaceDim = bg,
        // Dialogs and menus (surfaceContainerHigh) are `surface` like the web's .dialog.
        surfaceContainerLowest = surface, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surface, surfaceContainerHighest = surface2,
        inverseSurface = fg, inverseOnSurface = bg,
        outline = borderStrong, outlineVariant = border,
        error = danger, onError = onDanger,
        errorContainer = dangerSoft, onErrorContainer = onDangerSoft,
    )
}

/** Light or dark following the system, like the website. Persian UI uses Vazirmatn, English Fira Sans. */
@Composable
fun SimpleCloudTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    val persian = LocalConfiguration.current.locales[0].language == "fa"
    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toScheme(dark),
            typography = typography(if (persian) Vazirmatn else FiraSans),
            content = content,
        )
    }
}

/** Tokens Material 3 has no role for (success, warning, borderStrong, …): `SimpleCloudTheme.colors.success`. */
object SimpleCloudTheme {
    val colors: SimpleCloudColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
}
