package com.personalorganizer.feature.training.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.HistoryEntry
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Seção "Treinos" na página do dia, depois do check-in e antes do Cérebro. */
@Composable
fun WorkoutDaySection(
    day: LocalDate,
    container: AppContainer,
    onOpenSession: (Long) -> Unit,
) {
    var today by remember { mutableStateOf(container.logicalDay.today()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        today = container.logicalDay.today()
    }
    val isFuture = day.isAfter(today)
    val entries by remember(day, isFuture) {
        if (isFuture) flowOf(emptyList()) else container.history.observeOn(day)
    }.collectAsState(initial = emptyList())

    WorkoutDaySectionContent(
        entries = entries,
        timeOf = { millis -> container.logicalDay.timeOf(Instant.ofEpochMilli(millis)) },
        onOpenSession = onOpenSession,
    )
}

@Composable
internal fun WorkoutDaySectionContent(
    entries: List<HistoryEntry>,
    timeOf: (Long) -> LocalTime,
    onOpenSession: (Long) -> Unit,
) {
    if (entries.isEmpty()) return
    val colors = MaterialTheme.organizerColors

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.day_section_workouts),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = entries.size.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        entries.forEachIndexed { idx, entry ->
            val supporting = stringResource(
                R.string.day_section_workout_supporting,
                formatClockHHmm(timeOf(entry.startedAt)),
                formatWorkoutDuration(entry.startedAt, entry.endedAt),
            )
            ListItemRow(
                icon = OrganizerIcons.Dumbbell,
                title = entry.name,
                supportingAnnotated = numericDigits(supporting),
                onClick = { onOpenSession(entry.id) },
                trailing = {
                    Icon(
                        imageVector = OrganizerIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.soft,
                    )
                },
            )
            if (idx < entries.lastIndex) {
                HorizontalDivider(color = colors.line)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
    }
}
