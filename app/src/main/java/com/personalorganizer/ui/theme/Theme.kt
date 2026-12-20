package com.personalorganizer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.personalorganizer.data.settings.ThemeMode

private val LightColors = lightColorScheme(
    primary = Palette.ink,
    onPrimary = Color.White,
    primaryContainer = Palette.selectedBg,
    onPrimaryContainer = Palette.ink,
    secondary = Palette.move,
    onSecondary = Color.White,
    secondaryContainer = Palette.moveBg,
    onSecondaryContainer = Palette.ink,
    tertiary = Palette.water,
    onTertiary = Color.White,
    tertiaryContainer = Palette.waterBg,
    onTertiaryContainer = Palette.ink,
    background = Palette.paper,
    onBackground = Palette.ink,
    surface = Palette.paper,
    onSurface = Palette.ink,
    surfaceVariant = Palette.wash,
    onSurfaceVariant = Palette.soft,
    outline = Palette.line,
    outlineVariant = Palette.line,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F0F8),
    onPrimary = Color(0xFF17152B),
    primaryContainer = Color(0xFF353059),
    onPrimaryContainer = Color(0xFFF2F0F8),
    secondary = Palette.move,
    onSecondary = Color.White,
    tertiary = Palette.water,
    onTertiary = Color.White,
    background = Color(0xFF17152B),
    onBackground = Color(0xFFF2F0F8),
    surface = Color(0xFF24213D),
    onSurface = Color(0xFFF2F0F8),
    surfaceVariant = Color(0xFF2E2A4D),
    onSurfaceVariant = Color(0xFFB5B0CC),
    outline = Color(0xFF3E3A5E),
    outlineVariant = Color(0xFF3E3A5E),
)

@Composable
fun OrganizerTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = OrganizerTypography,
        content = content,
    )
}
