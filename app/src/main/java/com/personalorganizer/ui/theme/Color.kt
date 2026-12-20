package com.personalorganizer.ui.theme

import androidx.compose.ui.graphics.Color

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
