package com.personalorganizer.feature.training.history

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.repo.SaveDraftResult
import com.personalorganizer.data.repo.SessionDraft
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.feature.brain.formatShortDayMonth
import com.personalorganizer.feature.training.session.CardioDistanceField
import com.personalorganizer.feature.training.session.CardioTimeFields
import com.personalorganizer.feature.training.session.FieldErrorKind
import com.personalorganizer.feature.training.session.LOAD_LENGTH
import com.personalorganizer.feature.training.session.REPS_LENGTH
import com.personalorganizer.feature.training.session.SetEditorHeader
import com.personalorganizer.feature.training.session.TimedTargetRow
import com.personalorganizer.feature.training.session.ValueRow
import com.personalorganizer.feature.training.session.errorText
import com.personalorganizer.feature.training.session.loadFieldDescription
import com.personalorganizer.feature.training.session.repsFieldDescription
import com.personalorganizer.ui.common.DayPickerDialog
import com.personalorganizer.ui.common.ExactTimePickerDialog
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun SessionEditorScreen(
    sessionId: Long,
    container: AppContainer,
    onClose: () -> Unit,
    onAddExercises: () -> Unit = {},
    pickedExerciseIds: List<Long> = emptyList(),
    onConsumePickedExercises: () -> Unit = {},
    saveDraft: (suspend (SessionDraft) -> SaveDraftResult)? = null,
    loadDraft: (suspend (Long) -> SessionDraft?)? = null,
    loadExercise: (suspend (Long) -> Exercise?)? = null,
) {
    val vm: SessionEditorViewModel = viewModel(
        key = "session_editor_$sessionId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>,
                extras: androidx.lifecycle.viewmodel.CreationExtras,
            ): T = SessionEditorViewModel(
                sessionId = sessionId,
                history = container.history,
                sessions = container.sessions,
                exercises = container.exercises,
                logicalDay = container.logicalDay,
                savedStateHandle = extras.createSavedStateHandle(),
                saveDraft = saveDraft ?: container.history::save,
                loadDraft = loadDraft ?: container.history::draftOf,
                loadExercise = loadExercise ?: container.exercises::get,
            ) as T
        },
    )
    var savedJson by rememberSaveable(sessionId) { mutableStateOf<String?>(null) }
    LaunchedEffect(vm, savedJson) {
        val snapshot = savedJson
        if (snapshot != null) {
            vm.restoreFromJson(snapshot)
        }
    }
    val snapshot by vm.snapshotJson.collectAsState()
    LaunchedEffect(snapshot) {
        if (snapshot != null) {
            savedJson = snapshot
        }
    }

    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var closing by remember { mutableStateOf(false) }

    fun closeOnce() {
        if (!closing) {
            closing = true
            onClose()
        }
    }

    LaunchedEffect(pickedExerciseIds) {
        if (pickedExerciseIds.isNotEmpty()) {
            // Os ids só saem da fila depois que o exercício entrou no rascunho.
            vm.addExercises(pickedExerciseIds) { onConsumePickedExercises() }
        }
    }

    LaunchedEffect(state.closed, state.gone) {
        if (state.gone) {
            Toast.makeText(context, R.string.history_session_gone, Toast.LENGTH_SHORT).show()
            closeOnce()
        } else if (state.closed) {
            closeOnce()
        }
    }

    SessionEditorContent(
        state = state,
        onBack = ::closeOnce,
        onDayChange = vm::setDay,
        onStartChange = vm::setStart,
        onEndChange = vm::setEnd,
        onLoadChange = vm::typeLoad,
        onRepsChange = vm::typeReps,
        onStepLoad = vm::stepLoad,
        onStepReps = vm::stepReps,
        onStepTime = vm::stepTime,
        onShowLoad = vm::showLoad,
        onMinutesChange = vm::typeMinutes,
        onSecondsChange = vm::typeSeconds,
        onDistanceChange = vm::typeDistance,
        onAddSet = { key -> vm.addSet(key, warmup = false) },
        onAddWarmup = { key -> vm.addSet(key, warmup = true) },
        onRemoveSet = vm::removeSet,
        onRemoveExercise = vm::removeExercise,
        onAddExercises = {
            if (state.addFailed) {
                vm.discardFailedAdd()
                onConsumePickedExercises()
            }
            onAddExercises()
        },
        onRetryAdd = { vm.retryAddExercises { onConsumePickedExercises() } },
        onSave = { vm.save(::closeOnce) },
        onRetryLoad = vm::retryLoad,
        onFocusHandled = vm::focusHandled,
    )
}

@Composable
internal fun SessionEditorContent(
    state: SessionEditorUiState,
    onBack: () -> Unit,
    onDayChange: (LocalDate) -> Unit,
    onStartChange: (LocalTime) -> Unit,
    onEndChange: (LocalTime) -> Unit,
    onLoadChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onStepLoad: (String, Boolean) -> Unit,
    onStepReps: (String, Boolean) -> Unit,
    onStepTime: (String, Boolean) -> Unit,
    onShowLoad: (String) -> Unit,
    onMinutesChange: (String, String) -> Unit,
    onSecondsChange: (String, String) -> Unit,
    onDistanceChange: (String, String) -> Unit,
    onAddSet: (String) -> Unit,
    onAddWarmup: (String) -> Unit,
    onRemoveSet: (String) -> Unit,
    onRemoveExercise: (String) -> Unit,
    onAddExercises: () -> Unit,
    onRetryAdd: () -> Unit = {},
    onSave: () -> Unit,
    onRetryLoad: () -> Unit = {},
    onFocusHandled: () -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val editable = !state.saving
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showStartPicker by rememberSaveable { mutableStateOf(false) }
    var showEndPicker by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    fun attemptBack() {
        if (state.saving) return
        if (state.dirty) {
            confirmDiscard = true
        } else {
            onBack()
        }
    }

    // Sempre ligado com o treino aberto: durante o salvamento o Voltar é engolido em vez de fechar a tela.
    BackHandler(enabled = state.loaded, onBack = ::attemptBack)

    // A linha do erro pode estar fora da tela: leva a lista até ela; o campo pega o foco ao entrar.
    LaunchedEffect(state.focus) {
        val target = state.focus ?: return@LaunchedEffect
        val index = when (target) {
            EditorFocus.Date, EditorFocus.Start, EditorFocus.End -> 0
            is EditorFocus.SetField -> state.exercises
                .indexOfFirst { ex -> ex.sets.any { it.key == target.setKey } }
                .takeIf { it >= 0 }
                ?.let { it + 1 }
        } ?: return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val fullyTopVisible = visible != null && visible.offset >= 0 &&
            (visible.offset + visible.size <= listState.layoutInfo.viewportEndOffset)
        if (index == 0 || !fullyTopVisible) {
            listState.scrollToItem(index)
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = ::attemptBack,
                )
                ScreenTitle(
                    text = state.workoutName.ifEmpty { stringResource(R.string.history_edit_title) },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Space.screen, vertical = Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    if (state.addFailed) {
                        RetryBanner(
                            message = stringResource(R.string.history_add_failed),
                            onRetry = onRetryAdd,
                        )
                    }
                    if (state.saveFailed) {
                        RetryBanner(
                            message = stringResource(R.string.session_save_failed),
                            onRetry = {
                                focusManager.clearFocus()
                                onSave()
                            },
                        )
                    }
                    if (state.noSetsError) {
                        Text(
                            text = stringResource(R.string.history_error_no_sets),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.alert,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSave()
                        },
                        enabled = state.loaded && !state.saving && !state.adding,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Text(stringResource(R.string.history_save))
                    }
                }
            }
        },
    ) { innerPadding ->
        if (!state.loaded) {
            if (state.loadFailed) {
                LoadFailed(onRetry = onRetryLoad, modifier = Modifier.fillMaxSize().padding(innerPadding))
            } else {
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding))
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = Space.screen,
                    end = Space.screen,
                    top = Space.xs,
                    bottom = Space.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                item(key = "date_time") {
                    DateTimeCard(
                        day = state.day,
                        today = state.today,
                        start = state.start,
                        end = state.end,
                        endsNextDay = state.endsNextDay,
                        futureDayError = state.futureDayError,
                        futureStartError = state.futureStartError,
                        futureEndError = state.futureEndError,
                        focus = state.focus,
                        onFocusHandled = onFocusHandled,
                        enabled = editable,
                        onOpenDate = { showDatePicker = true },
                        onOpenStart = { showStartPicker = true },
                        onOpenEnd = { showEndPicker = true },
                    )
                }

                itemsIndexed(state.exercises, key = { _, ex -> ex.key }) { exerciseIndex, exercise ->
                    EditorExerciseCard(
                        exerciseIndex = exerciseIndex,
                        exercise = exercise,
                        setErrors = state.setErrors,
                        focus = state.focus as? EditorFocus.SetField,
                        onFocusHandled = onFocusHandled,
                        enabled = editable,
                        onLoadChange = onLoadChange,
                        onRepsChange = onRepsChange,
                        onStepLoad = onStepLoad,
                        onStepReps = onStepReps,
                        onStepTime = onStepTime,
                        onShowLoad = onShowLoad,
                        onMinutesChange = onMinutesChange,
                        onSecondsChange = onSecondsChange,
                        onDistanceChange = onDistanceChange,
                        onAddSet = { onAddSet(exercise.key) },
                        onAddWarmup = { onAddWarmup(exercise.key) },
                        onRemoveSet = onRemoveSet,
                        onRemoveExercise = { onRemoveExercise(exercise.key) },
                    )
                }

                item(key = "add_exercise") {
                    OrganizerOutlinedButton(
                        onClick = onAddExercises,
                        enabled = editable,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Text(stringResource(R.string.session_add_exercise))
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        DayPickerDialog(
            initial = state.day,
            maxDay = state.today,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                showDatePicker = false
                onDayChange(picked)
            },
        )
    }

    if (showStartPicker) {
        ExactTimePickerDialog(
            title = stringResource(R.string.history_start_time),
            initial = state.start,
            onDismiss = { showStartPicker = false },
            onConfirm = { picked ->
                showStartPicker = false
                onStartChange(picked)
            },
        )
    }

    if (showEndPicker) {
        ExactTimePickerDialog(
            title = stringResource(R.string.history_end_time),
            initial = state.end,
            onDismiss = { showEndPicker = false },
            onConfirm = { picked ->
                showEndPicker = false
                onEndChange(picked)
            },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.history_discard_title)) },
            text = { Text(stringResource(R.string.history_discard_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onBack()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.history_discard_action), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDiscard = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.history_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun DateTimeCard(
    day: LocalDate,
    today: LocalDate,
    start: LocalTime,
    end: LocalTime,
    endsNextDay: Boolean,
    futureDayError: Boolean,
    futureStartError: Boolean,
    futureEndError: Boolean,
    focus: EditorFocus?,
    onFocusHandled: () -> Unit,
    enabled: Boolean,
    onOpenDate: () -> Unit,
    onOpenStart: () -> Unit,
    onOpenEnd: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val short = formatShortDayMonth(day)
    val dayLabel = when {
        day == today -> stringResource(R.string.brain_day_today, short)
        day.year != today.year -> stringResource(R.string.body_day_with_year, short, day.year)
        else -> short
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PickerRow(
                label = stringResource(R.string.history_date_label),
                value = dayLabel,
                onClick = onOpenDate,
                errorText = if (futureDayError) stringResource(R.string.history_error_future_day) else null,
                enabled = enabled,
                focus = focus == EditorFocus.Date,
                onFocused = onFocusHandled,
            )
            HorizontalDivider(color = colors.line)
            PickerRow(
                label = stringResource(R.string.history_start_time),
                value = formatClockHHmm(start),
                onClick = onOpenStart,
                errorText = if (futureStartError) stringResource(R.string.history_error_future_start) else null,
                enabled = enabled,
                focus = focus == EditorFocus.Start,
                onFocused = onFocusHandled,
            )
            HorizontalDivider(color = colors.line)
            PickerRow(
                label = stringResource(R.string.history_end_time),
                value = formatClockHHmm(end),
                onClick = onOpenEnd,
                errorText = if (futureEndError) stringResource(R.string.history_error_future_start) else null,
                supportingText = if (endsNextDay) stringResource(R.string.history_ends_next_day) else null,
                enabled = enabled,
                focus = focus == EditorFocus.End,
                onFocused = onFocusHandled,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickerRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    errorText: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    focus: Boolean = false,
    onFocused: () -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors
    val stacked = LocalDensity.current.fontScale >= 1.5f
    val requester = remember { FocusRequester() }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focus) {
        if (focus) {
            bringIntoView.bringIntoView()
            requester.requestFocus()
            onFocused()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .focusRequester(requester)
            .focusProperties { canFocus = true }
            .focusable(enabled = enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (errorText != null) error(errorText) }
            .padding(horizontal = Space.l, vertical = Space.s),
    ) {
        if (stacked) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.soft,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
                        color = colors.ink,
                    )
                    Icon(
                        imageVector = OrganizerIcons.ExpandMore,
                        contentDescription = null,
                        tint = colors.soft,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.soft,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
                        color = colors.ink,
                        textAlign = TextAlign.End,
                    )
                    Icon(
                        imageVector = OrganizerIcons.ExpandMore,
                        contentDescription = null,
                        tint = colors.soft,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
                modifier = Modifier.padding(top = Space.xs),
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier
                    .padding(top = Space.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun EditorExerciseCard(
    exerciseIndex: Int,
    exercise: EditorExerciseDraft,
    setErrors: Map<String, FieldErrorKind>,
    focus: EditorFocus.SetField?,
    onFocusHandled: () -> Unit,
    enabled: Boolean,
    onLoadChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onStepLoad: (String, Boolean) -> Unit,
    onStepReps: (String, Boolean) -> Unit,
    onStepTime: (String, Boolean) -> Unit,
    onShowLoad: (String) -> Unit,
    onMinutesChange: (String, String) -> Unit,
    onSecondsChange: (String, String) -> Unit,
    onDistanceChange: (String, String) -> Unit,
    onAddSet: () -> Unit,
    onAddWarmup: () -> Unit,
    onRemoveSet: (String) -> Unit,
    onRemoveExercise: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Box {
                    OrganizerIconButton(
                        icon = OrganizerIcons.More,
                        contentDescription = stringResource(R.string.workout_item_menu_cd, exercise.name),
                        onClick = { menuOpen = true },
                        enabled = enabled,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.session_menu_add_warmup)) },
                            enabled = enabled,
                            onClick = {
                                menuOpen = false
                                onAddWarmup()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.history_remove_exercise), color = colors.alert) },
                            enabled = enabled,
                            onClick = {
                                menuOpen = false
                                onRemoveExercise()
                            },
                        )
                    }
                }
            }

            exercise.sets.forEachIndexed { setIndex, set ->
                key(set.key) {
                    if (setIndex > 0) HorizontalDivider(color = colors.line)
                    val sameKind = exercise.sets.filter { it.warmup == set.warmup }
                    val number = sameKind.indexOfFirst { it.key == set.key } + 1
                    val title = stringResource(
                        if (set.warmup) R.string.session_warmup_of else R.string.session_set_of,
                        number,
                        sameKind.size,
                    )
                    val error = setErrors[set.key]
                    EditorSetBlock(
                        exerciseIndex = exerciseIndex,
                        setIndex = setIndex,
                        type = exercise.type,
                        title = title,
                        exerciseName = exercise.name,
                        set = set,
                        error = error,
                        focus = focus?.takeIf { it.setKey == set.key }?.kind,
                        onFocusHandled = onFocusHandled,
                        enabled = enabled,
                        onLoadChange = { onLoadChange(set.key, it) },
                        onRepsChange = { onRepsChange(set.key, it) },
                        onStepLoad = { onStepLoad(set.key, it) },
                        onStepReps = { onStepReps(set.key, it) },
                        onStepTime = { onStepTime(set.key, it) },
                        onShowLoad = { onShowLoad(set.key) },
                        onMinutesChange = { onMinutesChange(set.key, it) },
                        onSecondsChange = { onSecondsChange(set.key, it) },
                        onDistanceChange = { onDistanceChange(set.key, it) },
                        onRemove = { onRemoveSet(set.key) },
                    )
                }
            }

            TextButton(
                onClick = onAddSet,
                enabled = enabled,
                modifier = Modifier.padding(horizontal = Space.s, vertical = Space.xs).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.session_add_set))
            }
        }
    }
}

@Composable
private fun EditorSetBlock(
    exerciseIndex: Int,
    setIndex: Int,
    type: ExerciseType,
    title: String,
    exerciseName: String,
    set: EditorSetDraft,
    error: FieldErrorKind?,
    focus: FieldErrorKind?,
    onFocusHandled: () -> Unit,
    enabled: Boolean,
    onLoadChange: (String) -> Unit,
    onRepsChange: (String) -> Unit,
    onStepLoad: (Boolean) -> Unit,
    onStepReps: (Boolean) -> Unit,
    onStepTime: (Boolean) -> Unit,
    onShowLoad: () -> Unit,
    onMinutesChange: (String) -> Unit,
    onSecondsChange: (String) -> Unit,
    onDistanceChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.s, vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SetEditorHeader(
            title = title,
            record = null,
            onRemove = onRemove,
            removeDescription = stringResource(R.string.history_remove_set_cd, title, exerciseName),
            titleAsHeading = true,
            enabled = enabled,
        )

        when (type) {
            ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
                if (set.loadText != null) {
                    ValueRow(
                        label = stringResource(R.string.session_load),
                        spokenName = stringResource(
                            R.string.history_field_spoken,
                            stringResource(R.string.session_load_spoken),
                            exerciseName,
                            title,
                        ),
                        text = set.loadText,
                        unit = stringResource(R.string.session_kg),
                        description = loadFieldDescription(set.loadText),
                        errorMessage = error
                            ?.takeIf { it == FieldErrorKind.MISSING_LOAD || it == FieldErrorKind.LOAD_RANGE }
                            ?.let { errorText(it) },
                        maxLength = LOAD_LENGTH,
                        keyboardType = KeyboardType.Decimal,
                        allowed = { it.isDigit() || it == ',' || it == '.' },
                        testTag = "editor-load-$exerciseIndex-$setIndex",
                        focus = focus == FieldErrorKind.MISSING_LOAD || focus == FieldErrorKind.LOAD_RANGE,
                        onFocused = onFocusHandled,
                        onChange = onLoadChange,
                        onStep = onStepLoad,
                        onBlur = {},
                        enabled = enabled,
                    )
                }
                ValueRow(
                    label = stringResource(R.string.session_reps),
                    spokenName = stringResource(
                        R.string.history_field_spoken,
                        stringResource(R.string.session_reps_spoken),
                        exerciseName,
                        title,
                    ),
                    text = set.repsText,
                    unit = null,
                    description = repsFieldDescription(set.repsText),
                    errorMessage = error?.takeIf { it == FieldErrorKind.MISSING_REPS }?.let { errorText(it) },
                    maxLength = REPS_LENGTH,
                    keyboardType = KeyboardType.Number,
                    allowed = Char::isDigit,
                    testTag = "editor-reps-$exerciseIndex-$setIndex",
                    focus = focus == FieldErrorKind.MISSING_REPS,
                    onFocused = onFocusHandled,
                    onChange = onRepsChange,
                    onStep = onStepReps,
                    onBlur = {},
                    enabled = enabled,
                )
                if (set.loadText == null) {
                    TextButton(
                        onClick = onShowLoad,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.session_add_load))
                    }
                }
            }
            ExerciseType.TIME -> {
                TimedTargetRow(
                    seconds = (set.targetSeconds ?: 30).coerceAtLeast(1),
                    onStep = onStepTime,
                    spokenNameOverride = stringResource(
                        R.string.history_field_spoken,
                        stringResource(R.string.session_time_spoken),
                        exerciseName,
                        title,
                    ),
                    enabled = enabled,
                )
            }
            ExerciseType.CARDIO -> {
                CardioTimeFields(
                    minutes = set.minutesText,
                    seconds = set.secondsText,
                    error = error,
                    focus = focus,
                    minutesTag = "editor-cardio-minutes-$exerciseIndex-$setIndex",
                    secondsTag = "editor-cardio-seconds-$exerciseIndex-$setIndex",
                    onFocusHandled = onFocusHandled,
                    onMinutesChange = onMinutesChange,
                    onSecondsChange = onSecondsChange,
                    onBlur = {},
                    enabled = enabled,
                )
                CardioDistanceField(
                    distance = set.distanceText,
                    error = error,
                    focus = focus,
                    testTag = "editor-cardio-distance-$exerciseIndex-$setIndex",
                    onFocusHandled = onFocusHandled,
                    onDistanceChange = onDistanceChange,
                    onBlur = {},
                    enabled = enabled,
                )
            }
        }

        if (error != null) {
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier
                    .padding(horizontal = Space.s)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun LoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = Space.screen),
        verticalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.history_load_failed),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.organizerColors.alert,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.session_retry))
        }
    }
}

@Composable
private fun RetryBanner(message: String, onRetry: () -> Unit) {
    val stacked = LocalDensity.current.fontScale >= 1.5f
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.organizerColors.alert,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.session_retry))
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.organizerColors.alert,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.session_retry))
            }
        }
    }
}
