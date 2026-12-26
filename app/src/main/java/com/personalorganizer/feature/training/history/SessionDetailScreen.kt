package com.personalorganizer.feature.training.history

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.domain.workout.volumeGrams
import com.personalorganizer.feature.today.formatLongDate
import com.personalorganizer.feature.training.session.SetRow
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionDetailScreen(
    sessionId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenExercise: ((Long) -> Unit)? = null,
    onDeleted: ((Long) -> Unit)? = null,
    confirmDelete: () -> Boolean = { false },
) {
    val sessionState by produceState<Pair<Boolean, WorkoutSession?>>(
        initialValue = false to null,
        key1 = sessionId,
    ) {
        container.sessions.observeSession(sessionId).collect { loadedSession ->
            value = true to loadedSession
        }
    }
    val (loaded, session) = sessionState
    var popped by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnBack by rememberUpdatedState(onBack)
    val inComposition = remember { AtomicBoolean(true) }

    DisposableEffect(Unit) {
        inComposition.set(true)
        onDispose { inComposition.set(false) }
    }

    fun backOnce() {
        if (!popped) {
            popped = true
            currentOnBack()
        }
    }

    fun performDelete() {
        if (popped || deleting) return
        if (onDeleted != null) {
            popped = true
            onDeleted(sessionId)
            return
        }
        deleting = true
        deleteFailed = false
        container.appScope.launch {
            val deleted = try {
                withContext(NonCancellable) { container.history.delete(sessionId) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("SessionDetail", "Falha ao apagar treino", e)
                false
            }
            withContext(Dispatchers.Main.immediate) {
                if (!inComposition.get()) return@withContext
                deleting = false
                if (deleted) {
                    backOnce()
                } else {
                    deleteFailed = true
                }
            }
        }
    }

    val deleteFailedText = stringResource(R.string.history_delete_failed)
    LaunchedEffect(deleteFailed) {
        if (deleteFailed) {
            try {
                snackbarHostState.showSnackbar(deleteFailedText)
            } finally {
                deleteFailed = false
            }
        }
    }

    LaunchedEffect(loaded, session) {
        if (loaded && (session == null || session.endedAt == null) && !popped) {
            popped = true
            currentOnBack()
        }
    }

    val colors = MaterialTheme.organizerColors
    val today = container.logicalDay.today()
    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = ::backOnce,
                )
                ScreenTitle(
                    text = session?.name.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (session != null && session.endedAt != null) {
                    TextButton(
                        onClick = onEdit,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.history_edit))
                    }
                    Box {
                        OrganizerIconButton(
                            icon = OrganizerIcons.More,
                            contentDescription = stringResource(R.string.action_more),
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.history_delete), color = colors.alert) },
                                onClick = {
                                    menuOpen = false
                                    if (confirmDelete()) {
                                        confirmingDelete = true
                                    } else {
                                        performDelete()
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (session != null && session.endedAt != null) {
                val endedAt = session.endedAt
                val startTime = container.logicalDay.timeOf(Instant.ofEpochMilli(session.startedAt))
                val endTime = container.logicalDay.timeOf(Instant.ofEpochMilli(endedAt))
                val volume = remember(session) { volumeGrams(session) }
                val durationText = formatWorkoutDuration(session.startedAt, endedAt)
                val dateText = formatLongDate(session.day, includeYear = session.day.year != today.year)
                val timeRangeText = stringResource(
                    R.string.history_time_range,
                    formatClockHHmm(startTime),
                    formatClockHHmm(endTime),
                )

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Space.screen,
                        end = Space.screen,
                        top = Space.xs,
                        bottom = Space.xxxl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    item(key = "header_meta") {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                            Text(
                                text = numericDigits(dateText),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.ink,
                            )
                            Text(
                                text = numericDigits(timeRangeText),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.soft,
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = Space.s),
                                horizontalArrangement = Arrangement.spacedBy(Space.xl),
                                verticalArrangement = Arrangement.spacedBy(Space.s),
                            ) {
                                SummaryMetric(
                                    label = stringResource(R.string.history_duration_label),
                                    value = durationText,
                                )
                                if (volume > 0L) {
                                    SummaryMetric(
                                        label = stringResource(R.string.history_volume_label),
                                        value = formatVolumeKg(volume),
                                    )
                                }
                            }
                        }
                    }

                    items(session.exercises, key = { it.id }) { exercise ->
                        DetailExerciseCard(
                            exercise = exercise,
                            onOpenExercise = onOpenExercise,
                        )
                    }
                }
            }
        }
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.history_delete_confirm_title)) },
            text = { Text(stringResource(R.string.history_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDelete = false
                        performDelete()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.history_delete), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmingDelete = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    val colors = MaterialTheme.organizerColors
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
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
private fun DetailExerciseCard(
    exercise: SessionExercise,
    onOpenExercise: ((Long) -> Unit)?,
) {
    val colors = MaterialTheme.organizerColors
    val records = remember(exercise) { recordsOf(exercise) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (onOpenExercise != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onOpenExercise(exercise.exerciseId) }
                        .padding(start = Space.l, end = Space.m, top = Space.m, bottom = Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    Text(
                        text = exercise.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Icon(
                        imageVector = OrganizerIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.soft,
                    )
                }
            } else {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.s)
                        .semantics { heading() },
                )
            }

            exercise.sets.forEachIndexed { index, set ->
                if (index > 0) HorizontalDivider(color = colors.line)
                val position = detailPositionOf(exercise, set)
                val label = if (position.warmup) {
                    stringResource(R.string.session_warmup_short, position.number)
                } else {
                    position.number.toString()
                }
                val spokenLabel = stringResource(
                    if (position.warmup) R.string.session_warmup_spoken else R.string.session_set_spoken,
                    position.number,
                )
                SetRow(
                    label = label,
                    spokenLabel = spokenLabel,
                    type = exercise.type,
                    values = set.values,
                    confirmed = true,
                    record = records[set.id],
                )
            }
        }
    }
}

private data class DetailSetPosition(val warmup: Boolean, val number: Int)

private fun detailPositionOf(exercise: SessionExercise, set: SessionSet): DetailSetPosition {
    val same = exercise.sets.filter { it.warmup == set.warmup }
    return DetailSetPosition(set.warmup, same.indexOfFirst { it.id == set.id } + 1)
}
