package com.worlon.htmlviewer.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** The ready-made Material parts take their colours from the palette too. */
private fun schemeOf(p: Palette): ColorScheme = (if (p.isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.primary,
    onPrimary = p.onPrimary,
    primaryContainer = p.soft,
    onPrimaryContainer = p.onSoft,
    secondary = p.muted,
    onSecondary = p.background,
    secondaryContainer = p.soft,
    onSecondaryContainer = p.onSoft,
    background = p.background,
    onBackground = p.ink,
    surface = p.background,
    onSurface = p.ink,
    surfaceVariant = p.raised,
    onSurfaceVariant = p.muted,
    surfaceTint = p.background,
    outline = p.line,
    outlineVariant = p.line,
    error = p.error,
    onError = if (p.isDark) p.errorSoft else p.onPrimary,
    errorContainer = p.errorSoft,
    onErrorContainer = p.error
)

fun paletteFor(themeSetting: String, isPhoneDark: Boolean): Palette = when (themeSetting) {
    "amoled" -> BlackPalette
    "dark" -> DarkPalette
    "light" -> LightPalette
    else -> if (isPhoneDark) DarkPalette else LightPalette
}

@Composable
fun HTMLViewerTheme(
    themeSetting: String = "system",
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeSetting, isSystemInDarkTheme())
    val view = LocalView.current
    val context = LocalContext.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = palette.background.toArgb()
                window.navigationBarColor = palette.panel.toArgb()
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !palette.isDark
                    isAppearanceLightNavigationBars = !palette.isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = schemeOf(palette), typography = Typography, content = content)
    }
}

/** The colours of the look that is on now. */
val palette: Palette
    @Composable get() = LocalPalette.current
