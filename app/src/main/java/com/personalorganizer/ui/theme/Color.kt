package com.personalorganizer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

object Palette {
    val ink = Color(0xFF24213D)
    val soft = Color(0xFF6F6B8A)
    val line = Color(0xFFE6E3F0)
    val paper = Color(0xFFFBFAFE)
    val wash = Color(0xFFF2F0F8)
    val water = Color(0xFF2F8FD8)
    val move = Color(0xFF2E9E6E)
    val flame = Color(0xFFF2772E)

    val selectedBg = Color(0xFFFFF6DF)
    val waterBg = Color(0xFFE3F0FB)
    val moveBg = Color(0xFFE2F4EB)

    val mood: List<Color> = listOf(
        Color(0xFF5B6194),
        Color(0xFF8C93C7),
        Color(0xFFD9D5E8),
        Color(0xFFFFD77A),
        Color(0xFFFFA94D),
    )

    val category: List<Color> = listOf(
        Color(0xFFFFA94D), // 0 laranja
        Color(0xFF2F8FD8), // 1 azul
        Color(0xFF2E9E6E), // 2 verde
        Color(0xFF5B6194), // 3 índigo
        Color(0xFFE25D7C), // 4 rosa
        Color(0xFF8C6FD6), // 5 violeta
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
    val wash: Color,
    val water: Color,
    val move: Color,
    val flame: Color,
    val selectedBg: Color,
    val waterBg: Color,
    val moveBg: Color,
    val mood: List<Color>,
    val category: List<Color>,
    val onMood: Color,
    val noteBadgeText: Color,
)

val LightOrganizerColors = OrganizerColors(
    ink = Palette.ink,
    soft = Palette.soft,
    line = Palette.line,
    paper = Palette.paper,
    wash = Palette.wash,
    water = Palette.water,
    move = Palette.move,
    flame = Palette.flame,
    selectedBg = Palette.selectedBg,
    waterBg = Palette.waterBg,
    moveBg = Palette.moveBg,
    mood = Palette.mood,
    category = Palette.category,
    onMood = Palette.ink,
    noteBadgeText = Color(0xFFA46A00),
)

val DarkOrganizerColors = OrganizerColors(
    ink = Color(0xFFF2F0F8),
    soft = Color(0xFFA9A5C4),
    line = Color(0xFF36324F),
    paper = Color(0xFF17152B),
    wash = Color(0xFF221F3A),
    water = Color(0xFF56AAE8),
    move = Color(0xFF45BC89),
    flame = Color(0xFFFF8F4D),
    selectedBg = Color(0xFF353059),
    waterBg = Color(0xFF1D354D),
    moveBg = Color(0xFF1B3A2E),
    mood = listOf(
        Color(0xFF7278B0),
        Color(0xFF8C93C7),
        Color(0xFFD9D5E8),
        Color(0xFFFFD77A),
        Color(0xFFFFA94D),
    ),
    category = listOf(
        Color(0xFFFFA94D), // 0 laranja
        Color(0xFF4DA6E8), // 1 azul
        Color(0xFF42B883), // 2 verde
        Color(0xFF787EC0), // 3 índigo
        Color(0xFFEC728E), // 4 rosa
        Color(0xFFA289E3), // 5 violeta
        Color(0xFFF2C94C), // 6 amarelo
        Color(0xFF5EC4BA), // 7 verde-água
    ),
    onMood = Color(0xFF17152B),
    noteBadgeText = Color(0xFFFFCA58),
)

val LocalOrganizerColors = staticCompositionLocalOf { LightOrganizerColors }

fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.18f) Color(0xFF17152B) else Color.White
