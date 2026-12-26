package com.personalorganizer.feature.training.session

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.core.reminders.NotificationHelper
import com.personalorganizer.core.workout.RestNotification
import com.personalorganizer.core.workout.RestTimer
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.data.settings.DEFAULT_BAR_GRAMS
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.domain.workout.isStale
import com.personalorganizer.domain.workout.millisUntilNextWorkoutMinute
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.domain.workout.suggestedLoadGrams
import com.personalorganizer.domain.workout.workoutMinutes
import com.personalorganizer.ui.common.CONTENT_MAX_WIDTH
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Os toques da tela. */
internal class SessionActions(
    val onBack: () -> Unit = {},
    val onFinish: () -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onSwapExercise: (sessionExerciseId: Long) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpen: (setId: Long) -> Unit = {},
    val onToggle: (setId: Long, checked: Boolean) -> Unit = { _, _ -> },
    val onRemove: (setId: Long) -> Unit = {},
    val onAddSet: (sessionExerciseId: Long) -> Unit = {},
    val onAddWarmup: (sessionExerciseId: Long) -> Unit = {},
    val onConfirm: (setId: Long) -> Unit = {},
    val onDone: (setId: Long) -> Unit = {},
    val onLoadChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onRepsChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onStepLoad: (setId: Long, up: Boolean) -> Unit = { _, _ -> },
    val onStepReps: (setId: Long, up: Boolean) -> Unit = { _, _ -> },
    val onStepTime: (setId: Long, up: Boolean) -> Unit = { _, _ -> },
    val onStartTimedSet: (setId: Long) -> Unit = {},
    val onStopTimedSet: (setId: Long) -> Unit = {},
    val onMinutesChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onSecondsChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onDistanceChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onStartStopwatch: (setId: Long) -> Unit = {},
    val onStopStopwatch: (setId: Long) -> Unit = {},
    val onCommit: (setId: Long) -> Unit = {},
    val onShowLoad: (sessionExerciseId: Long) -> Unit = {},
    val onApplySuggestion: (sessionExerciseId: Long) -> Unit = {},
    val onOpenNote: (exerciseId: Long) -> Unit = {},
    val onOpenPlates: (sessionExerciseId: Long) -> Unit = {},
    val onRemoveExercise: (sessionExerciseId: Long) -> Unit = {},
    val onFocusHandled: () -> Unit = {},
    /** Verdadeiro quando um toque agora é o resto de um toque duplo depois que a série aberta mudou. */
    val ignoresTap: () -> Boolean = { false },
)

/**
 * O treino em andamento. Não depende de `AppNav`: também é montada com o app bloqueado.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionScreen(
    sessionId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onFinished: (sessionId: Long, skippedSets: Int) -> Unit,
    onDiscard: () -> Unit,
    onAddExercise: () -> Unit,
    onSwapExercise: (sessionExerciseId: Long) -> Unit,
    openDiscard: Boolean = false,
    onDiscardRequest: (() -> Unit)? = null,
    onFinishingChange: (Boolean) -> Unit = {},
) {
    val vm: SessionViewModel = viewModel(
        key = "session-$sessionId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SessionViewModel(
                    sessionId = sessionId,
                    sessions = container.sessions,
                    exercises = container.exercises,
                    runner = container.workoutRunner,
                    appScope = container.appScope,
                    elapsedRealtime = SystemClock::elapsedRealtime,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)
    val undoWindow = rememberUndoWindow()
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsState(initial = null)
    var permissionTick by remember { mutableIntStateOf(0) }
    var nowTick by remember { mutableIntStateOf(0) }
    var askedThisSession by rememberSaveable(sessionId) { mutableStateOf(false) }

    KeepScreenOn(container)
    var navigatedOut by rememberSaveable(sessionId) { mutableStateOf(false) }
    val hasNotificationPermission = remember(permissionTick, context) {
        NotificationHelper.hasNotificationPermission(context, RestNotification.CHANNEL_ID)
    }
    val loadedSettings = settings
    val showNotificationBanner = loadedSettings != null &&
        loadedSettings.workoutNotificationAsked &&
        !loadedSettings.workoutNotificationBannerDismissed &&
        !hasNotificationPermission

    // A navegação pode ser recusada (outra tela por cima): ao voltar a esta, a saída é tentada de novo.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        navigatedOut = false
        resumeTick++
    }
    LaunchedEffect(state.finishSummary, resumeTick) {
        val summary = state.finishSummary ?: return@LaunchedEffect
        if (showNotificationBanner) {
            container.appScope.launch { container.settings.dismissWorkoutNotificationBanner() }
        }
        if (!navigatedOut) {
            navigatedOut = true
            onFinished(summary.first, summary.second)
        }
    }
    LaunchedEffect(state.discarded, resumeTick) {
        if (state.discarded) {
            if (showNotificationBanner) {
                container.appScope.launch { container.settings.dismissWorkoutNotificationBanner() }
            }
            if (!navigatedOut) {
                navigatedOut = true
                onDiscard()
            }
        }
    }
    LaunchedEffect(state.closed, state.finishing, state.finishSummary, state.discarded, resumeTick) {
        if (state.closed && !state.finishing && state.finishSummary == null && !state.discarded && !navigatedOut) {
            navigatedOut = true
            onBack()
        }
    }

    var discardHandled by rememberSaveable(sessionId) { mutableStateOf(false) }
    LaunchedEffect(openDiscard, state.loaded) {
        if (!openDiscard) {
            discardHandled = false
        } else if (!discardHandled && state.loaded && state.session != null) {
            discardHandled = true
            vm.requestDiscard()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        permissionTick++
        container.appScope.launch { container.settings.markWorkoutNotificationAsked() }
    }
    LaunchedEffect(loadedSettings?.workoutNotificationAsked, hasNotificationPermission) {
        if (loadedSettings == null || loadedSettings.workoutNotificationAsked || askedThisSession) return@LaunchedEffect
        askedThisSession = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            container.settings.markWorkoutNotificationAsked()
        }
    }

    // Depois de o processo morrer no meio do descanso, o serviço e a notificação não voltam sozinhos.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        container.restTimer.ensureVisible()
        permissionTick++
        nowTick++
        vm.clearStaleDismissal()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.flush() }
    DisposableEffect(vm) { onDispose { vm.flush() } }

    val finishingOrDone = state.finishing || state.finishSummary != null
    SideEffect { onFinishingChange(finishingOrDone) }
    // Girar a tela no meio da gravação do fim não solta o passe: a Activity nova ainda espera o resumo.
    val hostActivity = LocalActivity.current
    DisposableEffect(Unit) {
        onDispose {
            if (hostActivity?.isChangingConfigurations != true) onFinishingChange(false)
        }
    }

    var hadPendingRemoval by remember { mutableStateOf(false) }
    LaunchedEffect(state.hasPendingRemoval) {
        if (hadPendingRemoval && !state.hasPendingRemoval) undoAnnouncer.dismiss()
        hadPendingRemoval = state.hasPendingRemoval
    }

    val haptic = rememberConfirmHaptic()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.confirmed) {
        if (state.confirmed) {
            haptic()
            focusManager.clearFocus()
            vm.confirmHandled()
        }
    }

    var noteExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var platesSessionExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }
    val barGrams by remember(container) {
        container.settings.settings.map { it.barGrams }.distinctUntilChanged()
    }.collectAsState(initial = DEFAULT_BAR_GRAMS)

    val actions = remember(vm, onBack, onAddExercise, onSwapExercise, undoWindow, onFinishingChange) {
        SessionActions(
            onBack = {
                vm.flush()
                vm.cancelPendingFinish()
                onBack()
            },
            onFinish = {
                onFinishingChange(true)
                vm.requestFinish()
            },
            onAddExercise = {
                vm.flush()
                onAddExercise()
            },
            onSwapExercise = { sessionExerciseId ->
                vm.flush()
                onSwapExercise(sessionExerciseId)
            },
            onRetry = {
                if (vm.hasPendingFinish) onFinishingChange(true)
                vm.retry()
            },
            onOpen = vm::open,
            onToggle = vm::toggle,
            onRemove = { setId ->
                if (vm.removeSet(setId, undoWindow())) {
                    undoAnnouncer.announce(R.string.session_set_removed) { vm.undoRemoveSet() }
                }
            },
            onAddSet = { vm.addSet(it, warmup = false) },
            onAddWarmup = { vm.addSet(it, warmup = true) },
            onConfirm = vm::confirmOpen,
            onDone = { vm.done(it) },
            onLoadChange = { id, text -> vm.typeLoad(id, text) },
            onRepsChange = { id, text -> vm.typeReps(id, text) },
            onStepLoad = vm::stepLoad,
            onStepReps = vm::stepReps,
            onStepTime = vm::stepTime,
            onStartTimedSet = vm::startTimedSet,
            onStopTimedSet = vm::stopTimedSet,
            onMinutesChange = vm::typeMinutes,
            onSecondsChange = vm::typeSeconds,
            onDistanceChange = vm::typeDistance,
            onStartStopwatch = vm::startStopwatch,
            onStopStopwatch = vm::stopStopwatch,
            onCommit = vm::commit,
            onShowLoad = { vm.showLoad(it) },
            onApplySuggestion = vm::applySuggestedLoad,
            onOpenNote = { noteExerciseId = it },
            onOpenPlates = { platesSessionExerciseId = it },
            onRemoveExercise = vm::removeExercise,
            onFocusHandled = { vm.focusHandled() },
            ignoresTap = vm::justChangedOpenSet,
        )
    }
    val imeVisible = WindowInsets.isImeVisible

    SessionContent(
        state = state,
        today = container.logicalDay.today(),
        elapsedMinutes = rememberElapsedMinutes(state.session?.startedAt, container.logicalDay::nowMillis),
        nowMillis = container.logicalDay::nowMillis,
        timer = container.restTimer,
        snackbarHostState = snackbarHostState,
        actions = actions,
        showNotificationDeniedBanner = showNotificationBanner,
        onOpenNotificationSettings = {
            val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                // System settings unavailable
            }
        },
        onDismissNotificationBanner = {
            container.appScope.launch { container.settings.dismissWorkoutNotificationBanner() }
        },
        timerBar = { RestTimerBar(timer = container.restTimer, sessionId = sessionId, imeVisible = imeVisible) },
    )

    FinishDialogs(
        prompt = state.finishPrompt,
        busy = state.finishing,
        onFinishWithout = {
            onFinishingChange(true)
            vm.finishWithoutPending()
        },
        onConfirmAll = {
            onFinishingChange(true)
            vm.confirmAllAndFinish()
        },
        onDiscard = {
            if (onDiscardRequest != null) {
                vm.dismissFinishPrompt()
                onDiscardRequest()
            } else {
                vm.discardSession()
            }
        },
        onDismiss = vm::dismissFinishPrompt,
    )

    val currentSession = state.session
    val isCurrentStale = remember(currentSession, nowTick, state.staleDismissed, state.finishPrompt) {
        currentSession != null &&
            currentSession.endedAt == null &&
            !state.staleDismissed &&
            state.finishPrompt == null &&
            isStale(currentSession, container.logicalDay.nowMillis())
    }
    if (isCurrentStale && currentSession != null) {
        val staleInfo = remember(currentSession) { currentSession.toStaleWorkoutInfo() }
        LaunchedEffect(Unit) { vm.staleDialogShown() }
        StaleWorkoutDialog(
            info = staleInfo,
            zone = container.zone(),
            busy = state.finishing,
            saveFailed = state.saveFailed,
            onFinishAtLastSet = {
                staleInfo.lastConfirmedAt?.let {
                    onFinishingChange(true)
                    vm.finishStale(it)
                }
            },
            onContinue = vm::continueStale,
            onDiscard = {
                if (onDiscardRequest != null) {
                    onDiscardRequest()
                } else {
                    vm.discardSession(fromStale = true)
                }
            },
            onRetry = {
                if (vm.hasPendingFinish) onFinishingChange(true)
                vm.retryStale()
            },
            onDismiss = vm::dismissStaleForVisit,
        )
    }

    val noteExercise = noteExerciseId?.let { id ->
        state.session?.exercises?.firstOrNull { it.exerciseId == id }
    }
    if (noteExercise != null) {
        ExerciseNoteDialog(
            initialNote = noteExercise.note.orEmpty(),
            onDismiss = { noteExerciseId = null },
            onSave = { text ->
                noteExerciseId = null
                vm.setNote(noteExercise.exerciseId, text)
            },
        )
    }

    val platesExercise = platesSessionExerciseId?.let { id ->
        state.session?.exercises?.firstOrNull { it.id == id }
    }
    if (platesExercise != null) {
        PlatesSheet(
            exerciseName = platesExercise.name,
            loadGrams = loadGramsForPlates(platesExercise, state),
            barGrams = barGrams,
            onBarGramsChange = { grams ->
                container.appScope.launch { container.settings.setBarGrams(grams) }
            },
            onDismiss = { platesSessionExerciseId = null },
        )
    }
}

@Composable
internal fun SessionContent(
    state: SessionUiState,
    today: LocalDate,
    elapsedMinutes: Int,
    nowMillis: () -> Long = System::currentTimeMillis,
    timer: RestTimer? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    actions: SessionActions = SessionActions(),
    showNotificationDeniedBanner: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    onDismissNotificationBanner: () -> Unit = {},
    timerBar: @Composable () -> Unit = {},
) {
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH).imePadding(),
            containerColor = background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = { TopBar(state.session?.name.orEmpty(), elapsedMinutes, state.session != null, actions) },
            bottomBar = {
                Column(Modifier.navigationBarsPadding().cancelTaps(actions.ignoresTap)) {
                    if (state.saveFailed) SaveFailed(actions.onRetry)
                    Box(Modifier.size(1.dp)) {
                        RecordAnnouncer(state)
                        if (timer != null && state.session != null) {
                            TimedSetAnnouncer(timer = timer, sessionId = state.session.id, session = state.session)
                        }
                    }
                    timerBar()
                }
            },
        ) { innerPadding ->
            // Antes de o banco responder não há vazio para mostrar.
            if (state.session != null) {
                Exercises(
                    state = state,
                    today = today,
                    nowMillis = nowMillis,
                    timer = timer,
                    actions = actions,
                    showNotificationDeniedBanner = showNotificationDeniedBanner,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onDismissNotificationBanner = onDismissNotificationBanner,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .cancelTaps(actions.ignoresTap),
                )
            }
        }
    }
}

/**
 * Depois de confirmar, a série encolhe e outra coisa aparece sob o dedo: o toque que começa nesse instante não
 * aciona nada. Só o levantar do dedo é consumido, então arrastar a lista continua valendo.
 */
private fun Modifier.cancelTaps(ignores: () -> Boolean): Modifier = pointerInput(ignores) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!ignores()) return@awaitEachGesture
        do {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            changes.filter { it.changedToUp() }.forEach { it.consume() }
        } while (changes.any { it.pressed })
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Exercises(
    state: SessionUiState,
    today: LocalDate,
    nowMillis: () -> Long,
    timer: RestTimer?,
    actions: SessionActions,
    showNotificationDeniedBanner: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onDismissNotificationBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = state.session ?: return
    val listState = rememberLazyListState()
    val editor = remember { BringIntoViewRequester() }
    val openSetId = state.openSetId
    var lastScrolledSetId by rememberSaveable(session.id) { mutableStateOf<Long?>(null) }
    var removeConfirmExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }

    // Só rola quando a série aberta muda ou há pedido de foco: voltar da escolha mantém a rolagem do usuário.
    LaunchedEffect(openSetId, state.focus?.setId) {
        val focusSetId = state.focus?.setId
        if (openSetId == null && focusSetId == null) return@LaunchedEffect
        if (focusSetId == null && openSetId == lastScrolledSetId) return@LaunchedEffect
        if (focusSetId != null) lastScrolledSetId = null
        val targetSetId = focusSetId ?: openSetId
        val index = session.exercises.indexOfFirst { exercise -> exercise.sets.any { it.id == targetSetId } }
        if (index < 0) return@LaunchedEffect
        val listIndex = if (showNotificationDeniedBanner) index + 1 else index
        withFrameNanos {}
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == listIndex }) {
            listState.animateScrollToItem(listIndex)
        }
        withFrameNanos {}
        editor.bringIntoView()
        lastScrolledSetId = openSetId
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        if (showNotificationDeniedBanner) {
            item(key = "notification_denied_banner") {
                NotificationDeniedBanner(
                    onOpenSettings = onOpenNotificationSettings,
                    onDismiss = onDismissNotificationBanner,
                )
            }
        }
        if (session.exercises.isEmpty()) {
            item(key = "empty") {
                EmptyState(icon = OrganizerIcons.Dumbbell, message = stringResource(R.string.session_empty))
            }
        }
        items(session.exercises, key = { it.id }) { exercise ->
            ExerciseCard(
                sessionId = session.id,
                exercise = exercise,
                state = state,
                today = today,
                nowMillis = nowMillis,
                timer = timer,
                actions = actions,
                onRequestRemove = {
                    if (exercise.sets.any { it.confirmedAt != null }) {
                        removeConfirmExerciseId = exercise.id
                    } else {
                        actions.onRemoveExercise(exercise.id)
                    }
                },
                editorModifier = Modifier.bringIntoViewRequester(editor),
            )
        }
        item(key = "footer") {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OrganizerOutlinedButton(
                    onClick = actions.onAddExercise,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.session_add_exercise))
                }
                val sets = session.exercises.flatMap { it.sets }
                if (sets.isNotEmpty() && sets.all { it.confirmedAt != null }) {
                    val colors = MaterialTheme.organizerColors
                    Button(
                        onClick = actions.onFinish,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.action,
                            contentColor = colors.onAction,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Text(stringResource(R.string.session_finish))
                    }
                }
            }
        }
    }

    val targetRemoveId = removeConfirmExerciseId
    if (targetRemoveId != null) {
        val colors = MaterialTheme.organizerColors
        AlertDialog(
            onDismissRequest = { removeConfirmExerciseId = null },
            title = { Text(stringResource(R.string.session_remove_exercise_title)) },
            text = { Text(stringResource(R.string.session_remove_exercise_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeConfirmExerciseId = null
                        actions.onRemoveExercise(targetRemoveId)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.session_remove_exercise_confirm), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { removeConfirmExerciseId = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** "Série 2" é a segunda entre as de trabalho; o aquecimento tem a sua própria contagem. */
private data class SetPosition(val warmup: Boolean, val number: Int, val total: Int)

private fun positionOf(exercise: SessionExercise, set: SessionSet): SetPosition {
    val same = exercise.sets.filter { it.warmup == set.warmup }
    return SetPosition(set.warmup, same.indexOfFirst { it.id == set.id } + 1, same.size)
}

@Composable
private fun spokenLabel(position: SetPosition): String = stringResource(
    if (position.warmup) R.string.session_warmup_spoken else R.string.session_set_spoken,
    position.number,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseCard(
    sessionId: Long,
    exercise: SessionExercise,
    state: SessionUiState,
    today: LocalDate,
    nowMillis: () -> Long,
    timer: RestTimer?,
    actions: SessionActions,
    onRequestRemove: () -> Unit,
    editorModifier: Modifier,
) {
    val colors = MaterialTheme.organizerColors
    val records = remember(exercise) { recordsOf(exercise) }
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Column(
                modifier = Modifier.padding(start = Space.l, end = Space.s, top = Space.s, bottom = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            size = 56.dp,
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_menu_swap)) },
                                onClick = {
                                    menuOpen = false
                                    actions.onSwapExercise(exercise.id)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_menu_note)) },
                                onClick = {
                                    menuOpen = false
                                    actions.onOpenNote(exercise.exerciseId)
                                },
                            )
                            if (exercise.equipment == Equipment.BARBELL) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.session_menu_plates)) },
                                    onClick = {
                                        menuOpen = false
                                        actions.onOpenPlates(exercise.id)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_menu_add_warmup)) },
                                onClick = {
                                    menuOpen = false
                                    actions.onAddWarmup(exercise.id)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.session_menu_remove), color = colors.alert) },
                                onClick = {
                                    menuOpen = false
                                    onRequestRemove()
                                },
                            )
                        }
                    }
                }
                Text(
                    text = numericDigits(keepUnits(lastTimeText(exercise.lastTime, exercise.type, today))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                    modifier = Modifier.padding(end = Space.m),
                )
                exercise.note?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        modifier = Modifier.padding(end = Space.m),
                    )
                }
                suggestedLoadGrams(exercise)?.let { suggested ->
                    val stacked = LocalDensity.current.fontScale >= 1.3f
                    val suggestionText = @Composable { modifier: Modifier ->
                        Text(
                            text = numericDigits(
                                stringResource(R.string.session_load_suggestion, formatKg(suggested)),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                            modifier = modifier,
                        )
                    }
                    val applyButton = @Composable {
                        TextButton(
                            onClick = { actions.onApplySuggestion(exercise.id) },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.action),
                            modifier = Modifier.heightIn(min = 56.dp),
                        ) {
                            Text(stringResource(R.string.session_apply_suggestion))
                        }
                    }
                    if (stacked) {
                        Column(Modifier.fillMaxWidth().padding(end = Space.m)) {
                            suggestionText(Modifier)
                            applyButton()
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(end = Space.m),
                            horizontalArrangement = Arrangement.spacedBy(Space.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            suggestionText(Modifier.weight(1f))
                            applyButton()
                        }
                    }
                }
            }

            exercise.sets.forEach { set ->
                key(set.id) {
                    val open = set.id == state.openSetId
                    val error = state.error?.takeIf { it.setId == set.id }?.kind
                    val position = positionOf(exercise, set)
                    val title = stringResource(
                        if (position.warmup) R.string.session_warmup_of else R.string.session_set_of,
                        position.number,
                        position.total,
                    )
                    if (open && (exercise.type == ExerciseType.LOAD_REPS || exercise.type == ExerciseType.BODYWEIGHT)) {
                        ActiveSetEditor(
                            setId = set.id,
                            sessionExerciseId = exercise.id,
                            title = title,
                            values = editorValues(exercise, set, state),
                            confirmed = set.confirmedAt != null,
                            record = records[set.id],
                            error = error,
                            focus = state.focus?.takeIf { it.setId == set.id }?.kind,
                            actions = actions,
                            modifier = editorModifier,
                        )
                    } else if (open && exercise.type == ExerciseType.TIME && timer != null) {
                        val targetSeconds = state.drafts[set.id]?.targetSeconds
                            ?: set.values.seconds
                            ?: exercise.targetSeconds
                            ?: 30
                        TimedSetEditor(
                            setId = set.id,
                            sessionId = sessionId,
                            title = title,
                            targetSeconds = targetSeconds.coerceAtLeast(1),
                            confirmed = set.confirmedAt != null,
                            record = records[set.id],
                            timer = timer,
                            actions = actions,
                            modifier = editorModifier,
                        )
                    } else if (open && exercise.type == ExerciseType.CARDIO) {
                        CardioSetEditor(
                            setId = set.id,
                            title = title,
                            values = cardioEditorValues(set, state),
                            stopwatchStartedAt = set.stopwatchStartedAt,
                            nowMillis = nowMillis,
                            confirmed = set.confirmedAt != null,
                            record = records[set.id],
                            error = error,
                            focus = state.focus?.takeIf { it.setId == set.id }?.kind,
                            actions = actions,
                            modifier = editorModifier,
                        )
                    } else {
                        SetRow(
                            label = if (position.warmup) {
                                stringResource(R.string.session_warmup_short, position.number)
                            } else {
                                position.number.toString()
                            },
                            spokenLabel = spokenLabel(position),
                            type = exercise.type,
                            values = set.values,
                            confirmed = set.confirmedAt != null,
                            record = records[set.id],
                            onOpen = { actions.onOpen(set.id) },
                            onToggle = { actions.onToggle(set.id, it) },
                            onRemove = { actions.onRemove(set.id) },
                            error = error?.let { errorText(it) },
                        )
                    }
                }
            }

            TextButton(
                onClick = { actions.onAddSet(exercise.id) },
                modifier = Modifier.padding(horizontal = Space.s, vertical = Space.xs).heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.session_add_set))
            }
        }
    }
}

internal fun loadGramsForPlates(exercise: SessionExercise, state: SessionUiState): Int? {
    fun effectiveLoad(set: SessionSet): Int? {
        val draft = state.drafts[set.id]?.load
        return if (draft != null) {
            if (draft.isBlank()) null else loadGramsOf(draft)?.takeIf { it <= MAX_LOAD_GRAMS }?.toInt()
        } else {
            set.values.loadGrams
        }
    }
    val openSet = state.openSetId?.let { id -> exercise.sets.firstOrNull { it.id == id } }
    return openSet?.let(::effectiveLoad)
        ?: exercise.sets.asReversed().firstNotNullOfOrNull(::effectiveLoad)
}

private fun editorValues(exercise: SessionExercise, set: SessionSet, state: SessionUiState): EditorValues {
    val draft = state.drafts[set.id]
    val hasLoad = exercise.type == ExerciseType.LOAD_REPS ||
        set.values.loadGrams != null ||
        draft?.load != null ||
        exercise.id in state.addedLoad
    val load = draft?.load ?: set.values.loadGrams?.let { formatKg(it).removeSuffix(" kg") }.orEmpty()
    return EditorValues(
        load = load.takeIf { hasLoad },
        reps = draft?.reps ?: set.values.reps?.toString().orEmpty(),
    )
}

private fun cardioEditorValues(set: SessionSet, state: SessionUiState): CardioEditorValues {
    val draft = state.drafts[set.id]
    val totalSeconds = set.values.seconds
    val minutes = draft?.minutes ?: totalSeconds?.div(60)?.toString().orEmpty()
    val seconds = draft?.seconds ?: totalSeconds?.rem(60)?.takeIf { it > 0 }?.toString()?.padStart(2, '0').orEmpty()
    val distance = draft?.distance ?: set.values.distanceMeters?.let(::distanceInputText).orEmpty()
    return CardioEditorValues(minutes = minutes, seconds = seconds, distance = distance)
}

/** "Finalizar" fica no topo, longe do polegar de propósito. */
@Composable
private fun TopBar(name: String, elapsedMinutes: Int, loaded: Boolean, actions: SessionActions) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = Space.s, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        OrganizerIconButton(
            icon = OrganizerIcons.Back,
            contentDescription = stringResource(R.string.common_back),
            onClick = actions.onBack,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
            if (loaded) {
                Text(
                    text = numericDigits(stringResource(R.string.session_elapsed, elapsedMinutes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
            }
        }
        if (loaded) {
            TextButton(onClick = actions.onFinish, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.session_finish))
            }
        }
    }
}

@Composable
private fun SaveFailed(onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Space.l, end = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Text(
            text = stringResource(R.string.session_save_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.organizerColors.alert,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 56.dp)) {
            Text(stringResource(R.string.session_retry))
        }
    }
}

/** O recorde é dito uma vez, sem diálogo. */
@Composable
private fun RecordAnnouncer(state: SessionUiState) {
    val notice = state.record
    val found = notice?.let { state.session?.find(it.setId) }
    val announcement = if (notice != null && found != null) {
        "${spokenLabel(positionOf(found.first, found.second))}, ${recordText(notice.kind)}"
    } else {
        ""
    }
    Box(
        Modifier
            .size(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            },
    )
}

/** Início e fim da série por tempo; fica sempre composto fora do editor para o fim ser lido mesmo ao fechar. */
@Composable
private fun TimedSetAnnouncer(timer: RestTimer, sessionId: Long, session: WorkoutSession?) {
    val timerState by timer.state.collectAsState()
    val resources = LocalResources.current
    var activeRun by remember { mutableStateOf<TimerRun?>(null) }
    var announcement by remember { mutableStateOf("") }

    LaunchedEffect(timerState, session) {
        val current = timerState
        if (current is TimerState.Running && current.run.sessionId == sessionId && current.run.kind == TimerKind.SET) {
            if (activeRun?.token != current.run.token) {
                activeRun = current.run
                announcement = resources.getString(R.string.timed_set_started, spokenDuration(current.run.totalSeconds))
            }
        } else {
            val pending = activeRun ?: return@LaunchedEffect
            val set = session?.find(pending.setId)?.second
            val endedByDeadline = current is TimerState.Ended && current.run.token == pending.token
            val movedToRest = current is TimerState.Running &&
                current.run.sessionId == sessionId &&
                current.run.kind == TimerKind.REST &&
                current.run.setId == pending.setId
            if (endedByDeadline || set?.confirmedAt != null || movedToRest) {
                val doneSeconds = set?.values?.seconds ?: pending.totalSeconds
                announcement = resources.getString(R.string.timed_set_finished, spokenDuration(doneSeconds))
                activeRun = null
            } else if (set == null && session != null) {
                activeRun = null
            } else if (current is TimerState.Idle) {
                delay(150)
                activeRun = null
            }
        }
    }

    Box(
        Modifier
            .size(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            },
    )
}

/** Minutos desde o começo do treino, atualizados a cada virada enquanto a tela está visível. */
@Composable
private fun rememberElapsedMinutes(startedAt: Long?, nowMillis: () -> Long): Int {
    val owner = LocalLifecycleOwner.current
    var minutes by remember(startedAt) {
        mutableIntStateOf(if (startedAt != null) workoutMinutes(startedAt, nowMillis()) else 0)
    }
    LaunchedEffect(startedAt, owner) {
        if (startedAt == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = nowMillis()
                minutes = workoutMinutes(startedAt, now)
                delay(millisUntilNextWorkoutMinute((now - startedAt).coerceAtLeast(0)))
            }
        }
    }
    return minutes
}

/** A tela fica ligada só aqui e com a preferência ligada. */
@Composable
private fun KeepScreenOn(container: AppContainer) {
    val enabled by remember(container) {
        container.settings.settings.map { it.workoutKeepScreenOn }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val window = LocalActivity.current?.window ?: return
    if (enabled) {
        DisposableEffect(window) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }
}

/** Com a fonte grande a linha quebra entre séries, nunca entre a carga, o "kg" e as repetições. */
private fun keepUnits(text: String): String = text.replace(" kg", "\u00A0kg").replace(" × ", "\u00A0×\u00A0")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationDeniedBanner(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceHigh,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(
                text = stringResource(R.string.session_notif_denied_message),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerOutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_notif_permission_action))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.rest_timer_close))
                }
            }
        }
    }
}
