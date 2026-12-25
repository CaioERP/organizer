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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import com.personalorganizer.feature.training.session.AlreadyRunningDialog
import com.personalorganizer.feature.training.session.StaleWorkoutDialog
import java.time.ZoneId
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
    onOpenSession: (Long) -> Unit = {},
    onOpenSummary: (Long) -> Unit = {},
    onOpenEvolution: () -> Unit = {},
) {
    val copySuffix = stringResource(R.string.workout_copy_suffix)
    val vm: TrainingViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TrainingViewModel(
                    workouts = container.workouts,
                    logicalDay = container.logicalDay,
                    sessions = container.sessions,
                    runner = container.workoutRunner,
                    appScope = container.appScope,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val undoWindow = rememberUndoWindow()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)

    var hadPendingDeletion by remember { mutableStateOf(false) }
    LaunchedEffect(state.hasPendingDeletion) {
        if (hadPendingDeletion && !state.hasPendingDeletion) undoAnnouncer.dismiss()
        hadPendingDeletion = state.hasPendingDeletion
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshNow()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }

    TrainingContent(
        state = state,
        snackbarHostState = snackbarHostState,
        nowMillis = container.logicalDay::nowMillis,
        zone = container.zone(),
        onOpenWorkout = onOpenWorkout,
        onOpenTemplates = onOpenTemplates,
        onOpenExercises = onOpenExercises,
        onOpenBody = onOpenBody,
        onOpenHistory = onOpenHistory,
        onOpenEvolution = onOpenEvolution,
        onCreateWorkout = { name -> vm.create(name, onOpenWorkout) },
        onRenameWorkout = vm::rename,
        onDuplicateWorkout = { vm.duplicate(it, copySuffix) },
        onMoveWorkout = vm::moveWorkout,
        onDeleteWorkout = { id ->
            vm.deleteWorkout(id, undoWindow())
            undoAnnouncer.announce(R.string.training_deleted_message) { vm.undoDelete() }
        },
        onStartWorkout = { summary ->
            vm.startWorkout(
                workoutId = summary.id,
                exerciseCount = summary.exerciseCount,
                onOpenBuilder = onOpenWorkout,
                onOpenSession = onOpenSession,
            )
        },
        onStartAdHoc = {
            vm.startWorkout(
                workoutId = null,
                exerciseCount = null,
                onOpenBuilder = onOpenWorkout,
                onOpenSession = onOpenSession,
            )
        },
        onContinueActive = onOpenSession,
        onDismissAlreadyRunning = vm::dismissAlreadyRunning,
        onActionFailedShown = vm::actionFailedShown,
        onFinishStale = { id, endedAt -> vm.finishStale(id, endedAt, onOpenSummary) },
        onContinueStale = vm::continueStale,
        onDiscardStale = vm::discardStale,
        onRetryStale = vm::retryStale,
        onDismissStale = vm::dismissStaleForVisit,
    )
}

@Composable
fun TrainingContent(
    state: TrainingUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    nowMillis: () -> Long = System::currentTimeMillis,
    zone: ZoneId = ZoneId.systemDefault(),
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
    onStartWorkout: (WorkoutSummary) -> Unit = {},
    onStartAdHoc: () -> Unit = {},
    onContinueActive: (Long) -> Unit = {},
    onDismissAlreadyRunning: () -> Unit = {},
    onActionFailedShown: () -> Unit = {},
    onFinishStale: (Long, Long) -> Unit = { _, _ -> },
    onContinueStale: (Long) -> Unit = {},
    onDiscardStale: (Long) -> Unit = {},
    onRetryStale: () -> Unit = {},
    onDismissStale: () -> Unit = {},
    onOpenEvolution: () -> Unit = {},
) {
    val resources = LocalResources.current
    val colors = MaterialTheme.organizerColors
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val renamingWorkout = state.workouts.firstOrNull { it.id == renamingId }
    val failedMessage = stringResource(R.string.session_save_failed)
    LaunchedEffect(state.actionFailed) {
        if (state.actionFailed) {
            // Só baixa a bandeira ao fim: baixá-la antes trocaria a chave do efeito e cancelaria o aviso.
            try {
                snackbarHostState.showSnackbar(failedMessage)
            } finally {
                onActionFailedShown()
            }
        }
    }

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
                state.activeWorkout?.let { active ->
                    item(key = "active_workout") {
                        ActiveWorkoutCard(
                            workout = active,
                            nowMillis = nowMillis,
                            filledButton = true,
                            onContinue = { onContinueActive(active.id) },
                        )
                    }
                }
                if (state.workouts.isEmpty()) {
                    item(key = "empty") {
                        val stackButtons = LocalDensity.current.fontScale >= 1.3f
                        EmptyState(
                            icon = OrganizerIcons.Dumbbell,
                            message = stringResource(R.string.training_empty_message),
                            verticalPadding = Space.l,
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
                                    val buildBtn = @Composable { mod: Modifier ->
                                        OrganizerOutlinedButton(
                                            onClick = { showCreateDialog = true },
                                            modifier = mod.heightIn(min = 56.dp),
                                        ) {
                                            Text(stringResource(R.string.training_build_from_scratch))
                                        }
                                    }
                                    val adHocBtn = @Composable { mod: Modifier ->
                                        OrganizerOutlinedButton(
                                            onClick = onStartAdHoc,
                                            enabled = !state.starting,
                                            modifier = mod.heightIn(min = 56.dp),
                                        ) {
                                            Text(stringResource(R.string.training_ad_hoc))
                                        }
                                    }
                                    if (stackButtons) {
                                        buildBtn(Modifier.fillMaxWidth())
                                        adHocBtn(Modifier.fillMaxWidth())
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(Space.s),
                                        ) {
                                            buildBtn(Modifier.weight(1f))
                                            adHocBtn(Modifier.weight(1f))
                                        }
                                    }
                                }
                            },
                        )
                    }
                } else {
                    itemsIndexed(state.workouts, key = { _, w -> w.id }) { index, summary ->
                        val nonSuggested = state.workouts.filterNot { it.suggested }
                        val nonSuggestedIndex = nonSuggested.indexOfFirst { it.id == summary.id }
                        WorkoutCard(
                            summary = summary,
                            metadata = workoutMetadata(resources, summary, state.today),
                            canMoveUp = !summary.suggested && nonSuggestedIndex > 0,
                            canMoveDown = !summary.suggested && nonSuggestedIndex in 0 until nonSuggested.lastIndex,
                            hasActiveWorkout = state.activeWorkout != null,
                            starting = state.starting,
                            onStart = { onStartWorkout(summary) },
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
                                onClick = onStartAdHoc,
                                enabled = !state.starting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.training_ad_hoc))
                            }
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
                item(key = "evolution_entry") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = colors.line)
                        ListItemRow(
                            icon = OrganizerIcons.Progress,
                            title = stringResource(R.string.evolution_title),
                            onClick = onOpenEvolution,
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

    val runningId = state.alreadyRunningId
    if (runningId != null && state.staleSession == null) {
        AlreadyRunningDialog(
            onContinueCurrent = {
                onDismissAlreadyRunning()
                onContinueActive(runningId)
            },
            onDismiss = onDismissAlreadyRunning,
        )
    }

    val stale = state.staleSession
    if (stale != null) {
        StaleWorkoutDialog(
            info = stale,
            zone = zone,
            busy = state.staleBusy,
            saveFailed = state.staleSaveFailed,
            onFinishAtLastSet = {
                stale.lastConfirmedAt?.let { endedAt -> onFinishStale(stale.id, endedAt) }
            },
            onContinue = { onContinueStale(stale.id) },
            onDiscard = { onDiscardStale(stale.id) },
            onRetry = onRetryStale,
            onDismiss = onDismissStale,
        )
    }
}

@Composable
private fun WorkoutCard(
    summary: WorkoutSummary,
    metadata: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    hasActiveWorkout: Boolean,
    starting: Boolean,
    onStart: () -> Unit,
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
    val startCd = stringResource(R.string.training_start_cd, summary.name)

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                        .padding(start = Space.l, top = Space.l, bottom = Space.m, end = Space.s),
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.l, end = Space.l, bottom = Space.l),
            ) {
                if (summary.suggested && !hasActiveWorkout) {
                    Button(
                        onClick = onStart,
                        enabled = !starting,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.action,
                            contentColor = colors.onAction,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .semantics { contentDescription = startCd },
                    ) {
                        Text(stringResource(R.string.training_start))
                    }
                } else {
                    OrganizerOutlinedButton(
                        onClick = onStart,
                        enabled = !starting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = startCd },
                    ) {
                        Text(stringResource(R.string.training_start))
                    }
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
