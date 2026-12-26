package com.personalorganizer.feature.training.builder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.ui.common.NumberStepper
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.launch

const val MIN_SETS = 1
const val MAX_SETS = 20
const val MIN_WARMUP_SETS = 0
const val MAX_WARMUP_SETS = 10
const val MIN_REPS = 1
const val MAX_REPS = 100
const val MIN_TARGET_SECONDS = 5
const val MAX_TARGET_SECONDS = 7_200
const val TIME_STEP_SECONDS = 5
const val CARDIO_STEP_SECONDS = 60
const val MIN_ITEM_REST_SECONDS = 0
const val MAX_ITEM_REST_SECONDS = 600
const val ITEM_REST_STEP_SECONDS = 15

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutItemSheet(
    item: WorkoutItem,
    isFirstOfSuperset: Boolean,
    onDismiss: () -> Unit,
    onSave: (WorkoutTarget) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.organizerColors
    val type = item.exercise.type
    val usesReps = type == ExerciseType.LOAD_REPS || type == ExerciseType.BODYWEIGHT
    val timeStep = if (type == ExerciseType.CARDIO) CARDIO_STEP_SECONDS else TIME_STEP_SECONDS

    val initialSets = item.target.sets.coerceIn(MIN_SETS, MAX_SETS)
    val initialWarmupSets = item.target.warmupSets.coerceIn(MIN_WARMUP_SETS, MAX_WARMUP_SETS)
    val initialRepsMin = (item.target.repsMin ?: 8).coerceIn(MIN_REPS, MAX_REPS)
    val initialRepsMax = (item.target.repsMax ?: 12).coerceIn(MIN_REPS, MAX_REPS)
    val initialSeconds = (item.target.seconds ?: if (type == ExerciseType.CARDIO) 1_200 else 30)
        .coerceIn(MIN_TARGET_SECONDS, MAX_TARGET_SECONDS)
    val initialRestSeconds = item.target.restSeconds.coerceIn(MIN_ITEM_REST_SECONDS, MAX_ITEM_REST_SECONDS)

    var sets by rememberSaveable(item.id) { mutableIntStateOf(initialSets) }
    var warmupSets by rememberSaveable(item.id) { mutableIntStateOf(initialWarmupSets) }
    var repsMin by rememberSaveable(item.id) { mutableIntStateOf(initialRepsMin) }
    var repsMax by rememberSaveable(item.id) { mutableIntStateOf(initialRepsMax) }
    var seconds by rememberSaveable(item.id) { mutableIntStateOf(initialSeconds) }
    var restSeconds by rememberSaveable(item.id) { mutableIntStateOf(initialRestSeconds) }
    var rangeError by rememberSaveable(item.id) { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable(item.id) { mutableStateOf(false) }

    val dirty = sets != initialSets ||
        warmupSets != initialWarmupSets ||
        (usesReps && (repsMin != initialRepsMin || repsMax != initialRepsMax)) ||
        (!usesReps && seconds != initialSeconds) ||
        (!isFirstOfSuperset && restSeconds != initialRestSeconds)

    ModalBottomSheet(
        onDismissRequest = {
            if (dirty) {
                confirmDiscard = true
                // A folha já saiu da tela quando este aviso chega: volta com o que foi editado.
                scope.launch { sheetState.show() }
            } else {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Text(
                text = item.exercise.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )

            NumberStepper(
                label = stringResource(R.string.workout_item_sets),
                valueText = sets.toString(),
                onDecrease = { sets = (sets - 1).coerceAtLeast(MIN_SETS) },
                onIncrease = { sets = (sets + 1).coerceAtMost(MAX_SETS) },
                canDecrease = sets > MIN_SETS,
                canIncrease = sets < MAX_SETS,
            )

            NumberStepper(
                label = stringResource(R.string.workout_item_warmup),
                valueText = warmupSets.toString(),
                onDecrease = { warmupSets = (warmupSets - 1).coerceAtLeast(MIN_WARMUP_SETS) },
                onIncrease = { warmupSets = (warmupSets + 1).coerceAtMost(MAX_WARMUP_SETS) },
                canDecrease = warmupSets > MIN_WARMUP_SETS,
                canIncrease = warmupSets < MAX_WARMUP_SETS,
            )

            if (usesReps) {
                NumberStepper(
                    label = stringResource(R.string.workout_item_reps_min),
                    valueText = repsMin.toString(),
                    onDecrease = {
                        repsMin = (repsMin - 1).coerceAtLeast(MIN_REPS)
                        rangeError = repsMin > repsMax
                    },
                    onIncrease = {
                        repsMin = (repsMin + 1).coerceAtMost(MAX_REPS)
                        rangeError = repsMin > repsMax
                    },
                    canDecrease = repsMin > MIN_REPS,
                    canIncrease = repsMin < MAX_REPS,
                    error = if (rangeError) stringResource(R.string.workout_item_min_above_max) else null,
                )
                NumberStepper(
                    label = stringResource(R.string.workout_item_reps_max),
                    valueText = repsMax.toString(),
                    onDecrease = {
                        repsMax = (repsMax - 1).coerceAtLeast(MIN_REPS)
                        rangeError = repsMin > repsMax
                    },
                    onIncrease = {
                        repsMax = (repsMax + 1).coerceAtMost(MAX_REPS)
                        rangeError = repsMin > repsMax
                    },
                    canDecrease = repsMax > MIN_REPS,
                    canIncrease = repsMax < MAX_REPS,
                )
            } else {
                NumberStepper(
                    label = stringResource(R.string.workout_item_time),
                    valueText = formatDuration(seconds),
                    // Anda para o múltiplo vizinho: o piso de 5 s não desalinha os minutos do cardio.
                    onDecrease = { seconds = ((seconds - 1) / timeStep * timeStep).coerceAtLeast(MIN_TARGET_SECONDS) },
                    onIncrease = { seconds = ((seconds / timeStep + 1) * timeStep).coerceAtMost(MAX_TARGET_SECONDS) },
                    canDecrease = seconds > MIN_TARGET_SECONDS,
                    canIncrease = seconds < MAX_TARGET_SECONDS,
                )
            }

            if (isFirstOfSuperset) {
                Text(
                    text = stringResource(R.string.workout_item_superset_rest_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.organizerColors.soft,
                )
            } else {
                NumberStepper(
                    label = stringResource(R.string.workout_item_rest),
                    valueText = if (restSeconds == 0) {
                        stringResource(R.string.exercise_rest_none)
                    } else {
                        formatDuration(restSeconds)
                    },
                    onDecrease = { restSeconds = (restSeconds - ITEM_REST_STEP_SECONDS).coerceAtLeast(MIN_ITEM_REST_SECONDS) },
                    onIncrease = { restSeconds = (restSeconds + ITEM_REST_STEP_SECONDS).coerceAtMost(MAX_ITEM_REST_SECONDS) },
                    canDecrease = restSeconds > MIN_ITEM_REST_SECONDS,
                    canIncrease = restSeconds < MAX_ITEM_REST_SECONDS,
                )
            }

            Button(
                onClick = {
                    if (usesReps && repsMin > repsMax) {
                        rangeError = true
                        return@Button
                    }
                    onSave(
                        WorkoutTarget(
                            sets = sets,
                            warmupSets = warmupSets,
                            repsMin = if (usesReps) repsMin else null,
                            repsMax = if (usesReps) repsMax else null,
                            seconds = if (usesReps) null else seconds,
                            restSeconds = restSeconds,
                        ),
                    )
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.s, bottom = Space.m)
                    .heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.workout_item_save))
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.exercise_discard_title)) },
            text = { Text(stringResource(R.string.exercise_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onDismiss()
                    },
                ) {
                    Text(stringResource(R.string.exercise_discard_action), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.exercise_keep_editing))
                }
            },
        )
    }
}
