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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.personalorganizer.data.settings.ThemeMode

internal val LightColors = lightColorScheme(
    primary = LightOrganizerColors.action,
    onPrimary = LightOrganizerColors.onAction,
    primaryContainer = LightOrganizerColors.selectedBg,
    onPrimaryContainer = LightOrganizerColors.ink,
    secondary = LightOrganizerColors.positive,
    onSecondary = LightOrganizerColors.onAction,
    secondaryContainer = LightOrganizerColors.selectedBg,
    onSecondaryContainer = LightOrganizerColors.ink,
    tertiary = LightOrganizerColors.action,
    onTertiary = LightOrganizerColors.onAction,
    tertiaryContainer = LightOrganizerColors.surfaceHigh,
    onTertiaryContainer = LightOrganizerColors.ink,
    error = LightOrganizerColors.alert,
    onError = LightOrganizerColors.onAction,
    background = LightOrganizerColors.paper,
    onBackground = LightOrganizerColors.ink,
    surface = LightOrganizerColors.surface,
    onSurface = LightOrganizerColors.ink,
    surfaceVariant = LightOrganizerColors.surfaceHigh,
    onSurfaceVariant = LightOrganizerColors.soft,
    outline = LightOrganizerColors.outline,
    outlineVariant = LightOrganizerColors.line,
    inverseSurface = LightOrganizerColors.ink,
    inverseOnSurface = LightOrganizerColors.paper,
    inversePrimary = DarkOrganizerColors.action,
    errorContainer = LightOrganizerColors.overdueBadgeBackground.compositeOver(LightOrganizerColors.surface),
    onErrorContainer = LightOrganizerColors.overdueBadgeText,
    surfaceTint = LightOrganizerColors.action,
    surfaceDim = LightOrganizerColors.surfaceHigh,
    surfaceBright = LightOrganizerColors.surface,
    scrim = Color.Black,
    surfaceContainerLowest = LightOrganizerColors.surface,
    surfaceContainerLow = LightOrganizerColors.surface,
    surfaceContainer = LightOrganizerColors.surface,
    surfaceContainerHigh = LightOrganizerColors.surfaceHigh,
    surfaceContainerHighest = LightOrganizerColors.surfaceHigh,
)

internal val DarkColors = darkColorScheme(
    primary = DarkOrganizerColors.action,
    onPrimary = DarkOrganizerColors.onAction,
    primaryContainer = DarkOrganizerColors.selectedBg,
    onPrimaryContainer = DarkOrganizerColors.ink,
    secondary = DarkOrganizerColors.positive,
    onSecondary = DarkOrganizerColors.onAction,
    secondaryContainer = DarkOrganizerColors.selectedBg,
    onSecondaryContainer = DarkOrganizerColors.ink,
    tertiary = DarkOrganizerColors.action,
    onTertiary = DarkOrganizerColors.onAction,
    tertiaryContainer = DarkOrganizerColors.surfaceHigh,
    onTertiaryContainer = DarkOrganizerColors.ink,
    error = DarkOrganizerColors.alert,
    onError = DarkOrganizerColors.onAction,
    background = DarkOrganizerColors.paper,
    onBackground = DarkOrganizerColors.ink,
    surface = DarkOrganizerColors.surface,
    onSurface = DarkOrganizerColors.ink,
    surfaceVariant = DarkOrganizerColors.surfaceHigh,
    onSurfaceVariant = DarkOrganizerColors.soft,
    outline = DarkOrganizerColors.outline,
    outlineVariant = DarkOrganizerColors.line,
    inverseSurface = DarkOrganizerColors.ink,
    inverseOnSurface = DarkOrganizerColors.paper,
    inversePrimary = LightOrganizerColors.action,
    errorContainer = DarkOrganizerColors.overdueBadgeBackground.compositeOver(DarkOrganizerColors.surface),
    onErrorContainer = DarkOrganizerColors.overdueBadgeText,
    surfaceTint = DarkOrganizerColors.action,
    // No escuro, "dim" é a superfície mais apagada (o papel) e "bright" a mais clara (a elevada).
    surfaceDim = DarkOrganizerColors.paper,
    surfaceBright = DarkOrganizerColors.surfaceHigh,
    scrim = Color.Black,
    surfaceContainerLowest = DarkOrganizerColors.surface,
    surfaceContainerLow = DarkOrganizerColors.surface,
    surfaceContainer = DarkOrganizerColors.surface,
    surfaceContainerHigh = DarkOrganizerColors.surfaceHigh,
    surfaceContainerHighest = DarkOrganizerColors.surfaceHigh,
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

/** Verdadeiro quando o tema ativo é o escuro (o fundo do tema é escuro). */
val MaterialTheme.isDarkTheme: Boolean
    @Composable
    @ReadOnlyComposable
    get() = colorScheme.background.luminance() < 0.5f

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
            shapes = OrganizerShapes,
            content = content,
        )
    }
}
