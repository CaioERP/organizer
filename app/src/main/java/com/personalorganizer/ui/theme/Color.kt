package com.personalorganizer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Valores do tema claro. Fora de `ui/theme` use `MaterialTheme.organizerColors`. */
object Palette {
    val ink = Color(0xFF1C2033)
    val soft = Color(0xFF5B6072)
    val line = Color(0xFFE2E4EA)
    val paper = Color(0xFFF5F6F8)
    val surface = Color(0xFFFFFFFF)
    val surfaceHigh = Color(0xFFECEEF3)

    val action = Color(0xFF3B4CCA)
    val onAction = Color(0xFFFFFFFF)
    val highlight = Color(0xFFFFD25A)
    val positive = Color(0xFF1B7F53)
    val alert = Color(0xFFC2410C)

    val selectedBg = Color(0xFFFFF1C7)

    // Removidas junto com os ícones novos (Plano 9, Task 3).
    val water = Color(0xFF2F8FD8)
    val move = Color(0xFF2E9E6E)
    val flame = Color(0xFFF2772E)
    val waterBg = Color(0xFFE3F0FB)
    val moveBg = Color(0xFFE2F4EB)

    val mood: List<Color> = listOf(
        Color(0xFF5E5A9E),
        Color(0xFF9C9AC9),
        Color(0xFFD3D5DE),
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
    val paper: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val action: Color,
    val onAction: Color,
    val highlight: Color,
    val positive: Color,
    val alert: Color,
    val selectedBg: Color,
    val water: Color,
    val move: Color,
    val flame: Color,
    val waterBg: Color,
    val moveBg: Color,
    val noteBadgeText: Color,
    val mood: List<Color>,
    val category: List<Color>,
)

val LightOrganizerColors = OrganizerColors(
    ink = Palette.ink,
    soft = Palette.soft,
    line = Palette.line,
    paper = Palette.paper,
    surface = Palette.surface,
    surfaceHigh = Palette.surfaceHigh,
    action = Palette.action,
    onAction = Palette.onAction,
    highlight = Palette.highlight,
    positive = Palette.positive,
    alert = Palette.alert,
    selectedBg = Palette.selectedBg,
    water = Palette.water,
    move = Palette.move,
    flame = Palette.flame,
    waterBg = Palette.waterBg,
    moveBg = Palette.moveBg,
    noteBadgeText = Color(0xFFA46A00),
    mood = Palette.mood,
    category = Palette.category,
)

val DarkOrganizerColors = OrganizerColors(
    ink = Color(0xFFECEDF2),
    soft = Color(0xFFA3A8B8),
    line = Color(0xFF323646),
    paper = Color(0xFF14161F),
    surface = Color(0xFF1D202B),
    surfaceHigh = Color(0xFF272B38),
    action = Color(0xFF8E9BFF),
    onAction = Color(0xFF14161F),
    highlight = Color(0xFFE9B949),
    positive = Color(0xFF5CC98F),
    alert = Color(0xFFFF8A5B),
    selectedBg = Color(0xFF3B3522),
    water = Color(0xFF56AAE8),
    move = Color(0xFF45BC89),
    flame = Color(0xFFFF8F4D),
    waterBg = Color(0xFF1D354D),
    moveBg = Color(0xFF1B3A2E),
    noteBadgeText = Color(0xFFFFCA58),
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

/** Tinta escura para fundos claros; branco para fundos escuros. */
fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.18f) Palette.ink else Color.White
