package com.personalorganizer.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

/**
 * Linha que se resolve deslizando: para a direita confirma (concluir, marcar como pago), para a
 * esquerda apaga. Passe `null` no lado que não se aplica. As mesmas ações ficam disponíveis como
 * ações de acessibilidade, para quem não desliza.
 *
 * A linha sai da composição quando a ação entra na fila ([PendingActionQueue.hidden]); por isso quem
 * chama deve envolver cada item em `key(id)`, para o estado do gesto não passar para o vizinho.
 */
@Composable
fun SwipeRow(
    onSwipeRight: (() -> Unit)?,
    onSwipeLeft: (() -> Unit)?,
    rightLabel: String,
    leftLabel: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val confirmHaptic = rememberConfirmHaptic()
    val currentRight = rememberUpdatedState(onSwipeRight)
    val currentLeft = rememberUpdatedState(onSwipeLeft)
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> currentRight.value?.let {
                    confirmHaptic()
                    it()
                    true
                } ?: false
                SwipeToDismissBoxValue.EndToStart -> currentLeft.value?.let {
                    it()
                    true
                } ?: false
                SwipeToDismissBoxValue.Settled -> false
            }
        },
    )

    SwipeToDismissBox(
        state = state,
        modifier = modifier.semantics {
            customActions = listOfNotNull(
                onSwipeRight?.let { action ->
                    CustomAccessibilityAction(rightLabel) {
                        action()
                        true
                    }
                },
                onSwipeLeft?.let { action ->
                    CustomAccessibilityAction(leftLabel) {
                        action()
                        true
                    }
                },
            )
        },
        enableDismissFromStartToEnd = onSwipeRight != null,
        enableDismissFromEndToStart = onSwipeLeft != null,
        backgroundContent = {
            val direction = state.dismissDirection
            val background: Color
            val icon = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                background = colors.positive
                OrganizerIcons.Check
            } else {
                background = colors.alert
                OrganizerIcons.Delete
            }
            val alignment = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                Alignment.CenterStart
            } else {
                Alignment.CenterEnd
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (direction == SwipeToDismissBoxValue.Settled) Color.Transparent else background)
                    .padding(horizontal = Space.l),
                contentAlignment = alignment,
            ) {
                if (direction != SwipeToDismissBoxValue.Settled) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColorOn(background),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
    ) {
        // Opaca: senão o fundo colorido apareceria através da linha enquanto ela desliza.
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            content()
        }
    }
}
