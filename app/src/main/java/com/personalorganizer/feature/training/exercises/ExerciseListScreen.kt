package com.personalorganizer.feature.training.exercises

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

/** [pickForWorkoutId] nulo = biblioteca; preenchido = escolher vários e adicionar ao treino. */
@Composable
fun ExerciseListScreen(
    container: AppContainer,
    pickForWorkoutId: Long?,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onCreate: (name: String?) -> Unit,
) {
    val vm: ExerciseListViewModel = viewModel(
        key = "exercise_list_${pickForWorkoutId ?: "library"}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ExerciseListViewModel(
                    exercises = container.exercises,
                    workouts = container.workouts,
                    pickForWorkoutId = pickForWorkoutId,
                ) as T
        },
    )
    val state by vm.state.collectAsState()

    ExerciseListContent(
        state = state,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onSelectMuscle = vm::selectMuscle,
        onToggleHiddenExpanded = vm::toggleHiddenExpanded,
        onShowAgain = vm::showAgain,
        onToggleSelection = vm::toggleSelection,
        onEdit = onEdit,
        onCreate = onCreate,
        onAddSelected = { vm.addSelected(onBack) },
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
    onEdit: (Long) -> Unit,
    onCreate: (name: String?) -> Unit,
    onAddSelected: () -> Unit,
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
                // Na biblioteca não há barra inferior para guardar o recuo de navegação.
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
                        if (state.isPicker) R.string.exercises_picker_title else R.string.exercises_title,
                    ),
                    modifier = Modifier.weight(1f),
                )
                OrganizerIconButton(
                    icon = OrganizerIcons.Add,
                    contentDescription = stringResource(R.string.exercise_new_title),
                    onClick = { onCreate(null) },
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
            } else if (state.exercises.isEmpty() && (state.isPicker || state.hiddenReady.isEmpty())) {
                val trimmed = state.query.trim()
                if (trimmed.isNotEmpty()) {
                    EmptyState(
                        icon = OrganizerIcons.Search,
                        message = stringResource(R.string.exercises_search_empty),
                        action = {
                            OrganizerOutlinedButton(
                                onClick = { onCreate(trimmed) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.exercises_create_named, trimmed))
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
                                action = {
                                    OrganizerOutlinedButton(
                                        onClick = { onCreate(trimmed) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.exercises_create_named, trimmed))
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
                                ExerciseRow(
                                    exercise = exercise,
                                    isPicker = state.isPicker,
                                    selected = exercise.id in state.selectedIds,
                                    onClick = {
                                        if (state.isPicker) onToggleSelection(exercise.id) else onEdit(exercise.id)
                                    },
                                )
                                HorizontalDivider(color = colors.line)
                            }
                        }
                    }

                    if (!state.isPicker && state.hiddenReady.isNotEmpty()) {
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
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val interactionModifier = if (isPicker) {
        Modifier.toggleable(
            value = selected,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.clickable(onClick = onClick)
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
                color = colors.ink,
            )
            Text(
                text = exerciseSupporting(exercise),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }
        if (isPicker) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
            )
        }
    }
}

@Composable
private fun exerciseSupporting(exercise: Exercise): String {
    val typeLabel = stringResource(exercise.type.labelRes)
    val equipment = exercise.equipment ?: return typeLabel
    return "$typeLabel, ${stringResource(equipment.labelRes)}"
}
