package com.personalorganizer.feature.training

import androidx.compose.ui.platform.LocalResources
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.feature.training.builder.WorkoutNameDialog
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun TrainingScreen(
    container: AppContainer,
    onOpenWorkout: (Long) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenExercises: () -> Unit,
    onOpenBody: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
) {
    val copySuffix = stringResource(R.string.workout_copy_suffix)
    val vm: TrainingViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TrainingViewModel(
                    workouts = container.workouts,
                    logicalDay = container.logicalDay,
                    appScope = container.appScope,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val undoWindow = rememberUndoWindow()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }

    TrainingContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onOpenWorkout = onOpenWorkout,
        onOpenTemplates = onOpenTemplates,
        onOpenExercises = onOpenExercises,
        onOpenBody = onOpenBody,
        onOpenHistory = onOpenHistory,
        onCreateWorkout = { name -> vm.create(name, onOpenWorkout) },
        onRenameWorkout = vm::rename,
        onDuplicateWorkout = { vm.duplicate(it, copySuffix) },
        onMoveWorkout = vm::moveWorkout,
        onDeleteWorkout = { id ->
            vm.deleteWorkout(id, undoWindow())
            undoAnnouncer.announce(R.string.training_deleted_message) { vm.undoDelete() }
        },
    )
}

@Composable
fun TrainingContent(
    state: TrainingUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenWorkout: (Long) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenExercises: () -> Unit,
    onCreateWorkout: (String) -> Unit,
    onRenameWorkout: (Long, String) -> Unit,
    onDuplicateWorkout: (Long) -> Unit,
    onMoveWorkout: (Long, Int) -> Unit,
    onDeleteWorkout: (Long) -> Unit,
    onOpenBody: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
) {
    val resources = LocalResources.current
    val colors = MaterialTheme.organizerColors
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val renamingWorkout = state.workouts.firstOrNull { it.id == renamingId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Space.screen,
                end = Space.screen,
                top = Space.l,
                bottom = 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            item(key = "title") {
                ScreenTitle(
                    text = stringResource(R.string.training_title),
                    style = MaterialTheme.typography.displayMedium,
                )
            }

            if (state.loaded) {
                if (state.workouts.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = OrganizerIcons.Dumbbell,
                            message = stringResource(R.string.training_empty_message),
                            action = {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(Space.s),
                                ) {
                                    Button(
                                        onClick = onOpenTemplates,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp),
                                    ) {
                                        Text(stringResource(R.string.training_use_template))
                                    }
                                    OrganizerOutlinedButton(
                                        onClick = { showCreateDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp),
                                    ) {
                                        Text(stringResource(R.string.training_build_from_scratch))
                                    }
                                }
                            },
                        )
                    }
                } else {
                    itemsIndexed(state.workouts, key = { _, w -> w.id }) { index, summary ->
                        WorkoutCard(
                            summary = summary,
                            metadata = workoutMetadata(resources, summary, state.today),
                            canMoveUp = index > 0,
                            canMoveDown = index < state.workouts.lastIndex,
                            onOpen = { onOpenWorkout(summary.id) },
                            onRename = { renamingId = summary.id },
                            onDuplicate = { onDuplicateWorkout(summary.id) },
                            onMoveUp = { onMoveWorkout(summary.id, -1) },
                            onMoveDown = { onMoveWorkout(summary.id, +1) },
                            onDelete = { onDeleteWorkout(summary.id) },
                        )
                    }

                    item(key = "actions") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Space.xs),
                            verticalArrangement = Arrangement.spacedBy(Space.s),
                        ) {
                            OrganizerOutlinedButton(
                                onClick = { showCreateDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.training_build_workout))
                            }
                            OrganizerOutlinedButton(
                                onClick = onOpenTemplates,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.training_use_template))
                            }
                        }
                    }
                }

                item(key = "body_entry") {
                    Column {
                        HorizontalDivider(color = colors.line)
                        ListItemRow(
                            icon = OrganizerIcons.Measure,
                            title = stringResource(R.string.body_title),
                            onClick = onOpenBody,
                            trailing = {
                                Icon(OrganizerIcons.ChevronRight, contentDescription = null, tint = colors.soft)
                            },
                        )
                    }
                }
                item(key = "exercises_entry") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = colors.line)
                        ListItemRow(
                            icon = OrganizerIcons.Dumbbell,
                            title = stringResource(R.string.exercises_title),
                            onClick = onOpenExercises,
                            trailing = {
                                Icon(
                                    imageVector = OrganizerIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.soft,
                                )
                            },
                        )
                    }
                }
                item(key = "history_entry") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = colors.line)
                        ListItemRow(
                            icon = OrganizerIcons.Clock,
                            title = stringResource(R.string.history_title),
                            onClick = onOpenHistory,
                            trailing = {
                                Icon(
                                    imageVector = OrganizerIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.soft,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        WorkoutNameDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                onCreateWorkout(name)
            },
        )
    }

    if (renamingWorkout != null) {
        WorkoutNameDialog(
            initial = renamingWorkout.name,
            onDismiss = { renamingId = null },
            onConfirm = { name ->
                renamingId = null
                onRenameWorkout(renamingWorkout.id, name)
            },
        )
    }
}

@Composable
private fun WorkoutCard(
    summary: WorkoutSummary,
    metadata: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    var menuExpanded by remember { mutableStateOf(false) }
    val cardDescription = if (summary.suggested) {
        "${summary.name}, ${stringResource(R.string.training_suggested_spoken)}, $metadata"
    } else {
        "${summary.name}, $metadata"
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
                    .semantics(mergeDescendants = true) {
                        contentDescription = cardDescription
                    }
                    .padding(start = Space.l, top = Space.l, bottom = Space.l, end = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                if (summary.suggested && !largeFont) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        Text(
                            text = summary.name,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        SuggestedBadge()
                    }
                } else {
                    Text(
                        text = summary.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.ink,
                    )
                    if (summary.suggested) {
                        SuggestedBadge()
                    }
                }
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
            }

            Box(modifier = Modifier.padding(end = Space.xs)) {
                OrganizerIconButton(
                    icon = OrganizerIcons.More,
                    contentDescription = stringResource(R.string.workout_item_menu_cd, summary.name),
                    onClick = { menuExpanded = true },
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.training_menu_rename)) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.training_menu_duplicate)) },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        },
                    )
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.workout_move_up)) },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.workout_move_down)) },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.training_menu_delete), color = colors.alert) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestedBadge() {
    val colors = MaterialTheme.organizerColors
    Box(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(colors.highlight)
            .padding(horizontal = Space.s, vertical = Space.xs),
    ) {
        Text(
            text = stringResource(R.string.training_suggested_badge),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = contentColorOn(colors.highlight),
        )
    }
}
