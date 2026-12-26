package com.personalorganizer.feature.training.session

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.workout.TimerKind
import com.personalorganizer.core.workout.TimerRun
import com.personalorganizer.core.workout.TimerState
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.core.workout.currentRun
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MissingValue
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.missingValue
import com.personalorganizer.domain.workout.nextSetId
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Um toque antes disto depois que a série aberta muda (confirmar, concluir edição ou removê-la) é o mesmo toque, não um sobre a série seguinte. */
internal const val DOUBLE_TAP_MS = 500L

private enum class WriteKind { VALUES, CONFIRMATION, TIMED, STOPWATCH, REMOVAL, ADDITION, WARMUP_ADDITION, SUGGESTION, NOTE, EXERCISE_REMOVAL, FINISH, DISCARD, STALE }

private enum class FlushScope { NONE, SAME_EXERCISE, ALL }

private val SET_KINDS = setOf(WriteKind.VALUES, WriteKind.CONFIRMATION, WriteKind.TIMED, WriteKind.STOPWATCH, WriteKind.REMOVAL)
private val TERMINAL_KINDS = setOf(WriteKind.FINISH, WriteKind.DISCARD, WriteKind.STALE)
private val EXERCISE_KINDS = setOf(WriteKind.ADDITION, WriteKind.WARMUP_ADDITION, WriteKind.SUGGESTION, WriteKind.EXERCISE_REMOVAL)

/** O que um toque grava. [target] é a série, o exercício da sessão, ou o exercício da biblioteca em [WriteKind.NOTE]. */
private data class WriteKey(val target: Long, val kind: WriteKind)

private data class FailedWrite(val relatedSetIds: Set<Long>, val action: suspend () -> Unit)

/** O que foi digitado e ainda não está no banco; null no campo que não foi mexido. */
data class SetDraft(
    val load: String? = null,
    val reps: String? = null,
    val targetSeconds: Int? = null,
    val minutes: String? = null,
    val seconds: String? = null,
    val distance: String? = null,
)

enum class FieldErrorKind {
    MISSING_LOAD,
    MISSING_REPS,
    MISSING_TIME,
    MISSING_CARDIO,
    CARDIO_SECONDS_RANGE,
    CARDIO_TIME_RANGE,
    DISTANCE_RANGE,
    LOAD_RANGE,
}

data class FieldError(val setId: Long, val kind: FieldErrorKind)

data class RecordNotice(val setId: Long, val kind: RecordKind)

data class SessionUiState(
    val loaded: Boolean = false,
    /** O treino foi encerrado ou descartado: a tela sai. */
    val closed: Boolean = false,
    val session: WorkoutSession? = null,
    /** A série que a pessoa abriu ou que veio depois de uma confirmação. */
    val chosenSetId: Long? = null,
    val runningTimedSetId: Long? = null,
    val drafts: Map<Long, SetDraft> = emptyMap(),
    val error: FieldError? = null,
    /** Campo que deve receber o foco, uma vez. */
    val focus: FieldError? = null,
    /** Exercícios de peso do corpo em que se pediu o campo de carga. */
    val addedLoad: Set<Long> = emptySet(),
    val saveFailed: Boolean = false,
    /** Uma série acabou de ser confirmada: háptico e teclado fechado, uma vez. */
    val confirmed: Boolean = false,
    val record: RecordNotice? = null,
    val hasPendingRemoval: Boolean = false,
    val finishPrompt: FinishPrompt? = null,
    val finishing: Boolean = false,
    val finishSummary: Pair<Long, Int>? = null,
    val discarded: Boolean = false,
    val staleDismissed: Boolean = false,
) {
    /** A série aberta: a escolhida, a em contagem/cronômetro, ou a próxima pendente. Null com tudo confirmado. */
    val openSetId: Long?
        get() = session?.let { current ->
            chosenSetId?.takeIf { current.find(it) != null }
                ?: runningTimedSetId?.takeIf { current.find(it)?.second?.confirmedAt == null }
                ?: current.exercises.firstNotNullOfOrNull { ex ->
                    ex.sets.firstOrNull { it.confirmedAt == null && it.stopwatchStartedAt != null }?.id
                }
                ?: nextSetId(current, null)
        }
}

internal fun WorkoutSession.find(setId: Long): Pair<SessionExercise, SessionSet>? =
    exercises.firstNotNullOfOrNull { exercise ->
        exercise.sets.firstOrNull { it.id == setId }?.let { exercise to it }
    }

/**
 * O treino em andamento na tela. Os toques gravam em ordem e no escopo do app, para sair da tela não perder
 * nenhum; o que está sendo digitado fica em [SessionUiState.drafts] até ser gravado.
 */
class SessionViewModel(
    private val sessionId: Long,
    private val sessions: SessionRepository,
    private val exercises: ExerciseRepository,
    private val runner: WorkoutRunner,
    private val appScope: CoroutineScope,
    private val elapsedRealtime: () -> Long,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SessionUiState())
    private val pendingRemovals = PendingActionQueue(appScope)
    private val removalExerciseByKey = ConcurrentHashMap<String, Long>()

    val state: StateFlow<SessionUiState> = combine(
        mutableState,
        pendingRemovals.hidden,
        runner.timerState,
    ) { ui, hidden, timerState ->
        val filtered = if (hidden.isEmpty() || ui.session == null) {
            ui.session
        } else {
            ui.session.copy(
                exercises = ui.session.exercises.map { ex ->
                    ex.copy(sets = ex.sets.filterNot { setKey(it.id) in hidden })
                },
            )
        }
        val runningTimedSetId = timerState.currentRun
            ?.takeIf { it.sessionId == sessionId && it.kind == TimerKind.SET }
            ?.setId
        ui.copy(
            session = filtered,
            runningTimedSetId = runningTimedSetId,
            hasPendingRemoval = hidden.isNotEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SessionUiState(),
    )

    private val writes = Mutex()

    /** Gravações que falharam, na ordem, a última de cada chave; só mexidas dentro de [writes]. */
    private val failed = LinkedHashMap<WriteKey, FailedWrite>()

    @Volatile
    var hasPendingFinish: Boolean = false
        private set

    @Volatile
    private var lastOpenChangeAt: Long? = null

    @Volatile
    private var lastStopwatchTapAt: Long? = null

    init {
        viewModelScope.launch {
            sessions.observeSession(sessionId)
                .retryWhen { cause, _ ->
                    Log.e("SessionViewModel", "Falha ao ler o treino", cause)
                    delay(500)
                    true
                }
                .collect(::show)
        }
        var lastTimerState: TimerState = runner.timerState.value
        viewModelScope.launch {
            runner.timerState.collect { current ->
                val prevRun = (lastTimerState as? TimerState.Running)?.run
                val endedNaturally = prevRun != null &&
                    prevRun.sessionId == sessionId &&
                    prevRun.kind == TimerKind.SET &&
                    when (current) {
                        is TimerState.Ended -> current.run.token == prevRun.token
                        is TimerState.Running -> current.run.kind == TimerKind.REST && current.run.setId == prevRun.setId
                        TimerState.Idle -> false
                    }
                if (endedNaturally) lastOpenChangeAt = elapsedRealtime()
                lastTimerState = current
            }
        }
    }

    private fun show(session: WorkoutSession?) = mutableState.update {
        val previous = it.session
        val previousOpen = it.openSetId
        val chosen = it.chosenSetId
        val advancedChosen = if (
            session != null &&
            chosen != null &&
            previous?.find(chosen)?.second?.confirmedAt == null &&
            session.find(chosen)?.second?.confirmedAt != null
        ) {
            nextSetId(session, chosen)
        } else {
            chosen
        }
        val next = it.copy(
            loaded = true,
            session = session ?: it.session,
            chosenSetId = advancedChosen,
            closed = it.closed || (it.finishSummary == null && !it.discarded && (session == null || session.endedAt != null)),
        )
        if (
            previous != null &&
            session != null &&
            previousOpen != null &&
            previousOpen != next.openSetId &&
            previous.find(previousOpen)?.let { it.first.type == ExerciseType.TIME && it.second.confirmedAt == null } == true &&
            session.find(previousOpen)?.second?.confirmedAt != null
        ) {
            lastOpenChangeAt = elapsedRealtime()
        }
        next
    }

    /** Verdadeiro no instante seguinte a uma troca da série aberta: o que chega agora é o resto de um toque duplo. */
    fun justChangedOpenSet(): Boolean = lastOpenChangeAt?.let { elapsedRealtime() - it < DOUBLE_TAP_MS } == true

    private fun isTimedSetEnding(setId: Long): Boolean {
        val ended = (runner.timerState.value as? TimerState.Ended)?.run ?: return false
        return ended.sessionId == sessionId && ended.kind == TimerKind.SET && ended.setId == setId
    }

    fun confirmOpen(setId: Long) {
        if (justChangedOpenSet() || isTimedSetEnding(setId)) return
        lastOpenChangeAt = elapsedRealtime()
        confirm(setId, moveOn = true)
    }

    /** A caixa de seleção da linha: só a da série aberta passa para a próxima. */
    fun toggle(setId: Long, checked: Boolean) {
        if (checked) {
            confirm(setId, moveOn = setId == state.value.openSetId)
        } else {
            val exerciseId = exerciseIdOf(setId)
            write(WriteKey(setId, WriteKind.CONFIRMATION), FlushScope.SAME_EXERCISE, flushExerciseId = exerciseId) {
                runner.unconfirm(setId)
                reload()
            }
        }
    }

    fun open(setId: Long) {
        val previous = state.value.openSetId
        mutableState.update { it.copy(chosenSetId = setId, error = null, focus = null) }
        if (previous != null && previous != setId) commit(previous)
    }

    /** "Concluir edição" numa série já confirmada. */
    fun done(setId: Long) {
        if (justChangedOpenSet()) return
        lastOpenChangeAt = elapsedRealtime()
        val exerciseId = exerciseIdOf(setId)
        write(WriteKey(setId, WriteKind.VALUES), FlushScope.SAME_EXERCISE, flushExerciseId = exerciseId) {
            if (save(setId)) {
                lastOpenChangeAt = elapsedRealtime()
                mutableState.update { it.copy(chosenSetId = it.chosenSetId.takeIf { id -> id != setId }) }
            } else {
                lastOpenChangeAt = null
            }
        }
    }

    fun typeLoad(setId: Long, text: String) = type(setId) {
        it.copy(load = filterLoadInput(text))
    }

    fun typeReps(setId: Long, text: String) = type(setId) {
        it.copy(reps = filterRepsInput(text))
    }

    fun stepLoad(setId: Long, up: Boolean) {
        val snapshot = mutableState.value
        val (exercise, set) = snapshot.session?.find(setId) ?: return
        val next = stepLoadText(
            typedText = snapshot.drafts[setId]?.load,
            storedGrams = set.values.loadGrams,
            stepGrams = exercise.loadStepGrams,
            up = up,
        ) ?: return
        typeLoad(setId, next)
        commit(setId)
    }

    fun stepReps(setId: Long, up: Boolean) {
        val snapshot = mutableState.value
        val (_, set) = snapshot.session?.find(setId) ?: return
        val next = stepRepsText(
            typedText = snapshot.drafts[setId]?.reps,
            storedReps = set.values.reps,
            up = up,
        ) ?: return
        typeReps(setId, next)
        commit(setId)
    }

    fun stepTime(setId: Long, up: Boolean) {
        val snapshot = mutableState.value
        val (exercise, set) = snapshot.session?.find(setId) ?: return
        val current = snapshot.drafts[setId]?.targetSeconds
            ?: set.values.seconds
            ?: exercise.targetSeconds
            ?: 30
        val next = stepTimeSeconds(current, up)
        if (next == current && set.values.seconds != null) return
        type(setId) { it.copy(targetSeconds = next) }
        commit(setId)
    }

    fun startTimedSet(setId: Long) {
        if (justChangedOpenSet() || isTimedSetEnding(setId)) return
        lastOpenChangeAt = elapsedRealtime()
        var firstTry = true
        write(WriteKey(setId, WriteKind.TIMED), FlushScope.ALL) {
            val repeating = !firstTry
            firstTry = false
            // Repetir um "Começar" que falhou não pode trocar uma contagem ou descanso já em curso.
            val timerBusy = runner.timerState.value is TimerState.Running ||
                (runner.timerState.value as? TimerState.Ended)?.run?.kind == TimerKind.SET
            if (save(setId) && !(repeating && timerBusy)) runner.startTimedSet(setId)
        }
    }

    fun stopTimedSet(setId: Long) {
        if (justChangedOpenSet()) return
        lastOpenChangeAt = elapsedRealtime()
        // O tempo cumprido é o do toque, mesmo que a gravação só passe numa nova tentativa.
        val tappedAt = runner.timerNow()
        var measured: Pair<TimerRun, Int>? = null
        write(WriteKey(setId, WriteKind.TIMED), FlushScope.ALL) {
            val open = state.value.openSetId
            runner.stopTimedSet(setId, tappedAt, previous = measured) { measured = it }
            val updated = reload()
            val done = updated?.find(setId)?.second?.confirmedAt != null
            if (done) {
                val record = updated.exercises.firstNotNullOfOrNull { recordsOf(it)[setId] }
                val anotherTimedRunning = runner.timerState.value.currentRun?.let {
                    it.kind == TimerKind.SET && it.setId != setId
                } == true
                lastOpenChangeAt = elapsedRealtime()
                mutableState.update {
                    it.copy(
                        chosenSetId = if (anotherTimedRunning) open else nextSetId(updated, setId),
                        error = null,
                        focus = null,
                        confirmed = true,
                        record = record?.let { kind -> RecordNotice(setId, kind) },
                    )
                }
            } else {
                mutableState.update { it.copy(chosenSetId = open) }
            }
        }
    }

    fun typeMinutes(setId: Long, text: String) = type(setId) {
        it.copy(minutes = text.filter(Char::isDigit).take(CARDIO_MINUTES_LENGTH))
    }

    fun typeSeconds(setId: Long, text: String) = type(setId) {
        it.copy(seconds = text.filter(Char::isDigit).take(CARDIO_SECONDS_LENGTH))
    }

    fun typeDistance(setId: Long, text: String) = type(setId) {
        it.copy(distance = filterDistanceInput(text))
    }

    fun startStopwatch(setId: Long) {
        if (justChangedStopwatch()) return
        lastStopwatchTapAt = elapsedRealtime()
        val exerciseId = exerciseIdOf(setId)
        mutableState.update { ui ->
            val current = ui.drafts[setId] ?: SetDraft()
            val updated = current.copy(minutes = null, seconds = null)
            val nextDrafts = if (updated == SetDraft()) ui.drafts - setId else ui.drafts + (setId to updated)
            ui.copy(drafts = nextDrafts, error = ui.error?.takeIf { e -> e.setId != setId })
        }
        write(WriteKey(setId, WriteKind.STOPWATCH), FlushScope.SAME_EXERCISE, flushExerciseId = exerciseId) {
            save(setId)
            sessions.startStopwatch(setId)
            reload()
        }
    }

    fun stopStopwatch(setId: Long) {
        if (justChangedStopwatch()) return
        lastStopwatchTapAt = elapsedRealtime()
        val exerciseId = exerciseIdOf(setId)
        mutableState.update { ui ->
            val current = ui.drafts[setId] ?: SetDraft()
            val updated = current.copy(minutes = null, seconds = null)
            val nextDrafts = if (updated == SetDraft()) ui.drafts - setId else ui.drafts + (setId to updated)
            ui.copy(drafts = nextDrafts, error = ui.error?.takeIf { e -> e.setId != setId })
        }
        write(WriteKey(setId, WriteKind.STOPWATCH), FlushScope.SAME_EXERCISE, flushExerciseId = exerciseId) {
            sessions.stopStopwatch(setId)
            reload()
        }
    }

    private fun justChangedStopwatch(): Boolean =
        lastStopwatchTapAt?.let { elapsedRealtime() - it < DOUBLE_TAP_MS } == true

    /** Grava o que foi digitado na série (saída do campo). */
    fun commit(setId: Long) {
        val key = setKey(setId)
        if (key in pendingRemovals.hidden.value) return
        if (setId in mutableState.value.drafts) {
            val exerciseId = exerciseIdOf(setId)
            write(WriteKey(setId, WriteKind.VALUES), FlushScope.SAME_EXERCISE, flushExerciseId = exerciseId) { save(setId) }
        }
    }

    /** A tela saiu de vista, parou ou vai finalizar. */
    fun flush() {
        val hidden = pendingRemovals.hidden.value
        mutableState.value.drafts.keys.filterNot { setKey(it) in hidden }.forEach(::commit)
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            pendingRemovals.flush()
        }
    }

    fun removeSet(setId: Long, windowMs: Long = UNDO_WINDOW_MS): Boolean {
        if (justChangedOpenSet()) return false
        val exerciseId = exerciseIdOf(setId) ?: return false
        if (setId == state.value.openSetId) lastOpenChangeAt = elapsedRealtime()
        runner.clearTimedSetIfActive(setId)
        val key = setKey(setId)
        removalExerciseByKey[key] = exerciseId
        undoableRemovalSetId = setId
        pendingRemovals.submit(key, windowMs) {
            removalExerciseByKey.remove(key)
            writes.withLock {
                dropTerminalFailures()
                attempt(WriteKey(setId, WriteKind.REMOVAL)) {
                    runner.removeSet(setId)
                    reload()
                    mutableState.update { it.copy(drafts = it.drafts - setId) }
                }
            }
        }
        return true
    }

    /** O set da remoção que aguarda o Desfazer; só a última pedida pode ser desfeita. */
    @Volatile
    private var undoableRemovalSetId: Long? = null

    /** Desfazer devolve a série: uma remoção anterior que falhou não pode mais apagá-la no "Tentar de novo". */
    fun undoRemoveSet(): Boolean {
        val setId = undoableRemovalSetId
        val undone = pendingRemovals.undo()
        if (undone && setId != null) {
            appScope.launch(start = CoroutineStart.UNDISPATCHED) {
                writes.withLock {
                    failed.remove(WriteKey(setId, WriteKind.REMOVAL))
                    syncPendingFinish()
                    if (failed.isEmpty()) mutableState.update { it.copy(saveFailed = false) }
                }
            }
        }
        return undone
    }

    fun addSet(sessionExerciseId: Long, warmup: Boolean = false) {
        flushDraftsFor(sessionExerciseId)
        var added = false
        write(WriteKey(sessionExerciseId, if (warmup) WriteKind.WARMUP_ADDITION else WriteKind.ADDITION), FlushScope.SAME_EXERCISE, flushExerciseId = sessionExerciseId) {
            if (!added) {
                sessions.addSet(sessionExerciseId, warmup = warmup)
                added = true
            }
            reload()
        }
    }

    fun applySuggestedLoad(sessionExerciseId: Long) {
        flushDraftsFor(sessionExerciseId)
        write(WriteKey(sessionExerciseId, WriteKind.SUGGESTION), FlushScope.SAME_EXERCISE, flushExerciseId = sessionExerciseId) {
            sessions.applySuggestedLoad(sessionExerciseId)
            reload()
        }
    }

    fun setNote(exerciseId: Long, note: String?) {
        val sessionExerciseId = state.value.session?.exercises?.firstOrNull { it.exerciseId == exerciseId }?.id
        write(WriteKey(exerciseId, WriteKind.NOTE), FlushScope.SAME_EXERCISE, flushExerciseId = sessionExerciseId) {
            exercises.setNote(exerciseId, note)
            reload()
        }
    }

    fun removeExercise(sessionExerciseId: Long) {
        val setIds = state.value.session?.exercises
            ?.firstOrNull { it.id == sessionExerciseId }
            ?.sets?.map { it.id }.orEmpty().toSet()
        write(
            key = WriteKey(sessionExerciseId, WriteKind.EXERCISE_REMOVAL),
            flushScope = FlushScope.SAME_EXERCISE,
            flushExerciseId = sessionExerciseId,
            relatedSetIds = setIds,
        ) {
            runner.removeExercise(sessionExerciseId)
            reload()
            mutableState.update { ui ->
                ui.copy(
                    drafts = ui.drafts - setIds,
                    error = ui.error?.takeIf { it.setId !in setIds },
                    focus = ui.focus?.takeIf { it.setId !in setIds },
                    addedLoad = ui.addedLoad - sessionExerciseId,
                )
            }
        }
    }

    fun showLoad(sessionExerciseId: Long) =
        mutableState.update { it.copy(addedLoad = it.addedLoad + sessionExerciseId) }

    /**
     * O "Tentar de novo" da barra nunca encerra nem apaga o treino por conta própria: o que mudou desde a falha
     * (exercício trocado, série removida, descanso) não passa por aqui. Repete as gravações comuns; se alguma falhar de
     * novo, a barra continua. Depois, um descarte volta a pedir a confirmação e um fim volta a ser pedido como se a
     * pessoa tivesse tocado em "Finalizar", relendo o treino.
     */
    fun retry() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Uma remoção em espera sai antes de repetir gravações comuns (uma confirmação não pode calcular a próxima
            // série com a removida). Só um fim ou descarte falho segue sem isso: a remoção continua com o Desfazer.
            var terminal: List<Pair<WriteKey, FailedWrite>> = emptyList()
            val hasCommonFailure = writes.withLock {
                val hasCommon = failed.keys.any { it.kind !in TERMINAL_KINDS }
                if (hasCommon) {
                    terminal = failed.filter { it.key.kind in TERMINAL_KINDS }.toList()
                }
                hasCommon
            }
            if (hasCommonFailure) {
                try {
                    pendingRemovals.flush()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // A falha da remoção fica na lista de falhas; aqui só não pode derrubar o app.
                }
            }
            var again: (() -> Unit)? = null
            writes.withLock {
                val pending = failed.map { it.key to it.value }
                val ending = pending.filter { it.first.kind in TERMINAL_KINDS }.ifEmpty { terminal }
                failed.clear()
                syncPendingFinish()
                mutableState.update { it.copy(saveFailed = false) }
                pending.filter { it.first.kind !in TERMINAL_KINDS }
                    .forEach { (key, item) -> attempt(key, item.relatedSetIds, item.action) }
                if (failed.isNotEmpty()) {
                    ending.forEach { (key, item) -> failed[key] = item }
                    syncPendingFinish()
                    return@withLock
                }
                ending.forEach { (key, item) ->
                    when (key.kind) {
                        WriteKind.DISCARD -> again = ::requestDiscard
                        WriteKind.FINISH -> if (again == null) again = ::requestFinish
                        else -> attempt(key, item.relatedSetIds, item.action)
                    }
                }
            }
            again?.invoke()
        }
    }

    /** O diálogo de treino parado é modal: nada muda por baixo, então repetir usa o horário que a pessoa escolheu. */
    fun retryStale() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                val pending = failed.map { it.key to it.value }
                failed.clear()
                syncPendingFinish()
                // Repetir o fim do treino também é "finalizando": sem isso, o banco fecha a sessão antes do resumo
                // e a tela sairia pelo caminho de "treino encerrado".
                val ending = pending.any { it.first.kind in TERMINAL_KINDS }
                mutableState.update { it.copy(saveFailed = false, finishing = it.finishing || ending) }
                try {
                    pending.forEach { (key, item) -> attempt(key, item.relatedSetIds, item.action) }
                } finally {
                    if (ending) mutableState.update { it.copy(finishing = false) }
                }
            }
        }
    }

    /** O que a pessoa escolheu no próprio aviso de treino parado; só isso o "Tentar de novo" dele repete. */
    @Volatile
    private var staleChoiceMade = false

    /** O aviso de treino parado apareceu: um fim ou descarte que falhou antes dele não é o que se escolheu aqui. */
    fun staleDialogShown() {
        if (staleChoiceMade) return
        cancelPendingFinish()
    }

    /** Quem desistiu de finalizar ou descartar não pode ver o "Tentar de novo" repetir isso depois. */
    fun cancelPendingFinish() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock { dropTerminalFailures() }
        }
    }

    private fun dropTerminalFailures() {
        failed.keys.removeAll { it.kind in TERMINAL_KINDS }
        syncPendingFinish()
        if (failed.isEmpty()) mutableState.update { it.copy(saveFailed = false) }
    }

    fun requestFinish() {
        val currentUi = mutableState.value
        if (currentUi.finishing || currentUi.finishSummary != null || currentUi.discarded) return
        mutableState.update { it.copy(finishing = true) }
        flushAndRun(WriteKind.FINISH) {
            attempt(WriteKey(sessionId, WriteKind.FINISH)) {
                val current = reload()
                if (current == null || current.endedAt != null) {
                    mutableState.update { it.copy(closed = true) }
                    return@attempt
                }
                val sets = current.exercises.flatMap { it.sets }
                val confirmedCount = sets.count { it.confirmedAt != null }
                val pendingCount = sets.size - confirmedCount
                when {
                    confirmedCount == 0 -> mutableState.update {
                        it.copy(finishPrompt = FinishPrompt.Discard(nothingConfirmed = true))
                    }
                    pendingCount > 0 -> mutableState.update {
                        it.copy(finishPrompt = FinishPrompt.PendingSets(pendingCount))
                    }
                    else -> finishNow(endedAt = null, skipped = 0)
                }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    /** Encerra a sessão. Se não encerrou e ela segue aberta, é falha: a pessoa vê "Tentar de novo", não um sucesso. */
    private suspend fun finishNow(endedAt: Long?, skipped: Int) {
        if (runner.finish(sessionId, endedAt = endedAt)) {
            mutableState.update { it.copy(finishSummary = sessionId to skipped) }
        } else {
            val current = reload()
            check(current == null || current.endedAt != null) { "finish refused" }
        }
    }

    private fun finishBlocked(): Boolean {
        val ui = mutableState.value
        return ui.finishing || ui.finishSummary != null || ui.discarded
    }

    fun finishWithoutPending() {
        if (finishBlocked()) return
        mutableState.update { it.copy(finishing = true, finishPrompt = null) }
        flushAndRun(WriteKind.FINISH) {
            attempt(WriteKey(sessionId, WriteKind.FINISH)) {
                if (runner.finish(sessionId)) {
                    mutableState.update { it.copy(finishSummary = sessionId to 0) }
                } else {
                    mutableState.update { it.copy(finishPrompt = FinishPrompt.Discard(nothingConfirmed = true)) }
                }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun confirmAllAndFinish() {
        if (finishBlocked()) return
        mutableState.update { it.copy(finishing = true, finishPrompt = null) }
        flushAndRun(WriteKind.FINISH) {
            var skippedSoFar: Int? = null
            attempt(WriteKey(sessionId, WriteKind.FINISH)) {
                val skipped = skippedSoFar ?: runner.confirmAll(sessionId).also { skippedSoFar = it }
                if (runner.finish(sessionId)) {
                    mutableState.update { it.copy(finishSummary = sessionId to skipped) }
                } else {
                    mutableState.update { it.copy(finishPrompt = FinishPrompt.Discard(nothingConfirmed = true)) }
                }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun requestDiscard() {
        // O estado combinado chega depois do gravado: um "Nada foi confirmado" errado sairia dele.
        val current = mutableState.value.session
        val nothingConfirmed = current?.exercises?.flatMap { it.sets }?.none { it.confirmedAt != null } ?: true
        mutableState.update { it.copy(finishPrompt = FinishPrompt.Discard(nothingConfirmed)) }
    }

    fun discardSession(fromStale: Boolean = false) {
        if (finishBlocked()) return
        if (fromStale) staleChoiceMade = true
        mutableState.update { it.copy(finishing = true, finishPrompt = null) }
        flushAndRun(WriteKind.DISCARD) {
            attempt(WriteKey(sessionId, WriteKind.DISCARD)) {
                runner.discard(sessionId)
                // O treino foi embora: só agora as falhas anteriores perdem o sentido.
                failed.clear()
                syncPendingFinish()
                mutableState.update { it.copy(discarded = true, saveFailed = false) }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun dismissFinishPrompt() {
        mutableState.update { it.copy(finishPrompt = null) }
        cancelPendingFinish()
    }

    fun finishStale(endedAt: Long) {
        if (finishBlocked()) return
        staleChoiceMade = true
        mutableState.update { it.copy(finishing = true) }
        flushAndRun(WriteKind.FINISH) {
            attempt(WriteKey(sessionId, WriteKind.FINISH)) { finishNow(endedAt = endedAt, skipped = 0) }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun continueStale() {
        if (finishBlocked()) return
        staleChoiceMade = true
        mutableState.update { it.copy(finishing = true) }
        flushAndRun(WriteKind.STALE) {
            attempt(WriteKey(sessionId, WriteKind.STALE)) {
                runner.touch(sessionId)
                reload()
                staleChoiceMade = false
                mutableState.update { it.copy(staleDismissed = false) }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun dismissStaleForVisit() {
        staleChoiceMade = false
        mutableState.update { it.copy(staleDismissed = true) }
        cancelPendingFinish()
    }

    fun clearStaleDismissal() = mutableState.update { it.copy(staleDismissed = false) }

    /**
     * Roda [action] depois de gravar o que está digitado e a remoção em espera. Descartar não depende de erro de campo
     * nem de gravação anterior que falhou: o treino vai embora. Finalizar espera as gravações das séries e para num
     * valor digitado que não serve, abrindo essa série; um erro de "falta a carga" ou parecido não segura nada.
     * Uma ação nova de fim de treino substitui a que tinha falhado.
     */
    private fun flushAndRun(kind: WriteKind, action: suspend () -> Unit) {
        val hidden = pendingRemovals.hidden.value
        mutableState.value.drafts.keys.filterNot { setKey(it) in hidden }.forEach(::commit)
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                pendingRemovals.flush()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // A remoção em espera fica na lista de falhas da própria fila; aqui só não pode derrubar o app.
            }
            writes.withLock {
                dropTerminalFailures()
                val ui = mutableState.value
                if (kind == WriteKind.DISCARD) {
                    mutableState.update { it.copy(error = null) }
                } else {
                    val invalid = ui.error?.takeIf { it.setId in ui.drafts }
                    when {
                        failed.isNotEmpty() -> {
                            staleChoiceMade = false
                            mutableState.update { it.copy(finishing = false, saveFailed = true) }
                            return@withLock
                        }
                        invalid != null && kind == WriteKind.FINISH -> {
                            // O aviso de treino parado fecha, para a série com o erro aparecer.
                            staleChoiceMade = false
                            mutableState.update {
                                it.copy(finishing = false, chosenSetId = invalid.setId, focus = invalid, staleDismissed = true)
                            }
                            return@withLock
                        }
                        else -> mutableState.update { it.copy(error = null) }
                    }
                }
                action()
            }
        }
    }

    fun focusHandled() = mutableState.update { it.copy(focus = null) }

    fun confirmHandled() = mutableState.update { it.copy(confirmed = false) }

    private fun confirm(setId: Long, moveOn: Boolean) {
        write(WriteKey(setId, WriteKind.CONFIRMATION), FlushScope.ALL) {
            val open = state.value.openSetId
            if (!save(setId)) {
                lastOpenChangeAt = null
                mutableState.update { it.copy(chosenSetId = setId, focus = it.error) }
                return@write
            }
            when (val result = runner.confirm(setId)) {
                is ConfirmResult.Missing -> {
                    lastOpenChangeAt = null
                    val type = state.value.session?.find(setId)?.first?.type
                    val kind = missingErrorKind(type ?: ExerciseType.LOAD_REPS, result.what)
                    val error = FieldError(setId, kind)
                    mutableState.update { it.copy(chosenSetId = setId, error = error, focus = error) }
                }
                is ConfirmResult.Confirmed -> {
                    val record = reload()?.exercises?.firstNotNullOfOrNull { recordsOf(it)[setId] }
                    // O prazo do toque duplo conta de quando a próxima série aparece. Marcar a caixa de outra série
                    // não move nada, então não abre prazo.
                    if (moveOn) lastOpenChangeAt = elapsedRealtime()
                    mutableState.update {
                        it.copy(
                            chosenSetId = if (moveOn) result.nextSetId else open,
                            error = null,
                            focus = null,
                            confirmed = true,
                            record = record?.let { kind -> RecordNotice(setId, kind) },
                        )
                    }
                }
                ConfirmResult.Unchanged -> Unit
            }
        }
    }

    /** Falso quando o valor não serve: ele fica no campo, com a frase do erro. */
    private suspend fun save(setId: Long): Boolean {
        val draft = mutableState.value.drafts[setId] ?: return true
        val found = reload()?.find(setId)
        if (found == null) {
            mutableState.update { it.copy(drafts = it.drafts - setId) }
            return true
        }
        val (exercise, set) = found
        var values: SetValues = set.values
        draft.load?.let { text ->
            val (grams, err) = parseLoadGrams(text)
            if (err != null) return reject(setId, err)
            values = values.copy(loadGrams = grams)
        }
        draft.reps?.let { text -> values = values.copy(reps = text.toIntOrNull()?.takeIf { it > 0 }) }
        draft.targetSeconds?.let { sec ->
            values = values.copy(seconds = sec.coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS))
        }
        if (draft.minutes != null || draft.seconds != null) {
            val minText = draft.minutes ?: (set.values.seconds?.div(60))?.toString().orEmpty()
            val secText = draft.seconds ?: (set.values.seconds?.rem(60))?.toString().orEmpty()
            val (total, err) = parseCardioSeconds(minText, secText)
            if (err != null) return reject(setId, err)
            values = values.copy(seconds = total)
        }
        draft.distance?.let { text ->
            val (meters, err) = parseDistanceMeters(text)
            if (err != null) return reject(setId, err)
            values = values.copy(distanceMeters = meters)
        }
        if (set.confirmedAt != null) {
            missingValue(exercise.type, values)?.let {
                return reject(setId, missingErrorKind(exercise.type, it))
            }
        }
        if (values != set.values) {
            sessions.updateValues(setId, values)
            reload()
        }
        // Se digitaram mais enquanto gravava, o rascunho novo fica.
        mutableState.update { if (it.drafts[setId] == draft) it.copy(drafts = it.drafts - setId) else it }
        settle(WriteKey(setId, WriteKind.VALUES), emptySet())
        return true
    }

    private fun reject(setId: Long, kind: FieldErrorKind): Boolean {
        mutableState.update { it.copy(error = FieldError(setId, kind)) }
        return false
    }

    private fun type(setId: Long, change: (SetDraft) -> SetDraft) {
        mutableState.update {
            it.copy(
                drafts = it.drafts + (setId to change(it.drafts[setId] ?: SetDraft())),
                error = it.error?.takeIf { error -> error.setId != setId },
            )
        }
        // Digitar já é mexer no treino: quem estava com um fim falho não o repete por cima disso.
        if (mutableState.value.saveFailed) cancelPendingFinish()
    }

    /** O banco já respondeu quando isto volta: o estado não mostra o valor antigo ao largar o rascunho. */
    private suspend fun reload(): WorkoutSession? =
        sessions.observeSession(sessionId).first().also(::show)

    private fun flushDraftsFor(sessionExerciseId: Long) {
        val setIds = state.value.session?.exercises
            ?.firstOrNull { it.id == sessionExerciseId }
            ?.sets?.map { it.id }.orEmpty().toSet()
        setIds.filter { it in mutableState.value.drafts }.forEach(::commit)
    }

    private fun exerciseIdOf(setId: Long): Long? = state.value.session?.find(setId)?.first?.id

    private fun hasPendingRemovalFor(exerciseId: Long): Boolean =
        pendingRemovals.hidden.value.any { removalExerciseByKey[it] == exerciseId }

    private fun setKey(setId: Long): String = "session_set_$setId"

    private fun write(
        key: WriteKey,
        flushScope: FlushScope = FlushScope.NONE,
        flushExerciseId: Long? = null,
        relatedSetIds: Set<Long> = emptySet(),
        action: suspend () -> Unit,
    ) {
        val shouldFlush = when (flushScope) {
            FlushScope.NONE -> false
            FlushScope.SAME_EXERCISE -> flushExerciseId != null && hasPendingRemovalFor(flushExerciseId)
            FlushScope.ALL -> pendingRemovals.hidden.value.isNotEmpty()
        }
        // Limpa e dispara a remoção antes da fila de gravação sem suspender, para o segundo toque não furar a fila.
        if (shouldFlush) {
            appScope.launch(start = CoroutineStart.UNDISPATCHED) {
                pendingRemovals.flush()
            }
        }
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                // Mexer no treino depois de um fim que falhou é querer continuar nele: o "Tentar de novo" não repete o fim.
                dropTerminalFailures()
                attempt(key, relatedSetIds, action)
            }
        }
    }

    private suspend fun attempt(
        key: WriteKey,
        relatedSetIds: Set<Long> = emptySet(),
        action: suspend () -> Unit,
    ) {
        try {
            action()
            settle(key, relatedSetIds)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            lastOpenChangeAt = null
            dropSuperseded(key, relatedSetIds)
            failed[key] = FailedWrite(relatedSetIds, action)
            syncPendingFinish()
            mutableState.update { it.copy(saveFailed = true) }
        }
    }

    /** O que [key] grava acabou de dar certo: uma falha que ele supera não pode mais ser repetida. */
    private fun settle(key: WriteKey, relatedSetIds: Set<Long>) {
        dropSuperseded(key, relatedSetIds)
        syncPendingFinish()
        if (failed.isEmpty()) mutableState.update { it.copy(saveFailed = false) }
    }

    private fun syncPendingFinish() {
        hasPendingFinish = failed.keys.any { it.kind in TERMINAL_KINDS }
    }

    private fun dropSuperseded(key: WriteKey, relatedSetIds: Set<Long>) {
        failed.remove(key)
        when (key.kind) {
            // Mexer na série depois de uma remoção que falhou é querer a série.
            WriteKind.VALUES, WriteKind.CONFIRMATION, WriteKind.TIMED, WriteKind.STOPWATCH ->
                failed.remove(key.copy(kind = WriteKind.REMOVAL))
            WriteKind.REMOVAL -> failed.keys.removeAll {
                it.target == key.target && it.kind in SET_KINDS && it.kind != WriteKind.REMOVAL
            }
            WriteKind.ADDITION, WriteKind.WARMUP_ADDITION, WriteKind.SUGGESTION, WriteKind.NOTE, WriteKind.FINISH, WriteKind.DISCARD, WriteKind.STALE -> Unit
            WriteKind.EXERCISE_REMOVAL -> failed.keys.removeAll {
                (it.target == key.target && it.kind in EXERCISE_KINDS) ||
                    (it.target in relatedSetIds && it.kind in SET_KINDS)
            }
        }
    }
}
