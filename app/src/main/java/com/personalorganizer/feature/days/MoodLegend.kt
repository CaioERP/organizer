package com.personalorganizer.feature.days

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@StringRes
internal fun moodLabelRes(level: Int): Int = when (level.coerceIn(1, 5)) {
    1 -> R.string.days_legend_terrible
    2 -> R.string.days_legend_bad
    3 -> R.string.days_legend_normal
    4 -> R.string.days_legend_good
    else -> R.string.days_legend_great
}

/** Legenda dos cinco níveis de humor e de dias sem registro. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodLegend(
    modifier: Modifier = Modifier,
    extra: @Composable FlowRowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        for (level in 1..5) {
            LegendSwatch(
                color = colors.mood[level - 1],
                label = stringResource(moodLabelRes(level)),
            )
        }
        LegendOutlineSwatch(
            borderColor = colors.line,
            label = stringResource(R.string.days_legend_no_record),
        )
        extra()
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(MaterialTheme.shapes.small)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendOutlineSwatch(borderColor: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, borderColor, MaterialTheme.shapes.small),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
