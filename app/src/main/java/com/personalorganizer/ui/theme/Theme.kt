package com.personalorganizer.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.personalorganizer.data.settings.ThemeMode

private val LightColors = lightColorScheme(
    primary = LightOrganizerColors.ink,
    onPrimary = Color.White,
    primaryContainer = LightOrganizerColors.selectedBg,
    onPrimaryContainer = LightOrganizerColors.ink,
    secondary = LightOrganizerColors.move,
    onSecondary = Color.White,
    secondaryContainer = LightOrganizerColors.moveBg,
    onSecondaryContainer = LightOrganizerColors.ink,
    tertiary = LightOrganizerColors.water,
    onTertiary = Color.White,
    tertiaryContainer = LightOrganizerColors.waterBg,
    onTertiaryContainer = LightOrganizerColors.ink,
    background = LightOrganizerColors.paper,
    onBackground = LightOrganizerColors.ink,
    surface = LightOrganizerColors.paper,
    onSurface = LightOrganizerColors.ink,
    surfaceVariant = LightOrganizerColors.wash,
    onSurfaceVariant = LightOrganizerColors.soft,
    outline = LightOrganizerColors.line,
    outlineVariant = LightOrganizerColors.line,
)

private val DarkColors = darkColorScheme(
    primary = DarkOrganizerColors.ink,
    onPrimary = DarkOrganizerColors.paper,
    primaryContainer = DarkOrganizerColors.selectedBg,
    onPrimaryContainer = DarkOrganizerColors.ink,
    secondary = DarkOrganizerColors.move,
    onSecondary = DarkOrganizerColors.paper,
    secondaryContainer = DarkOrganizerColors.moveBg,
    onSecondaryContainer = DarkOrganizerColors.ink,
    tertiary = DarkOrganizerColors.water,
    onTertiary = DarkOrganizerColors.paper,
    tertiaryContainer = DarkOrganizerColors.waterBg,
    onTertiaryContainer = DarkOrganizerColors.ink,
    background = DarkOrganizerColors.paper,
    onBackground = DarkOrganizerColors.ink,
    surface = DarkOrganizerColors.wash,
    onSurface = DarkOrganizerColors.ink,
    surfaceVariant = DarkOrganizerColors.wash,
    onSurfaceVariant = DarkOrganizerColors.soft,
    outline = DarkOrganizerColors.line,
    outlineVariant = DarkOrganizerColors.line,
)

fun organizerColorsFor(mode: ThemeMode, systemDark: Boolean): OrganizerColors = when (mode) {
    ThemeMode.SYSTEM -> if (systemDark) DarkOrganizerColors else LightOrganizerColors
    ThemeMode.LIGHT -> LightOrganizerColors
    ThemeMode.DARK -> DarkOrganizerColors
}

val MaterialTheme.organizerColors: OrganizerColors
    @Composable
    @ReadOnlyComposable
    get() = LocalOrganizerColors.current

@Composable
fun OrganizerTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (dark) DarkColors else LightColors
    val organizerColors = organizerColorsFor(mode, systemDark)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !dark
            insetsController.isAppearanceLightNavigationBars = !dark
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = colorScheme.background.toArgb()
                window.navigationBarColor = colorScheme.surface.toArgb()
            }
        }
    }

    CompositionLocalProvider(LocalOrganizerColors provides organizerColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OrganizerTypography,
            content = content,
        )
    }
}
