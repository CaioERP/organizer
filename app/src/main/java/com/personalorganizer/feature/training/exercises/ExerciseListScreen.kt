package com.personalorganizer.feature.training.exercises

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.FilterPill
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.SearchField
import com.personalorganizer.ui.common.expandableHeaderSemantics
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

/** [onCreate] nulo esconde "Criar" (app bloqueado). */
@Composable
fun ExerciseListScreen(
    container: AppContainer,
    pick: ExercisePick,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onCreate: ((String?) -> Unit)?,
    onPicked: ((List<Long>) -> Unit)? = null,
    onOpenEvolution: ((Long) -> Unit)? = null,
) {
    val vmKey = when (pick) {
        ExercisePick.Library -> "exercise_list_library"
        is ExercisePick.ForWorkout -> "exercise_list_workout_${pick.workoutId}"
        is ExercisePick.ForSession -> "exercise_list_session_${pick.sessionId}"
        ExercisePick.ForHistory -> "exercise_list_history"
        is ExercisePick.Swap -> "exercise_list_swap_${pick.sessionExerciseId}"
    }
    val vm: ExerciseListViewModel = viewModel(
        key = vmKey,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ExerciseListViewModel(
                    exercises = container.exercises,
                    sessions = container.sessions,
                    runner = container.workoutRunner,
                    workouts = container.workouts,
                    pick = pick,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    LaunchedEffect(state.closed) { if (state.closed) onBack() }

    ExerciseListContent(
        state = state,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onSelectMuscle = vm::selectMuscle,
        onToggleHiddenExpanded = vm::toggleHiddenExpanded,
        onShowAgain = vm::showAgain,
        onToggleSelection = vm::toggleSelection,
        onPickSingle = { vm.pickSingle(it, onBack) },
        onEdit = onEdit,
        onCreate = onCreate,
        onOpenEvolution = onOpenEvolution,
        onAddSelected = {
            if (pick is ExercisePick.ForHistory) {
                vm.confirmPicked { ids -> onPicked?.invoke(ids) ?: onBack() }
            } else {
                vm.addSelected(onBack)
            }
        },
    )
}

@Composable
fun ExerciseListContent(
    state: ExerciseListUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectMuscle: (MuscleGroup?) -> Unit,
    onToggleHiddenExpanded: () -> Unit,
    onShowAgain: (Long) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onPickSingle: (Long) -> Unit = {},
    onEdit: (Long) -> Unit,
    onCreate: ((String?) -> Unit)?,
    onAddSelected: () -> Unit,
    onOpenEvolution: ((Long) -> Unit)? = null,
) {
    val colors = MaterialTheme.organizerColors
    val grouped = state.exercises.groupBy { it.muscle }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (state.isPicker) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val count = state.selectedIds.size
                    val label = if (count == 0) {
                        stringResource(R.string.exercises_add_none)
                    } else {
                        pluralStringResource(R.plurals.exercises_add_count, count, count)
                    }
                    Button(
                        onClick = onAddSelected,
                        enabled = count > 0 && !state.saving,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = Space.screen, vertical = Space.m)
                            .heightIn(min = 56.dp),
                    ) {
                        Text(label)
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                // Na biblioteca e na troca não há barra inferior para guardar o recuo de navegação.
                .then(if (state.isPicker) Modifier else Modifier.navigationBarsPadding())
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
                    onClick = onBack,
                )
                ScreenTitle(
                    text = stringResource(
                        when {
                            state.isSwap -> R.string.exercises_swap_title
                            state.isPicker -> R.string.exercises_picker_title
                            else -> R.string.exercises_title
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
                if (onCreate != null) {
                    OrganizerIconButton(
                        icon = OrganizerIcons.Add,
                        contentDescription = stringResource(R.string.exercise_new_title),
                        onClick = { onCreate(null) },
                    )
                }
            }

            if (state.saveFailed) {
                Text(
                    text = stringResource(R.string.session_save_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.alert,
                    modifier = Modifier
                        .padding(start = Space.screen, end = Space.screen, bottom = Space.s)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            if (state.isSwap) {
                Text(
                    text = stringResource(R.string.exercises_swap_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                    modifier = Modifier.padding(start = Space.screen, end = Space.screen, bottom = Space.s),
                )
            }

            SearchField(
                query = state.query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.exercises_search_placeholder),
                contentDescription = stringResource(R.string.exercises_search_cd),
                clearContentDescription = stringResource(R.string.exercises_search_clear_cd),
                modifier = Modifier.padding(horizontal = Space.screen),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = Space.screen, vertical = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                FilterPill(
                    label = stringResource(R.string.exercises_filter_all),
                    selected = state.selectedMuscle == null,
                    onClick = { onSelectMuscle(null) },
                )
                MuscleGroup.entries.forEach { muscle ->
                    FilterPill(
                        label = stringResource(muscle.labelRes),
                        selected = state.selectedMuscle == muscle,
                        onClick = { onSelectMuscle(muscle) },
                    )
                }
            }

            if (!state.loaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (state.exercises.isEmpty() && (state.pick != ExercisePick.Library || state.hiddenReady.isEmpty())) {
                val trimmed = state.query.trim()
                if (trimmed.isNotEmpty()) {
                    EmptyState(
                        icon = OrganizerIcons.Search,
                        message = stringResource(R.string.exercises_search_empty),
                        action = onCreate?.let { create ->
                            {
                                OrganizerOutlinedButton(
                                    onClick = { create(trimmed) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.exercises_create_named, trimmed))
                                }
                            }
                        },
                    )
                } else {
                    EmptyState(
                        icon = OrganizerIcons.Dumbbell,
                        message = stringResource(R.string.exercises_empty),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Space.screen,
                        end = Space.screen,
                        top = Space.s,
                        bottom = Space.xxl,
                    ),
                ) {
                    if (state.exercises.isEmpty() && state.query.trim().isNotEmpty()) {
                        item(key = "empty_search") {
                            val trimmed = state.query.trim()
                            EmptyState(
                                icon = OrganizerIcons.Search,
                                message = stringResource(R.string.exercises_search_empty),
                                action = onCreate?.let { create ->
                                    {
                                        OrganizerOutlinedButton(
                                            onClick = { create(trimmed) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.exercises_create_named, trimmed))
                                        }
                                    }
                                },
                            )
                        }
                    }

                    // Só os escondidos sobraram: a lista continua, mas diz que o grupo está vazio.
                    if (state.exercises.isEmpty() && state.query.trim().isEmpty()) {
                        item(key = "empty_group") {
                            EmptyState(
                                icon = OrganizerIcons.Dumbbell,
                                message = stringResource(R.string.exercises_empty),
                            )
                        }
                    }

                    MuscleGroup.entries.forEach { muscle ->
                        val itemsInGroup = grouped[muscle].orEmpty()
                        if (itemsInGroup.isNotEmpty()) {
                            item(key = "muscle_${muscle.name}") {
                                Text(
                                    text = stringResource(muscle.labelRes),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.soft,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = Space.m, bottom = Space.xs)
                                        .semantics { heading() },
                                )
                            }
                            items(itemsInGroup, key = { "exercise_${it.id}" }) { exercise ->
                                val isCurrent = state.isSwap && exercise.id == state.currentExerciseId
                                ExerciseRow(
                                    exercise = exercise,
                                    isPicker = state.isPicker,
                                    selected = exercise.id in state.selectedIds,
                                    enabled = !isCurrent && !state.saving,
                                    isCurrent = isCurrent,
                                    onOpenEvolution = if (state.pick == ExercisePick.Library && onOpenEvolution != null) {
                                        { onOpenEvolution(exercise.id) }
                                    } else {
                                        null
                                    },
                                    onEdit = { onEdit(exercise.id) },
                                    onClick = {
                                        when {
                                            state.isSwap -> onPickSingle(exercise.id)
                                            state.isPicker -> onToggleSelection(exercise.id)
                                            else -> onEdit(exercise.id)
                                        }
                                    },
                                )
                                HorizontalDivider(color = colors.line)
                            }
                        }
                    }

                    if (state.pick == ExercisePick.Library && state.hiddenReady.isNotEmpty()) {
                        item(key = "hidden_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = Space.l)
                                    .heightIn(min = 48.dp)
                                    .clickable(onClick = onToggleHiddenExpanded)
                                    .expandableHeaderSemantics(state.hiddenExpanded),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.exercises_hidden_header, state.hiddenReady.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.soft,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (state.hiddenExpanded) OrganizerIcons.ExpandMore else OrganizerIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.soft,
                                )
                            }
                        }
                        if (state.hiddenExpanded) {
                            items(state.hiddenReady, key = { "hidden_${it.id}" }) { exercise ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .padding(vertical = Space.s),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = exercise.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.ink,
                                        )
                                        Text(
                                            text = exerciseSupporting(exercise),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.soft,
                                        )
                                    }
                                    TextButton(
                                        onClick = { onShowAgain(exercise.id) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.exercise_show_again))
                                    }
                                }
                                HorizontalDivider(color = colors.line)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseRow(
    exercise: Exercise,
    isPicker: Boolean,
    selected: Boolean,
    enabled: Boolean,
    isCurrent: Boolean,
    onOpenEvolution: (() -> Unit)? = null,
    onEdit: () -> Unit = {},
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    var menuOpen by remember { mutableStateOf(false) }
    val interactionModifier = if (isPicker) {
        Modifier.toggleable(
            value = selected,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }
    val supporting = buildString {
        append(exerciseSupporting(exercise))
        if (isCurrent) {
            append(", ")
            append(stringResource(R.string.exercises_swap_current))
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(interactionModifier)
            .padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = if (isCurrent) colors.soft else colors.ink,
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }
        if (isPicker) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
            )
        } else if (onOpenEvolution != null) {
            Box {
                OrganizerIconButton(
                    icon = OrganizerIcons.More,
                    contentDescription = stringResource(R.string.exercise_row_menu_cd, exercise.name),
                    onClick = { menuOpen = true },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.exercise_menu_evolution)) },
                        onClick = {
                            menuOpen = false
                            onOpenEvolution()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.exercise_menu_edit)) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun exerciseSupporting(exercise: Exercise): String {
    val typeLabel = stringResource(exercise.type.labelRes)
    val equipment = exercise.equipment ?: return typeLabel
    return "$typeLabel, ${stringResource(equipment.labelRes)}"
}
