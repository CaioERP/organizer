package com.personalorganizer.feature.training.session

import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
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
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.ui.common.CONTENT_MAX_WIDTH
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.appendNumeric
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Os toques da tela. */
internal class SessionActions(
    val onBack: () -> Unit = {},
    val onFinish: () -> Unit = {},
    val onAddExercise: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpen: (setId: Long) -> Unit = {},
    val onToggle: (setId: Long, checked: Boolean) -> Unit = { _, _ -> },
    val onRemove: (setId: Long) -> Unit = {},
    val onAddSet: (sessionExerciseId: Long) -> Unit = {},
    val onConfirm: (setId: Long) -> Unit = {},
    val onDone: (setId: Long) -> Unit = {},
    val onLoadChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onRepsChange: (setId: Long, text: String) -> Unit = { _, _ -> },
    val onStepLoad: (setId: Long, up: Boolean) -> Unit = { _, _ -> },
    val onStepReps: (setId: Long, up: Boolean) -> Unit = { _, _ -> },
    val onCommit: (setId: Long) -> Unit = {},
    val onShowLoad: (sessionExerciseId: Long) -> Unit = {},
    val onFocusHandled: () -> Unit = {},
    /** Verdadeiro quando um toque agora é o resto de um toque duplo em "Confirmar série". */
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
    onFinished: (Long) -> Unit,
    onDiscard: () -> Unit,
    onAddExercise: () -> Unit,
    onSwapExercise: (sessionExerciseId: Long) -> Unit,
) {
    val vm: SessionViewModel = viewModel(
        key = "session-$sessionId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SessionViewModel(
                    sessionId = sessionId,
                    sessions = container.sessions,
                    runner = container.workoutRunner,
                    appScope = container.appScope,
                    elapsedRealtime = SystemClock::elapsedRealtime,
                ) as T
        },
    )
    val state by vm.state.collectAsState()

    KeepScreenOn(container)
    LaunchedEffect(state.closed) { if (state.closed) onBack() }
    // Depois de o processo morrer no meio do descanso, o serviço e a notificação não voltam sozinhos.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { container.restTimer.ensureVisible() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.flush() }
    DisposableEffect(vm) { onDispose { vm.flush() } }

    val haptic = rememberConfirmHaptic()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.confirmed) {
        if (state.confirmed) {
            haptic()
            focusManager.clearFocus()
            vm.confirmHandled()
        }
    }

    val actions = remember(vm, onBack, onFinished, onAddExercise) {
        SessionActions(
            onBack = onBack,
            onFinish = { onFinished(sessionId) },
            onAddExercise = onAddExercise,
            onRetry = vm::retry,
            onOpen = vm::open,
            onToggle = vm::toggle,
            onRemove = { vm.removeSet(it) },
            onAddSet = { vm.addSet(it) },
            onConfirm = vm::confirmOpen,
            onDone = { vm.done(it) },
            onLoadChange = { id, text -> vm.typeLoad(id, text) },
            onRepsChange = { id, text -> vm.typeReps(id, text) },
            onStepLoad = vm::stepLoad,
            onStepReps = vm::stepReps,
            onCommit = vm::commit,
            onShowLoad = { vm.showLoad(it) },
            onFocusHandled = { vm.focusHandled() },
            ignoresTap = vm::justConfirmed,
        )
    }
    val imeVisible = WindowInsets.isImeVisible

    SessionContent(
        state = state,
        today = container.logicalDay.today(),
        elapsedMinutes = rememberElapsedMinutes(state.session?.startedAt, container.logicalDay::nowMillis),
        actions = actions,
        timerBar = { RestTimerBar(timer = container.restTimer, sessionId = sessionId, imeVisible = imeVisible) },
    )
}

@Composable
internal fun SessionContent(
    state: SessionUiState,
    today: LocalDate,
    elapsedMinutes: Int,
    actions: SessionActions = SessionActions(),
    timerBar: @Composable () -> Unit = {},
) {
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH).imePadding().cancelTaps(actions.ignoresTap),
            containerColor = background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { TopBar(state.session?.name.orEmpty(), elapsedMinutes, state.session != null, actions) },
            bottomBar = {
                Column(Modifier.navigationBarsPadding()) {
                    if (state.saveFailed) SaveFailed(actions.onRetry)
                    RecordAnnouncer(state)
                    timerBar()
                }
            },
        ) { innerPadding ->
            // Antes de o banco responder não há vazio para mostrar.
            if (state.session != null) {
                Exercises(state, today, actions, Modifier.fillMaxSize().padding(innerPadding))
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Exercises(
    state: SessionUiState,
    today: LocalDate,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    val session = state.session ?: return
    val listState = rememberLazyListState()
    val editor = remember { BringIntoViewRequester() }
    val openSetId = state.openSetId

    // Só rola quando a série aberta está fora da tela.
    LaunchedEffect(openSetId) {
        val index = session.exercises.indexOfFirst { exercise -> exercise.sets.any { it.id == openSetId } }
        if (index < 0) return@LaunchedEffect
        withFrameNanos {}
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.animateScrollToItem(index)
        withFrameNanos {}
        editor.bringIntoView()
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        if (session.exercises.isEmpty()) {
            item(key = "empty") {
                EmptyState(icon = OrganizerIcons.Dumbbell, message = stringResource(R.string.session_empty))
            }
        }
        items(session.exercises, key = { it.id }) { exercise ->
            ExerciseCard(exercise, state, today, actions, Modifier.bringIntoViewRequester(editor))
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

@Composable
private fun ExerciseCard(
    exercise: SessionExercise,
    state: SessionUiState,
    today: LocalDate,
    actions: SessionActions,
    editorModifier: Modifier,
) {
    val colors = MaterialTheme.organizerColors
    val records = remember(exercise) { recordsOf(exercise) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Column(
                modifier = Modifier.padding(start = Space.l, end = Space.l, top = Space.l, bottom = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = numericDigits(keepUnits(lastTimeText(exercise.lastTime, exercise.type, today))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                )
                exercise.note?.takeIf { it.isNotBlank() }?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                }
            }

            exercise.sets.forEach { set ->
                key(set.id) {
                    val open = set.id == state.openSetId &&
                        (exercise.type == ExerciseType.LOAD_REPS || exercise.type == ExerciseType.BODYWEIGHT)
                    val error = state.error?.takeIf { it.setId == set.id }?.kind
                    val position = positionOf(exercise, set)
                    if (open) {
                        ActiveSetEditor(
                            setId = set.id,
                            sessionExerciseId = exercise.id,
                            title = stringResource(
                                if (position.warmup) R.string.session_warmup_of else R.string.session_set_of,
                                position.number,
                                position.total,
                            ),
                            values = editorValues(exercise, set, state),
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
                modifier = Modifier.padding(horizontal = Space.s, vertical = Space.xs).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.session_add_set))
            }
        }
    }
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

/** Algarismos em `numeric`: o zero da Atkinson é cortado. */
private fun numericDigits(text: String): AnnotatedString = buildAnnotatedString {
    var start = 0
    for (match in Regex("""\d+(?:[,/]\d+)*""").findAll(text)) {
        append(text.substring(start, match.range.first))
        appendNumeric(match.value)
        start = match.range.last + 1
    }
    append(text.substring(start))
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
            TextButton(onClick = actions.onFinish, modifier = Modifier.heightIn(min = 48.dp)) {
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
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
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

/** Minutos desde o começo do treino, atualizados a cada virada enquanto a tela está visível. */
@Composable
private fun rememberElapsedMinutes(startedAt: Long?, nowMillis: () -> Long): Int {
    val owner = LocalLifecycleOwner.current
    var minutes by remember { mutableIntStateOf(0) }
    LaunchedEffect(startedAt, owner) {
        if (startedAt == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val elapsed = (nowMillis() - startedAt).coerceAtLeast(0)
                minutes = (elapsed / 60_000).toInt()
                delay(60_000 - elapsed % 60_000)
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
