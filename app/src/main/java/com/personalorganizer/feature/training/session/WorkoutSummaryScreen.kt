package com.personalorganizer.feature.training.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.domain.workout.volumeGrams
import com.personalorganizer.domain.workout.workoutMinutes
import com.personalorganizer.feature.training.history.formatVolumeKg
import com.personalorganizer.feature.training.history.formatWorkoutDuration
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.flow.map

data class SessionRecord(
    val exerciseName: String,
    val kind: RecordKind,
    val values: SetValues,
)

data class WorkoutSummaryData(
    val durationMinutes: Int,
    val volumeGrams: Long,
    val records: List<SessionRecord>,
)

fun summaryOf(session: WorkoutSession): WorkoutSummaryData {
    val end = session.endedAt ?: session.lastActivityAt
    val durationMinutes = workoutMinutes(session.startedAt, end)
    val records = session.exercises.mapNotNull { exercise ->
        val recordMap = recordsOf(exercise)
        if (recordMap.isEmpty()) return@mapNotNull null
        val bestSet = exercise.sets
            .withIndex()
            .filter { (_, set) -> set.id in recordMap }
            .maxWithOrNull(
                compareBy<IndexedValue<SessionSet>> { recordMap[it.value.id] == RecordKind.DISTANCE }
                    .thenBy { it.value.confirmedAt ?: 0L }
                    .thenBy { it.index },
            )
            ?.value
            ?: return@mapNotNull null
        SessionRecord(
            exerciseName = exercise.name,
            kind = recordMap.getValue(bestSet.id),
            values = bestSet.values,
        )
    }
    return WorkoutSummaryData(
        durationMinutes = durationMinutes,
        volumeGrams = volumeGrams(session),
        records = records,
    )
}

private sealed interface SummaryLoadState {
    data object Loading : SummaryLoadState
    data object Missing : SummaryLoadState
    data class Ready(val name: String, val data: WorkoutSummaryData) : SummaryLoadState
}

@Composable
fun WorkoutSummaryScreen(
    sessionId: Long,
    container: AppContainer,
    onDone: () -> Unit,
    skippedSets: Int = 0,
) {
    val loadState by remember(sessionId, container) {
        container.sessions.observeSession(sessionId).map { session ->
            if (session == null || session.endedAt == null) {
                SummaryLoadState.Missing
            } else {
                SummaryLoadState.Ready(session.name, summaryOf(session))
            }
        }
    }.collectAsState(initial = SummaryLoadState.Loading)

    var closed by rememberSaveable { mutableStateOf(false) }
    val finishOnce: () -> Unit = {
        if (!closed) {
            closed = true
            onDone()
        }
    }

    LaunchedEffect(loadState) {
        if (loadState is SummaryLoadState.Missing) finishOnce()
    }

    when (val current = loadState) {
        SummaryLoadState.Loading, SummaryLoadState.Missing -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )
        }
        is SummaryLoadState.Ready -> {
            WorkoutSummaryContent(
                data = current.data,
                workoutName = current.name,
                skippedSets = skippedSets,
                onDone = finishOnce,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutSummaryContent(
    data: WorkoutSummaryData,
    workoutName: String?,
    skippedSets: Int = 0,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    var submitted by rememberSaveable { mutableStateOf(false) }
    val triggerDone = {
        if (!submitted) {
            submitted = true
            onDone()
        }
    }
    BackHandler(onBack = triggerDone)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Space.l, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(colors.highlight),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrganizerIcons.Check,
                    contentDescription = null,
                    tint = contentColorOn(colors.highlight),
                    modifier = Modifier.size(36.dp),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text(
                    text = stringResource(R.string.summary_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                )
                if (!workoutName.isNullOrBlank()) {
                    Text(
                        text = workoutName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.soft,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xxl, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                SummaryMetric(
                    label = stringResource(R.string.summary_duration_label),
                    value = formatWorkoutDuration(data.durationMinutes),
                )
                if (data.volumeGrams > 0L) {
                    SummaryMetric(
                        label = stringResource(R.string.summary_volume_label),
                        value = formatVolumeKg(data.volumeGrams),
                    )
                }
            }

            if (skippedSets > 0) {
                Text(
                    text = numericDigits(
                        pluralStringResource(R.plurals.summary_skipped_sets, skippedSets, skippedSets),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                    textAlign = TextAlign.Center,
                )
            }

            if (data.records.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    SectionTitle(text = stringResource(R.string.summary_records_title))
                    data.records.forEach { record ->
                        SummaryRecordRow(record)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(Space.m))

        Button(
            onClick = triggerDone,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.action,
                contentColor = colors.onAction,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Text(
                text = stringResource(R.string.summary_done),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    val colors = MaterialTheme.organizerColors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.soft,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.merge(OrganizerTextStyles.numeric),
            color = colors.ink,
        )
    }
}

@Composable
private fun SummaryRecordRow(record: SessionRecord) {
    val colors = MaterialTheme.organizerColors
    val type = inferExerciseType(record.kind, record.values)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(colors.highlight),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrganizerIcons.Star,
                    contentDescription = null,
                    tint = contentColorOn(colors.highlight),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text(
                    text = record.exerciseName,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = colors.ink,
                )
                Text(
                    text = numericDigits("${setText(type, record.values)}, ${recordText(record.kind)}"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
            }
        }
    }
}

private fun inferExerciseType(kind: RecordKind, values: SetValues): ExerciseType = when (kind) {
    RecordKind.LOAD -> ExerciseType.LOAD_REPS
    RecordKind.REPS -> if (values.loadGrams != null) ExerciseType.LOAD_REPS else ExerciseType.BODYWEIGHT
    RecordKind.TIME -> if (values.distanceMeters != null) ExerciseType.CARDIO else ExerciseType.TIME
    RecordKind.DISTANCE -> ExerciseType.CARDIO
}
