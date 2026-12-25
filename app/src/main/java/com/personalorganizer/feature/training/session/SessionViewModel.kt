package com.personalorganizer.feature.training.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.workout.TimerKind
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
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.domain.workout.missingValue
import com.personalorganizer.domain.workout.nextSetId
import com.personalorganizer.domain.workout.recordsOf
import com.personalorganizer.ui.common.PendingActionQueue
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Um toque antes disto depois que a série aberta muda (confirmar, concluir edição ou removê-la) é o mesmo toque, não um sobre a série seguinte. */
internal const val DOUBLE_TAP_MS = 500L

private const val MAX_LOAD_GRAMS = 1_000_000
private const val MAX_DISTANCE_METERS = 1_000_000
private const val MAX_REPS = 999
internal const val MIN_TIME_SECONDS = 5
internal const val MAX_TIME_SECONDS = 7_200
internal const val TIME_STEP_SECONDS = 5
private const val MAX_CARDIO_MINUTES = 1_440
internal const val LOAD_LENGTH = 7
internal const val REPS_LENGTH = 3
internal const val CARDIO_MINUTES_LENGTH = 4
internal const val CARDIO_SECONDS_LENGTH = 2
internal const val DISTANCE_LENGTH = 7

private enum class WriteKind { VALUES, CONFIRMATION, TIMED, STOPWATCH, REMOVAL, ADDITION, SUGGESTION, NOTE, EXERCISE_REMOVAL, FINISH, DISCARD, STALE }

private enum class FlushScope { NONE, SAME_EXERCISE, ALL }

private val SET_KINDS = setOf(WriteKind.VALUES, WriteKind.CONFIRMATION, WriteKind.TIMED, WriteKind.STOPWATCH, WriteKind.REMOVAL)
private val TERMINAL_KINDS = setOf(WriteKind.FINISH, WriteKind.DISCARD, WriteKind.STALE)
private val EXERCISE_KINDS = setOf(WriteKind.ADDITION, WriteKind.SUGGESTION, WriteKind.EXERCISE_REMOVAL)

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
    private var lastOpenChangeAt: Long? = null

    @Volatile
    private var lastStopwatchTapAt: Long? = null

    init {
        viewModelScope.launch { sessions.observeSession(sessionId).collect(::show) }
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
        it.copy(load = text.filter { char -> char.isDigit() || char == ',' || char == '.' }.take(LOAD_LENGTH))
    }

    fun typeReps(setId: Long, text: String) = type(setId) {
        it.copy(reps = text.filter(Char::isDigit).take(REPS_LENGTH))
    }

    fun stepLoad(setId: Long, up: Boolean) {
        val (exercise, set) = state.value.session?.find(setId) ?: return
        val typed = mutableState.value.drafts[setId]?.load
        val current = if (typed != null) loadGramsOf(typed) else set.values.loadGrams?.toLong()
        if (current == null && !up) return
        val step = if (up) exercise.loadStepGrams else -exercise.loadStepGrams
        val next = ((current ?: 0L) + step).coerceIn(0L, MAX_LOAD_GRAMS.toLong()).toInt()
        typeLoad(setId, formatKg(next).removeSuffix(" kg"))
        commit(setId)
    }

    fun stepReps(setId: Long, up: Boolean) {
        val (_, set) = state.value.session?.find(setId) ?: return
        val typed = mutableState.value.drafts[setId]?.reps
        val current = if (typed != null) typed.toIntOrNull() else set.values.reps
        if (current == null && !up) return
        val next = ((current ?: 0) + if (up) 1 else -1).coerceIn(1, MAX_REPS)
        typeReps(setId, next.toString())
        commit(setId)
    }

    fun stepTime(setId: Long, up: Boolean) {
        val (exercise, set) = state.value.session?.find(setId) ?: return
        val current = mutableState.value.drafts[setId]?.targetSeconds
            ?: set.values.seconds
            ?: exercise.targetSeconds
            ?: 30
        if ((current <= MIN_TIME_SECONDS && !up) || (current >= MAX_TIME_SECONDS && up)) return
        val next = if (up) {
            ((current / TIME_STEP_SECONDS + 1) * TIME_STEP_SECONDS).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
        } else {
            ((current - 1) / TIME_STEP_SECONDS * TIME_STEP_SECONDS).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
        }
        if (next == current && set.values.seconds != null) return
        type(setId) { it.copy(targetSeconds = next) }
        commit(setId)
    }

    fun startTimedSet(setId: Long) {
        if (justChangedOpenSet() || isTimedSetEnding(setId)) return
        lastOpenChangeAt = elapsedRealtime()
        write(WriteKey(setId, WriteKind.TIMED), FlushScope.ALL) {
            if (save(setId)) runner.startTimedSet(setId)
        }
    }

    fun stopTimedSet(setId: Long) {
        if (justChangedOpenSet()) return
        lastOpenChangeAt = elapsedRealtime()
        write(WriteKey(setId, WriteKind.TIMED), FlushScope.ALL) {
            val open = state.value.openSetId
            runner.stopTimedSet(setId)
            val updated = reload()
            val done = updated?.find(setId)?.second?.confirmedAt != null
            if (done) {
                val record = updated.exercises.firstNotNullOfOrNull { recordsOf(it)[setId] }
                lastOpenChangeAt = elapsedRealtime()
                mutableState.update {
                    it.copy(
                        chosenSetId = nextSetId(updated, setId),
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
        pendingRemovals.submit(key, windowMs) {
            removalExerciseByKey.remove(key)
            writes.withLock {
                attempt(WriteKey(setId, WriteKind.REMOVAL)) {
                    runner.removeSet(setId)
                    reload()
                    mutableState.update { it.copy(drafts = it.drafts - setId) }
                }
            }
        }
        return true
    }

    fun undoRemoveSet(): Boolean = pendingRemovals.undo()

    fun addSet(sessionExerciseId: Long, warmup: Boolean = false) {
        flushDraftsFor(sessionExerciseId)
        write(WriteKey(sessionExerciseId, WriteKind.ADDITION), FlushScope.SAME_EXERCISE, flushExerciseId = sessionExerciseId) {
            sessions.addSet(sessionExerciseId, warmup = warmup)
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

    fun retry() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                val pending = failed.map { it.key to it.value }
                failed.clear()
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

    /** Quem desistiu de finalizar ou descartar não pode ver o "Tentar de novo" repetir isso depois. */
    fun cancelPendingFinish() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock { dropTerminalFailures() }
        }
    }

    private fun dropTerminalFailures() {
        failed.keys.removeAll { it.kind in TERMINAL_KINDS }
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
        val current = state.value.session
        val nothingConfirmed = current?.exercises?.flatMap { it.sets }?.none { it.confirmedAt != null } ?: true
        mutableState.update { it.copy(finishPrompt = FinishPrompt.Discard(nothingConfirmed)) }
    }

    fun discardSession() {
        if (finishBlocked()) return
        mutableState.update { it.copy(finishing = true, finishPrompt = null) }
        flushAndRun(WriteKind.DISCARD) {
            attempt(WriteKey(sessionId, WriteKind.DISCARD)) {
                runner.discard(sessionId)
                mutableState.update { it.copy(discarded = true) }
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
        mutableState.update { it.copy(finishing = true) }
        flushAndRun(WriteKind.FINISH) {
            attempt(WriteKey(sessionId, WriteKind.FINISH)) { finishNow(endedAt = endedAt, skipped = 0) }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun continueStale() {
        if (finishBlocked()) return
        mutableState.update { it.copy(finishing = true) }
        flushAndRun(WriteKind.STALE) {
            attempt(WriteKey(sessionId, WriteKind.STALE)) {
                runner.touch(sessionId)
                reload()
                mutableState.update { it.copy(staleDismissed = false) }
            }
            mutableState.update { it.copy(finishing = false) }
        }
    }

    fun dismissStaleForVisit() {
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
                    failed.clear()
                    mutableState.update { it.copy(saveFailed = false, error = null) }
                } else {
                    val invalid = ui.error?.takeIf { it.setId in ui.drafts }
                    when {
                        failed.isNotEmpty() -> {
                            mutableState.update { it.copy(finishing = false, saveFailed = true) }
                            return@withLock
                        }
                        invalid != null && kind == WriteKind.FINISH -> {
                            mutableState.update { it.copy(finishing = false, chosenSetId = invalid.setId, focus = invalid) }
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
                    val kind = if (type == ExerciseType.CARDIO && result.what == MissingValue.TIME) {
                        FieldErrorKind.MISSING_CARDIO
                    } else {
                        result.what.errorKind
                    }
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
            val grams = if (text.isBlank()) {
                null
            } else {
                loadGramsOf(text) ?: return reject(setId, FieldErrorKind.MISSING_LOAD)
            }
            if (grams != null && grams > MAX_LOAD_GRAMS) return reject(setId, FieldErrorKind.LOAD_RANGE)
            values = values.copy(loadGrams = grams?.toInt())
        }
        draft.reps?.let { text -> values = values.copy(reps = text.toIntOrNull()?.takeIf { it > 0 }) }
        draft.targetSeconds?.let { sec ->
            values = values.copy(seconds = sec.coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS))
        }
        if (draft.minutes != null || draft.seconds != null) {
            val minText = draft.minutes ?: (set.values.seconds?.div(60))?.toString().orEmpty()
            val secText = draft.seconds ?: (set.values.seconds?.rem(60))?.toString().orEmpty()
            val sec = if (secText.isBlank()) 0 else secText.toIntOrNull() ?: return reject(setId, FieldErrorKind.CARDIO_SECONDS_RANGE)
            if (sec !in 0..59) return reject(setId, FieldErrorKind.CARDIO_SECONDS_RANGE)
            val min = if (minText.isBlank()) 0 else minText.toIntOrNull() ?: return reject(setId, FieldErrorKind.CARDIO_TIME_RANGE)
            if (min > MAX_CARDIO_MINUTES) return reject(setId, FieldErrorKind.CARDIO_TIME_RANGE)
            val total = min * 60 + sec
            values = values.copy(seconds = total.takeIf { it > 0 })
        }
        draft.distance?.let { text ->
            val meters = if (text.isBlank()) {
                null
            } else {
                distanceMetersOf(text) ?: return reject(setId, FieldErrorKind.MISSING_CARDIO)
            }
            if (meters != null && meters > MAX_DISTANCE_METERS) return reject(setId, FieldErrorKind.DISTANCE_RANGE)
            values = values.copy(distanceMeters = meters?.toInt()?.takeIf { it > 0 })
        }
        if (set.confirmedAt != null) {
            missingValue(exercise.type, values)?.let {
                val kind = if (exercise.type == ExerciseType.CARDIO && it == MissingValue.TIME) {
                    FieldErrorKind.MISSING_CARDIO
                } else {
                    it.errorKind
                }
                return reject(setId, kind)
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

    private fun type(setId: Long, change: (SetDraft) -> SetDraft) = mutableState.update {
        it.copy(
            drafts = it.drafts + (setId to change(it.drafts[setId] ?: SetDraft())),
            error = it.error?.takeIf { error -> error.setId != setId },
        )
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
            writes.withLock { attempt(key, relatedSetIds, action) }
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
            mutableState.update { it.copy(saveFailed = true) }
        }
    }

    /** O que [key] grava acabou de dar certo: uma falha que ele supera não pode mais ser repetida. */
    private fun settle(key: WriteKey, relatedSetIds: Set<Long>) {
        dropSuperseded(key, relatedSetIds)
        if (failed.isEmpty()) mutableState.update { it.copy(saveFailed = false) }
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
            WriteKind.ADDITION, WriteKind.SUGGESTION, WriteKind.NOTE, WriteKind.FINISH, WriteKind.DISCARD, WriteKind.STALE -> Unit
            WriteKind.EXERCISE_REMOVAL -> failed.keys.removeAll {
                (it.target == key.target && it.kind in EXERCISE_KINDS) ||
                    (it.target in relatedSetIds && it.kind in SET_KINDS)
            }
        }
    }
}

private val MissingValue.errorKind: FieldErrorKind
    get() = when (this) {
        MissingValue.LOAD -> FieldErrorKind.MISSING_LOAD
        MissingValue.REPS -> FieldErrorKind.MISSING_REPS
        MissingValue.TIME -> FieldErrorKind.MISSING_TIME
    }

/** "42,5" ou "42.5" → 42500; null se não é um número. */
internal fun loadGramsOf(text: String): Long? {
    val number = text.trim().replace(',', '.').removeSuffix(".")
    val complete = if (number.startsWith(".")) "0$number" else number
    return complete.toBigDecimalOrNull()?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
}

/** "3,25" ou "3.25" → 3250; acima de 1.000 km devolve `MAX_DISTANCE_METERS + 1`; null se não é um número. */
internal fun distanceMetersOf(text: String): Long? {
    val number = text.trim().replace(',', '.').removeSuffix(".")
    if (number.isEmpty()) return null
    val complete = if (number.startsWith(".")) "0$number" else number
    val meters = complete.toBigDecimalOrNull()?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP) ?: return null
    return if (meters > BigDecimal.valueOf(MAX_DISTANCE_METERS.toLong())) {
        MAX_DISTANCE_METERS + 1L
    } else {
        meters.toLong()
    }
}

/** Aceita dígitos, uma vírgula ou ponto, e até duas casas decimais. */
internal fun filterDistanceInput(text: String): String {
    val out = StringBuilder()
    var decimals = -1
    for (ch in text) {
        when {
            ch.isDigit() -> {
                if (decimals >= 2) continue
                out.append(ch)
                if (decimals >= 0) decimals++
            }
            (ch == ',' || ch == '.') && decimals < 0 -> {
                out.append(ch)
                decimals = 0
            }
        }
        if (out.length >= DISTANCE_LENGTH) break
    }
    return out.toString()
}
