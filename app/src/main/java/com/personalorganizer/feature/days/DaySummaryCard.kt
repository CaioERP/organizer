package com.personalorganizer.feature.days

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.feature.today.formatLongDate
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate

/** Cartão que aparece sob o calendário quando um dia está selecionado. */
@Composable
fun DaySummaryCard(
    summary: DaySummary,
    today: LocalDate,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Text(
                text = formatLongDate(summary.date, includeYear = summary.date.year != today.year),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(Space.s))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                val mood = summary.moodLevel
                if (mood != null) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(colors.mood[(mood - 1).coerceIn(0, 4)]),
                    )
                    Text(
                        text = moodLabel(mood),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.soft,
                    )
                }
                Text(
                    text = if (summary.total > 0) {
                        stringResource(R.string.days_summary_habits, summary.answered, summary.total)
                    } else {
                        stringResource(R.string.days_summary_no_checkin)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.soft,
                )
            }
            if (summary.items.isNotEmpty()) {
                Spacer(modifier = Modifier.height(Space.s))
                summary.items.forEach { title ->
                    ListItemRow(icon = OrganizerIcons.Note, title = title)
                }
            }
            Spacer(modifier = Modifier.height(Space.xs))
            TextButton(
                onClick = onOpen,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = stringResource(R.string.days_summary_open),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.action,
                )
            }
        }
    }
}

@Composable
private fun moodLabel(level: Int): String = stringResource(
    when (level.coerceIn(1, 5)) {
        1 -> R.string.days_legend_terrible
        2 -> R.string.days_legend_bad
        3 -> R.string.days_legend_normal
        4 -> R.string.days_legend_good
        else -> R.string.days_legend_great
    },
)
