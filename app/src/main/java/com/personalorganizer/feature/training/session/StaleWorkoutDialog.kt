package com.personalorganizer.feature.training.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class StaleWorkoutInfo(
    val id: Long,
    val timeMillis: Long,
    val lastConfirmedAt: Long?,
) {
    val hasConfirmedSets: Boolean get() = lastConfirmedAt != null
}

fun WorkoutSession.toStaleWorkoutInfo(): StaleWorkoutInfo {
    val lastConfirmed = exercises.flatMap { it.sets }.mapNotNull { it.confirmedAt }.maxOrNull()
    return StaleWorkoutInfo(
        id = id,
        timeMillis = lastConfirmed ?: lastActivityAt,
        lastConfirmedAt = lastConfirmed,
    )
}

fun formatStaleTime(timeMillis: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(timeMillis)
        .atZone(zone)
        .toLocalTime()
        .format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
fun StaleWorkoutDialog(
    info: StaleWorkoutInfo,
    zone: ZoneId,
    busy: Boolean,
    saveFailed: Boolean,
    onFinishAtLastSet: () -> Unit,
    onContinue: () -> Unit,
    onDiscard: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val localTime = Instant.ofEpochMilli(info.timeMillis).atZone(zone).toLocalTime()
    val timeText = formatStaleTime(info.timeMillis, zone)
    val titleRes = if (localTime.hour == 1) R.string.stale_workout_title_one else R.string.stale_workout_title

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(numericDigits(stringResource(titleRes, timeText)))
        },
        // Texto e botões vão juntos no corpo, que rola: com fonte grande ou em paisagem nada fica cortado.
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                if (saveFailed) {
                    Text(
                        text = stringResource(R.string.session_save_failed),
                        color = colors.alert,
                    )
                    Button(
                        onClick = onRetry,
                        enabled = !busy,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.action,
                            contentColor = colors.onAction,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.session_retry))
                    }
                }
                val lastConfirmed = info.lastConfirmedAt
                if (lastConfirmed != null) {
                    Button(
                        onClick = onFinishAtLastSet,
                        enabled = !busy,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.action,
                            contentColor = colors.onAction,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.stale_finish_at_time))
                    }
                }
                OrganizerOutlinedButton(
                    onClick = onContinue,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.stale_continue))
                }
                TextButton(
                    onClick = onDiscard,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.finish_discard_confirm), color = colors.alert)
                }
            }
        },
        confirmButton = {},
    )
}
