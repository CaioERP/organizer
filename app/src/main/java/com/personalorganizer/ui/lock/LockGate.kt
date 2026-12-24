package com.personalorganizer.ui.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * Compõe [content] só com o app descoberto. Esconder por cima não basta: folhas, diálogos e menus abrem
 * janelas próprias, que ficariam acima da tela de bloqueio. O estado salvável do conteúdo (pilha de
 * navegação, tela atual, o que foi digitado) é guardado enquanto coberto e volta ao descobrir, inclusive
 * se o processo for recriado já bloqueado.
 */
@Composable
fun LockGate(covered: Boolean, content: @Composable () -> Unit) {
    val stateHolder = rememberSaveableStateHolder()
    if (!covered) {
        stateHolder.SaveableStateProvider(CONTENT_KEY) { content() }
    }
}

private const val CONTENT_KEY = "app"
