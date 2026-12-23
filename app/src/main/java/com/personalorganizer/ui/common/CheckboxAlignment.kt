package com.personalorganizer.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp

/** Recuo entre a borda da área de toque (48 dp) e o desenho da caixa de seleção (20 dp). */
private val CheckboxInset = 14.dp

/**
 * Faz a caixa de seleção que abre uma linha ficar alinhada à margem da tela: a linha começa
 * 14 dp antes da margem e ocupa 14 dp a mais, mantendo a área de toque de 48 dp.
 */
fun Modifier.alignCheckboxToMargin(): Modifier = layout { measurable, constraints ->
    val bleed = CheckboxInset.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = (constraints.minWidth + bleed).coerceAtMost(constraints.maxWidth + bleed),
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + bleed else constraints.maxWidth,
        ),
    )
    layout(constraints.constrainWidth(placeable.width - bleed), placeable.height) {
        placeable.placeRelative(-bleed, 0)
    }
}
