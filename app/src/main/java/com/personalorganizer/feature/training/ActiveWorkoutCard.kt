package com.personalorganizer.feature.training

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalorganizer.R
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.millisUntilNextWorkoutMinute
import com.personalorganizer.domain.workout.workoutMinutes
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.delay

data class ActiveWorkoutSummary(
    val id: Long,
    val name: String,
    val startedAt: Long,
    val lastActivityAt: Long,
    val lastConfirmedAt: Long?,
)

fun WorkoutSession.toActiveWorkoutSummary(): ActiveWorkoutSummary = ActiveWorkoutSummary(
    id = id,
    name = name,
    startedAt = startedAt,
    lastActivityAt = lastActivityAt,
    lastConfirmedAt = exercises.flatMap { it.sets }.mapNotNull { it.confirmedAt }.maxOrNull(),
)

@Composable
fun ActiveWorkoutCard(
    workout: ActiveWorkoutSummary,
    nowMillis: () -> Long,
    filledButton: Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    val elapsedMinutes = rememberCardElapsedMinutes(workout.startedAt, nowMillis)
    val elapsedText = stringResource(R.string.session_elapsed, elapsedMinutes)

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            if (filledButton) {
                Text(
                    text = stringResource(R.string.training_active_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.soft,
                )
                Text(
                    text = workout.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.ink,
                )
                Text(
                    text = numericDigits(elapsedText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
                Button(
                    onClick = onContinue,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.action,
                        contentColor = colors.onAction,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.training_continue))
                }
            } else {
                Text(
                    text = stringResource(R.string.training_active_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Text(
                    text = numericDigits(stringResource(R.string.training_active_meta, workout.name, elapsedText)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
                OrganizerOutlinedButton(
                    onClick = onContinue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.training_continue))
                }
            }
        }
    }
}

@Composable
private fun rememberCardElapsedMinutes(startedAt: Long, nowMillis: () -> Long): Int {
    val owner = LocalLifecycleOwner.current
    var minutes by remember(startedAt) {
        mutableIntStateOf(workoutMinutes(startedAt, nowMillis()))
    }
    LaunchedEffect(startedAt, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = nowMillis()
                minutes = workoutMinutes(startedAt, now)
                delay(millisUntilNextWorkoutMinute((now - startedAt).coerceAtLeast(0L)))
            }
        }
    }
    return minutes
}
