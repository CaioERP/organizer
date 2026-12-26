package com.personalorganizer.feature.training.builder

import androidx.compose.ui.platform.LocalResources
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.zIndex
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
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
import com.personalorganizer.domain.workout.WorkoutItem
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun WorkoutBuilderScreen(
    workoutId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onAddExercises: () -> Unit,
    onEditExercise: (Long) -> Unit,
) {
    val vm: WorkoutBuilderViewModel = viewModel(
        key = "workout_builder_$workoutId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                WorkoutBuilderViewModel(
                    workoutId = workoutId,
                    workouts = container.workouts,
                    appScope = container.appScope,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val undoWindow = rememberUndoWindow()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)

    var hadPendingRemoval by remember { mutableStateOf(false) }
    LaunchedEffect(state.hasPendingRemoval) {
        if (hadPendingRemoval && !state.hasPendingRemoval) undoAnnouncer.dismiss()
        hadPendingRemoval = state.hasPendingRemoval
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    WorkoutBuilderContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRename = vm::rename,
        onAddExercises = onAddExercises,
        onEditExercise = onEditExercise,
        onUpdateTarget = vm::updateTarget,
        onMoveBlock = vm::moveBlock,
        onJoinWithNext = vm::joinWithNext,
        onSplit = vm::split,
        onAnnouncementShown = vm::clearAnnouncement,
        onRemoveItem = { itemId ->
            vm.removeItem(itemId, undoWindow())
            undoAnnouncer.announce(R.string.workout_item_removed_message) { vm.undoRemove() }
        },
    )
}

@Composable
fun WorkoutBuilderContent(
    state: WorkoutBuilderUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onAddExercises: () -> Unit,
    onEditExercise: (Long) -> Unit,
    onUpdateTarget: (Long, WorkoutTarget) -> Unit,
    onMoveBlock: (Long, Int) -> Unit,
    onJoinWithNext: (Long) -> Unit,
    onSplit: (Long) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onAnnouncementShown: () -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors
    var showNameDialog by rememberSaveable { mutableStateOf(false) }
    var editingItemId by rememberSaveable { mutableStateOf<Long?>(null) }

    val allItems = state.blocks.flatten()
    val editingItem = allItems.firstOrNull { it.id == editingItemId }
    val editingIsFirstOfPair = state.blocks.any { block -> block.size == 2 && block[0].id == editingItemId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding),
        ) {
            val showInlineArrows = maxWidth >= 400.dp && LocalDensity.current.fontScale < 1.3f

            Column(modifier = Modifier.fillMaxSize()) {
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
                        text = state.name,
                        modifier = Modifier.weight(1f),
                    )
                    OrganizerIconButton(
                        icon = OrganizerIcons.Edit,
                        contentDescription = stringResource(R.string.workout_rename_cd),
                        onClick = { showNameDialog = true },
                    )
                }

                MoveAnnouncement(state.announcement, onAnnouncementShown)

                if (!state.loaded) {
                    Box(modifier = Modifier.fillMaxSize())
                } else if (state.blocks.isEmpty()) {
                    EmptyState(
                        icon = OrganizerIcons.Dumbbell,
                        message = stringResource(R.string.workout_builder_empty),
                        action = {
                            OrganizerOutlinedButton(
                                onClick = onAddExercises,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.workout_add_exercises))
                            }
                        },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = Space.screen,
                            vertical = Space.s,
                        ),
                        verticalArrangement = Arrangement.spacedBy(Space.m),
                    ) {
                        itemsIndexed(
                            items = state.blocks,
                            key = { _, block -> block.joinToString("_") { it.id.toString() } },
                        ) { blockIndex, block ->
                            val canMoveUp = blockIndex > 0
                            val canMoveDown = blockIndex < state.blocks.lastIndex
                            val canJoinNext = block.size == 1 &&
                                blockIndex < state.blocks.lastIndex &&
                                state.blocks[blockIndex + 1].size == 1

                            WorkoutBlockCard(
                                block = block,
                                canMoveUp = canMoveUp,
                                canMoveDown = canMoveDown,
                                canJoinNext = canJoinNext,
                                showInlineArrows = showInlineArrows,
                                onOpenItem = { editingItemId = it },
                                onEditExercise = onEditExercise,
                                onMoveUp = { onMoveBlock(block.first().id, -1) },
                                onMoveDown = { onMoveBlock(block.first().id, +1) },
                                onJoinWithNext = { onJoinWithNext(block.first().id) },
                                onSplit = { onSplit(block.first().id) },
                                onRemoveItem = onRemoveItem,
                            )
                        }

                        item(key = "add_exercises_footer") {
                            OrganizerOutlinedButton(
                                onClick = onAddExercises,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = Space.s, bottom = Space.l)
                                    .heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.workout_add_exercises))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNameDialog) {
        WorkoutNameDialog(
            initial = state.name,
            onDismiss = { showNameDialog = false },
            onConfirm = { newName ->
                showNameDialog = false
                onRename(newName)
            },
        )
    }

    if (editingItem != null) {
        WorkoutItemSheet(
            item = editingItem,
            isFirstOfSuperset = editingIsFirstOfPair,
            onDismiss = { editingItemId = null },
            onSave = { target ->
                editingItemId = null
                onUpdateTarget(editingItem.id, target)
            },
        )
    }
}

/** Região viva sem texto na tela: só o leitor de tela ouve, e o aviso se apaga depois. */
@Composable
private fun MoveAnnouncement(announcement: MovedBlock?, onShown: () -> Unit) {
    val message = announcement?.let {
        stringResource(R.string.workout_move_announcement, it.name, it.position, it.count)
    }
    val currentOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(announcement) {
        if (announcement != null) {
            delay(UNDO_WINDOW_MS)
            currentOnShown()
        }
    }
    // O nó existe sempre: o TalkBack anuncia mudanças, não a chegada de um nó novo.
    Box(
        modifier = Modifier
            .size(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (message != null) contentDescription = message
            },
    )
}

@Composable
private fun WorkoutBlockCard(
    block: List<WorkoutItem>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canJoinNext: Boolean,
    showInlineArrows: Boolean,
    onOpenItem: (Long) -> Unit,
    onEditExercise: (Long) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onJoinWithNext: () -> Unit,
    onSplit: () -> Unit,
    onRemoveItem: (Long) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val isSuperset = block.size == 2
    val dragThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    var dragOffset by remember(block.first().id) { mutableFloatStateOf(0f) }
    val moveUpLabel = stringResource(R.string.workout_move_up)
    val moveDownLabel = stringResource(R.string.workout_move_down)
    val actions = buildList {
        if (canMoveUp) add(CustomAccessibilityAction(moveUpLabel) { onMoveUp(); true })
        if (canMoveDown) add(CustomAccessibilityAction(moveDownLabel) { onMoveDown(); true })
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier
            .fillMaxWidth()
            // O cartão arrastado acompanha o dedo, por cima dos vizinhos.
            .zIndex(if (dragOffset != 0f) 1f else 0f)
            .graphicsLayer { translationY = dragOffset },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isSuperset) {
                Text(
                    text = stringResource(R.string.workout_superset_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.soft,
                    modifier = Modifier.padding(start = Space.m, end = Space.m, top = Space.s),
                )
            }
            block.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = colors.line)
                }
                WorkoutBlockItemRow(
                    item = item,
                    showHandle = index == 0,
                    dragThresholdPx = dragThresholdPx,
                    onDragOffsetChange = { dragOffset = it },
                    // No bi-set o descanso só vem depois do segundo exercício.
                    showRest = !(isSuperset && index == 0),
                    accessibilityActions = actions,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    isSuperset = isSuperset,
                    canJoinNext = canJoinNext,
                    showInlineArrows = showInlineArrows && index == 0,
                    onClick = { onOpenItem(item.id) },
                    onEditExercise = { onEditExercise(item.exercise.id) },
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    onJoinWithNext = onJoinWithNext,
                    onSplit = onSplit,
                    onRemove = { onRemoveItem(item.id) },
                )
            }
        }
    }
}

@Composable
private fun WorkoutBlockItemRow(
    item: WorkoutItem,
    showHandle: Boolean,
    dragThresholdPx: Float,
    onDragOffsetChange: (Float) -> Unit,
    showRest: Boolean,
    accessibilityActions: List<CustomAccessibilityAction>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isSuperset: Boolean,
    canJoinNext: Boolean,
    showInlineArrows: Boolean,
    onClick: () -> Unit,
    onEditExercise: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onJoinWithNext: () -> Unit,
    onSplit: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    var menuExpanded by remember { mutableStateOf(false) }
    // O gesto não reinicia quando o cartão muda de lugar; lê os limites e as ações mais novos.
    val currentCanMoveUp by rememberUpdatedState(canMoveUp)
    val currentCanMoveDown by rememberUpdatedState(canMoveDown)
    val currentMoveUp by rememberUpdatedState(onMoveUp)
    val currentMoveDown by rememberUpdatedState(onMoveDown)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics {
                if (accessibilityActions.isNotEmpty()) customActions = accessibilityActions
            }
            .clickable(onClick = onClick)
            .padding(horizontal = Space.s, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        if (showHandle) {
            Box(
                modifier = Modifier
                    .testTag("drag_handle")
                    .size(48.dp)
                    .pointerInput(item.id) {
                        var accum = 0f
                        fun moveTo(value: Float) {
                            accum = value
                            onDragOffsetChange(value)
                        }
                        detectVerticalDragGestures(
                            onDragEnd = { moveTo(0f) },
                            onDragCancel = { moveTo(0f) },
                        ) { _, dragAmount ->
                            val next = accum + dragAmount
                            if (next <= -dragThresholdPx && currentCanMoveUp) {
                                moveTo(0f)
                                currentMoveUp()
                            } else if (next >= dragThresholdPx && currentCanMoveDown) {
                                moveTo(0f)
                                currentMoveDown()
                            } else {
                                moveTo(next)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrganizerIcons.DragHandle,
                    contentDescription = stringResource(R.string.workout_drag_handle_cd),
                    tint = colors.soft,
                )
            }
        } else {
            Box(modifier = Modifier.size(48.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.exercise.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.ink,
            )
            Text(
                text = targetSummary(LocalResources.current, item.target, item.exercise.type, showRest),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }

        if (showInlineArrows) {
            if (canMoveUp) {
                OrganizerIconButton(
                    icon = OrganizerIcons.ArrowUp,
                    contentDescription = stringResource(R.string.workout_move_up),
                    onClick = onMoveUp,
                )
            }
            if (canMoveDown) {
                OrganizerIconButton(
                    icon = OrganizerIcons.ArrowDown,
                    contentDescription = stringResource(R.string.workout_move_down),
                    onClick = onMoveDown,
                )
            }
        }

        Box {
            OrganizerIconButton(
                icon = OrganizerIcons.More,
                contentDescription = stringResource(R.string.workout_item_menu_cd, item.exercise.name),
                onClick = { menuExpanded = true },
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.workout_edit_exercise)) },
                    onClick = {
                        menuExpanded = false
                        onEditExercise()
                    },
                )
                if (isSuperset) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workout_split_superset)) },
                        onClick = {
                            menuExpanded = false
                            onSplit()
                        },
                    )
                } else if (canJoinNext) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workout_join_next)) },
                        onClick = {
                            menuExpanded = false
                            onJoinWithNext()
                        },
                    )
                }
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
                    text = { Text(stringResource(R.string.workout_remove_item), color = colors.alert) },
                    onClick = {
                        menuExpanded = false
                        onRemove()
                    },
                )
            }
        }
    }
}
