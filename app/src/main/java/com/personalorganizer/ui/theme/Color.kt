package com.personalorganizer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Valores do tema claro. Fora de `ui/theme` use `MaterialTheme.organizerColors`. */
object Palette {
    val ink = Color(0xFF1C2033)
    val soft = Color(0xFF5B6072)
    val line = Color(0xFFE2E4EA)
    val outline = Color(0xFF7F8496)
    val paper = Color(0xFFF5F6F8)
    val surface = Color(0xFFFFFFFF)
    val surfaceHigh = Color(0xFFECEEF3)

    val action = Color(0xFF3B4CCA)
    val onAction = Color(0xFFFFFFFF)
    val highlight = Color(0xFFFFD25A)
    val positive = Color(0xFF1B7F53)
    val alert = Color(0xFFC2410C)

    val selectedBg = Color(0xFFFFF1C7)

    val mood: List<Color> = listOf(
        Color(0xFF5E5A9E),
        Color(0xFF9C9AC9),
        Color(0xFFB4B8C6),
        Color(0xFFFFD25A),
        Color(0xFFFF9F43),
    )

    val category: List<Color> = listOf(
        Color(0xFFFFA94D), // 0 laranja
        Color(0xFF2F8FD8), // 1 azul
        Color(0xFF2E9E6E), // 2 verde
        Color(0xFF5B6194), // 3 índigo
        Color(0xFFE25D7C), // 4 rosa
        Color(0xFF9475DD), // 5 violeta
        Color(0xFFF2C94C), // 6 amarelo
        Color(0xFF4DB6AC), // 7 verde-água
    )
}

@Immutable
data class OrganizerColors(
    val ink: Color,
    val soft: Color,
    val line: Color,
    val outline: Color,
    val paper: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val action: Color,
    val onAction: Color,
    val highlight: Color,
    val positive: Color,
    val alert: Color,
    val selectedBg: Color,
    val mood: List<Color>,
    val category: List<Color>,
)

val LightOrganizerColors = OrganizerColors(
    ink = Palette.ink,
    soft = Palette.soft,
    line = Palette.line,
    outline = Palette.outline,
    paper = Palette.paper,
    surface = Palette.surface,
    surfaceHigh = Palette.surfaceHigh,
    action = Palette.action,
    onAction = Palette.onAction,
    highlight = Palette.highlight,
    positive = Palette.positive,
    alert = Palette.alert,
    selectedBg = Palette.selectedBg,
    mood = Palette.mood,
    category = Palette.category,
)

val DarkOrganizerColors = OrganizerColors(
    ink = Color(0xFFECEDF2),
    soft = Color(0xFFA3A8B8),
    line = Color(0xFF323646),
    outline = Color(0xFF757B91),
    paper = Color(0xFF14161F),
    surface = Color(0xFF1D202B),
    surfaceHigh = Color(0xFF272B38),
    action = Color(0xFF8E9BFF),
    onAction = Color(0xFF14161F),
    highlight = Color(0xFFE9B949),
    positive = Color(0xFF5CC98F),
    alert = Color(0xFFFF8A5B),
    selectedBg = Color(0xFF3B3522),
    mood = listOf(
        Color(0xFF706DB4),
        Color(0xFF9C9AC9),
        Color(0xFF6A6F82),
        Color(0xFFE9B949),
        Color(0xFFF08A3C),
    ),
    category = listOf(
        Color(0xFFFFA94D), // 0 laranja
        Color(0xFF4DA6E8), // 1 azul
        Color(0xFF42B883), // 2 verde
        Color(0xFF7D83C6), // 3 índigo
        Color(0xFFEC728E), // 4 rosa
        Color(0xFFA289E3), // 5 violeta
        Color(0xFFF2C94C), // 6 amarelo
        Color(0xFF5EC4BA), // 7 verde-água
    ),
)

val LocalOrganizerColors = staticCompositionLocalOf { LightOrganizerColors }

/** Fundo translúcido do selo "atrasado". */
val OrganizerColors.overdueBadgeBackground: Color
    get() = alert.copy(alpha = 0.12f)

/**
 * Texto do selo "atrasado": o `alert` puxado para a tinta. O `alert` puro cai para 4,04:1 sobre o
 * próprio fundo translúcido no tema claro; assim passa de 4,5:1 sobre paper, surface e surfaceHigh.
 */
val OrganizerColors.overdueBadgeText: Color
    get() = lerp(alert, ink, 0.25f)

/** Tinta escura para fundos claros; branco para fundos escuros. */
fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.18f) Palette.ink else Color.White
