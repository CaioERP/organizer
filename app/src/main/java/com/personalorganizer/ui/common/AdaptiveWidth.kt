package com.personalorganizer.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A partir desta largura (dp) a navegação principal vira um trilho lateral, como em tablets e dobráveis. */
const val WIDE_LAYOUT_MIN_DP = 600

/** Largura máxima do conteúdo: linhas de texto mais longas que isso cansam a leitura em telas largas. */
val CONTENT_MAX_WIDTH: Dp = 640.dp

fun usesNavigationRail(width: Dp): Boolean = width >= WIDE_LAYOUT_MIN_DP.dp
