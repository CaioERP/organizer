package com.personalorganizer.feature.training.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.workout.WorkoutRunner
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.domain.workout.ConfirmResult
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
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Um toque antes disto depois de "Confirmar série" é o mesmo toque, não um sobre a série seguinte. */
internal const val DOUBLE_TAP_MS = 500L

private const val MAX_LOAD_GRAMS = 1_000_000
private const val MAX_REPS = 999
internal const val LOAD_LENGTH = 7
internal const val REPS_LENGTH = 3

private enum class WriteKind { VALUES, CONFIRMATION, REMOVAL, ADDITION }

/** O que um toque grava. [target] é a série; em [WriteKind.ADDITION], o exercício. */
private data class WriteKey(val target: Long, val kind: WriteKind)

/** O que foi digitado e ainda não está no banco; null no campo que não foi mexido. */
data class SetDraft(val load: String? = null, val reps: String? = null)

enum class FieldErrorKind { MISSING_LOAD, MISSING_REPS, MISSING_TIME, LOAD_RANGE }

data class FieldError(val setId: Long, val kind: FieldErrorKind)

data class RecordNotice(val setId: Long, val kind: RecordKind)

data class SessionUiState(
    val loaded: Boolean = false,
    /** O treino foi encerrado ou descartado: a tela sai. */
    val closed: Boolean = false,
    val session: WorkoutSession? = null,
    /** A série que a pessoa abriu ou que veio depois de uma confirmação. */
    val chosenSetId: Long? = null,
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
) {
    /** A série aberta: a escolhida ou a próxima pendente. Null com tudo confirmado. */
    val openSetId: Long?
        get() = session?.let { current ->
            chosenSetId?.takeIf { current.find(it) != null } ?: nextSetId(current, null)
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
    private val runner: WorkoutRunner,
    private val appScope: CoroutineScope,
    private val elapsedRealtime: () -> Long,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = mutableState.asStateFlow()

    private val writes = Mutex()

    /** Gravações que falharam, na ordem, a última de cada chave; só mexidas dentro de [writes]. */
    private val failed = LinkedHashMap<WriteKey, suspend () -> Unit>()

    @Volatile
    private var lastConfirmAt: Long? = null

    init {
        viewModelScope.launch { sessions.observeSession(sessionId).collect(::show) }
    }

    private fun show(session: WorkoutSession?) = mutableState.update {
        it.copy(
            loaded = true,
            session = session ?: it.session,
            closed = it.closed || session == null || session.endedAt != null,
        )
    }

    /** Verdadeiro no instante seguinte a uma confirmação: o que chega agora é o resto de um toque duplo. */
    fun justConfirmed(): Boolean = lastConfirmAt?.let { elapsedRealtime() - it < DOUBLE_TAP_MS } == true

    fun confirmOpen(setId: Long) {
        if (justConfirmed()) return
        lastConfirmAt = elapsedRealtime()
        confirm(setId, moveOn = true)
    }

    /** A caixa de seleção da linha: só a da série aberta passa para a próxima. */
    fun toggle(setId: Long, checked: Boolean) {
        if (checked) {
            confirm(setId, moveOn = setId == mutableState.value.openSetId)
        } else {
            write(WriteKey(setId, WriteKind.CONFIRMATION)) {
                runner.unconfirm(setId)
                reload()
            }
        }
    }

    fun open(setId: Long) {
        val previous = mutableState.value.openSetId
        mutableState.update { it.copy(chosenSetId = setId, error = null, focus = null) }
        if (previous != null && previous != setId) commit(previous)
    }

    /** "Concluir edição" numa série já confirmada. */
    fun done(setId: Long) = write(WriteKey(setId, WriteKind.VALUES)) {
        if (save(setId)) mutableState.update { it.copy(chosenSetId = it.chosenSetId.takeIf { id -> id != setId }) }
    }

    fun typeLoad(setId: Long, text: String) = type(setId) {
        it.copy(load = text.filter { char -> char.isDigit() || char == ',' || char == '.' }.take(LOAD_LENGTH))
    }

    fun typeReps(setId: Long, text: String) = type(setId) {
        it.copy(reps = text.filter(Char::isDigit).take(REPS_LENGTH))
    }

    fun stepLoad(setId: Long, up: Boolean) {
        val (exercise, set) = mutableState.value.session?.find(setId) ?: return
        val typed = mutableState.value.drafts[setId]?.load
        val current = if (typed != null) loadGramsOf(typed) else set.values.loadGrams?.toLong()
        if (current == null && !up) return
        val step = if (up) exercise.loadStepGrams else -exercise.loadStepGrams
        val next = ((current ?: 0L) + step).coerceIn(0L, MAX_LOAD_GRAMS.toLong()).toInt()
        typeLoad(setId, formatKg(next).removeSuffix(" kg"))
        commit(setId)
    }

    fun stepReps(setId: Long, up: Boolean) {
        val (_, set) = mutableState.value.session?.find(setId) ?: return
        val typed = mutableState.value.drafts[setId]?.reps
        val current = if (typed != null) typed.toIntOrNull() else set.values.reps
        if (current == null && !up) return
        val next = ((current ?: 0) + if (up) 1 else -1).coerceIn(1, MAX_REPS)
        typeReps(setId, next.toString())
        commit(setId)
    }

    /** Grava o que foi digitado na série (saída do campo). */
    fun commit(setId: Long) {
        if (setId in mutableState.value.drafts) write(WriteKey(setId, WriteKind.VALUES)) { save(setId) }
    }

    /** A tela saiu de vista. */
    fun flush() = mutableState.value.drafts.keys.forEach(::commit)

    fun removeSet(setId: Long) = write(WriteKey(setId, WriteKind.REMOVAL)) {
        sessions.removeSet(setId)
        reload()
        mutableState.update { it.copy(drafts = it.drafts - setId) }
    }

    fun addSet(sessionExerciseId: Long) = write(WriteKey(sessionExerciseId, WriteKind.ADDITION)) {
        sessions.addSet(sessionExerciseId, warmup = false)
        reload()
    }

    fun showLoad(sessionExerciseId: Long) =
        mutableState.update { it.copy(addedLoad = it.addedLoad + sessionExerciseId) }

    fun retry() {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                val pending = failed.map { it.key to it.value }
                failed.clear()
                mutableState.update { it.copy(saveFailed = false) }
                pending.forEach { (key, action) -> attempt(key, action) }
            }
        }
    }

    fun focusHandled() = mutableState.update { it.copy(focus = null) }

    fun confirmHandled() = mutableState.update { it.copy(confirmed = false) }

    private fun confirm(setId: Long, moveOn: Boolean) = write(WriteKey(setId, WriteKind.CONFIRMATION)) {
        val open = mutableState.value.openSetId
        if (!save(setId)) {
            lastConfirmAt = null
            mutableState.update { it.copy(chosenSetId = setId, focus = it.error) }
            return@write
        }
        when (val result = runner.confirm(setId)) {
            is ConfirmResult.Missing -> {
                lastConfirmAt = null
                val error = FieldError(setId, result.what.errorKind)
                mutableState.update { it.copy(chosenSetId = setId, error = error, focus = error) }
            }
            is ConfirmResult.Confirmed -> {
                val record = reload()?.exercises?.firstNotNullOfOrNull { recordsOf(it)[setId] }
                // O prazo do toque duplo conta de quando a próxima série aparece. Marcar a caixa de outra série
                // não move nada, então não abre prazo.
                if (moveOn) lastConfirmAt = elapsedRealtime()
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
        if (set.confirmedAt != null) {
            missingValue(exercise.type, values)?.let { return reject(setId, it.errorKind) }
        }
        if (values != set.values) {
            sessions.updateValues(setId, values)
            reload()
        }
        // Se digitaram mais enquanto gravava, o rascunho novo fica.
        mutableState.update { if (it.drafts[setId] == draft) it.copy(drafts = it.drafts - setId) else it }
        settle(WriteKey(setId, WriteKind.VALUES))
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

    private fun write(key: WriteKey, action: suspend () -> Unit) {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) { writes.withLock { attempt(key, action) } }
    }

    private suspend fun attempt(key: WriteKey, action: suspend () -> Unit) {
        try {
            action()
            settle(key)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            lastConfirmAt = null
            failed.remove(key)
            failed[key] = action
            mutableState.update { it.copy(saveFailed = true) }
        }
    }

    /** O que [key] grava acabou de dar certo: uma falha que ele supera não pode mais ser repetida. */
    private fun settle(key: WriteKey) {
        failed.remove(key)
        when (key.kind) {
            // Mexer na série depois de uma remoção que falhou é querer a série.
            WriteKind.VALUES, WriteKind.CONFIRMATION -> failed.remove(key.copy(kind = WriteKind.REMOVAL))
            WriteKind.REMOVAL -> failed.keys.removeAll { it.target == key.target && it.kind != WriteKind.ADDITION }
            WriteKind.ADDITION -> Unit
        }
        if (failed.isEmpty()) mutableState.update { it.copy(saveFailed = false) }
    }
}

private val MissingValue.errorKind: FieldErrorKind
    get() = when (this) {
        MissingValue.LOAD -> FieldErrorKind.MISSING_LOAD
        MissingValue.REPS -> FieldErrorKind.MISSING_REPS
        MissingValue.TIME -> FieldErrorKind.MISSING_TIME
    }

/** "42,5" ou "42.5" → 42500; null se não é um número. */
private fun loadGramsOf(text: String): Long? {
    val number = text.trim().replace(',', '.').removeSuffix(".")
    val complete = if (number.startsWith(".")) "0$number" else number
    return complete.toBigDecimalOrNull()?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
}
