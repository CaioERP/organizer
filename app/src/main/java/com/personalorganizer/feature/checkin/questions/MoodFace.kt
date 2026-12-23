package com.personalorganizer.feature.checkin.questions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun MoodFace(
    level: Int,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val clamped = level.coerceIn(1, 5)
    val colors = MaterialTheme.organizerColors
    val bgColor = colors.mood[clamped - 1]
    val faceColor = contentColorOn(bgColor)
    val curves = floatArrayOf(-5f, -2.5f, 0f, 3f, 5.5f)
    val curve = curves[clamped - 1]

    Canvas(modifier = modifier.size(size)) {
        val scale = this.size.minDimension / 32f
        drawCircle(
            color = bgColor,
            radius = 15f * scale,
            center = Offset(16f * scale, 16f * scale),
        )
        drawCircle(
            color = faceColor,
            radius = 1.8f * scale,
            center = Offset(11.5f * scale, 13f * scale),
        )
        drawCircle(
            color = faceColor,
            radius = 1.8f * scale,
            center = Offset(20.5f * scale, 13f * scale),
        )

        val mouth = Path().apply {
            if (clamped == 3) {
                moveTo(11f * scale, 21.5f * scale)
                lineTo(21f * scale, 21.5f * scale)
            } else {
                val edgeY = (21f - curve / 2f) * scale
                val ctrlY = (21f + curve) * scale
                moveTo(10.5f * scale, edgeY)
                quadraticTo(16f * scale, ctrlY, 21.5f * scale, edgeY)
            }
        }
        drawPath(
            path = mouth,
            color = faceColor,
            style = Stroke(width = 2.2f * scale, cap = StrokeCap.Round),
        )
    }
}
