package com.personalorganizer.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween as composeTween

/**
 * Tokens de movimento: três durações e uma curva de entrada.
 * Fora deste arquivo, nenhuma animação usa duração literal.
 */
object Motion {
    const val SHORT = 120
    const val MEDIUM = 220
    const val LONG = 320

    val enter: Easing = EaseOutCubic

    fun <T> tween(ms: Int): TweenSpec<T> = composeTween(durationMillis = ms, easing = enter)
}
