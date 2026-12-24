package com.personalorganizer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.theme.organizerColors

/**
 * Botão de contorno do app, com a borda em `outline` (≥ 3:1): a borda padrão do Material usa a cor das
 * linhas divisórias e quase não aparece. O tamanho é de quem chama (largura total, altura mínima etc.).
 */
@Composable
fun OrganizerOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val outline = MaterialTheme.organizerColors.outline
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
        // 0,38 é a opacidade de componente desabilitado do Material.
        border = BorderStroke(1.5.dp, if (enabled) outline else outline.copy(alpha = 0.38f)),
        content = content,
    )
}
