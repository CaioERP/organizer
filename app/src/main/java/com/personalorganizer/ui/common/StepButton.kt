package com.personalorganizer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.theme.organizerColors

/** Botão circular com borda `outline` para aumentar ou diminuir um valor. */
@Composable
fun StepButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 56.dp,
) {
    val outline = MaterialTheme.organizerColors.outline
    val borderColor = if (enabled) outline else outline.copy(alpha = 0.38f)
    val tint = if (enabled) MaterialTheme.colorScheme.onBackground else outline.copy(alpha = 0.38f)
    OrganizerIconButton(
        icon = icon,
        contentDescription = description,
        onClick = onClick,
        enabled = enabled,
        size = size,
        tint = tint,
        modifier = modifier.border(BorderStroke(1.5.dp, borderColor), CircleShape),
    )
}
