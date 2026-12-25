package com.personalorganizer.feature.training.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.repo.DraftExercise
import com.personalorganizer.data.repo.DraftProblem
import com.personalorganizer.data.repo.DraftSet
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.HistoryRepository
import com.personalorganizer.data.repo.SaveDraftResult
import com.personalorganizer.data.repo.SessionDraft
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.domain.workout.DEFAULT_LOAD_STEP_GRAMS
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.feature.training.session.FieldErrorKind
import com.personalorganizer.feature.training.session.SetParseResult
import com.personalorganizer.feature.training.session.distanceInputText
import com.personalorganizer.feature.training.session.filterCardioMinutesInput
import com.personalorganizer.feature.training.session.filterCardioSecondsInput
import com.personalorganizer.feature.training.session.filterDistanceInput
import com.personalorganizer.feature.training.session.filterLoadInput
import com.personalorganizer.feature.training.session.filterRepsInput
import com.personalorganizer.feature.training.session.parseEditorSetValues
import com.personalorganizer.feature.training.session.stepLoadText
import com.personalorganizer.feature.training.session.stepRepsText
import com.personalorganizer.feature.training.session.stepTimeSeconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class EditorSetDraft(
    val key: String,
    val id: Long?,
    val warmup: Boolean,
    val loadText: String?,
    val repsText: String,
    val targetSeconds: Int?,
    val minutesText: String,
    val secondsText: String,
    val distanceText: String,
)

data class EditorExerciseDraft(
    val key: String,
    val id: Long?,
    val exerciseId: Long,
    val name: String,
    val type: ExerciseType,
    val loadStepGrams: Int,
    val sets: List<EditorSetDraft>,
)

/** Onde a tela leva a pessoa quando "Salvar" recusa: o primeiro erro, no campo ou no seletor. */
sealed interface EditorFocus {
    data object Date : EditorFocus
    data object Start : EditorFocus
    data object End : EditorFocus
    data class SetField(val setKey: String, val kind: FieldErrorKind) : EditorFocus
}

data class SessionEditorUiState(
    val loaded: Boolean = false,
    val closed: Boolean = false,
    val gone: Boolean = false,
    val saving: Boolean = false,
    val adding: Boolean = false,
    val saveFailed: Boolean = false,
    val workoutName: String = "",
    val today: LocalDate = LocalDate.now(),
    val day: LocalDate = LocalDate.now(),
    val start: LocalTime = LocalTime.MIDNIGHT,
    val end: LocalTime = LocalTime.MIDNIGHT,
    val endsNextDay: Boolean = false,
    val dirty: Boolean = false,
    val exercises: List<EditorExerciseDraft> = emptyList(),
    val setErrors: Map<String, FieldErrorKind> = emptyMap(),
    val noSetsError: Boolean = false,
    val futureDayError: Boolean = false,
    val futureStartError: Boolean = false,
    val futureEndError: Boolean = false,
    val loadFailed: Boolean = false,
    val addFailed: Boolean = false,
    val focus: EditorFocus? = null,
)

@Serializable
private data class PersistedSet(
    val key: String,
    val id: Long?,
    val warmup: Boolean,
    val loadText: String?,
    val repsText: String,
    val targetSeconds: Int?,
    val minutesText: String,
    val secondsText: String,
    val distanceText: String,
)

@Serializable
private data class PersistedExercise(
    val key: String,
    val id: Long?,
    val exerciseId: Long,
    val name: String,
    val type: ExerciseType,
    val loadStepGrams: Int,
    val sets: List<PersistedSet>,
)

@Serializable
private data class PersistedDraft(
    val epochDay: Long,
    val startNanoOfDay: Long,
    val endNanoOfDay: Long,
    val exercises: List<PersistedExercise>,
)

@Serializable
private data class PersistedEditorState(
    val workoutName: String,
    val initial: PersistedDraft,
    val current: PersistedDraft,
    val nextKey: Int,
)

private val editorJson = Json { ignoreUnknownKeys = true }

class SessionEditorViewModel(
    private val sessionId: Long,
    private val history: HistoryRepository,
    private val sessions: SessionRepository,
    private val exercises: ExerciseRepository,
    private val logicalDay: LogicalDay,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val saveDraft: suspend (SessionDraft) -> SaveDraftResult = history::save,
    private val loadDraft: suspend (Long) -> SessionDraft? = history::draftOf,
    private val loadExercise: suspend (Long) -> Exercise? = exercises::get,
) : ViewModel() {
    private val handleKey = "session_editor_state_$sessionId"
    private val failedAddKey = "session_editor_failed_add_$sessionId"
    private var persisted: PersistedEditorState? = null
    private var loadJob: Job? = null
    private var addJob: Job? = null
    private var addingIds: List<Long>? = null
    private var failedAddIds: List<Long>? = savedStateHandle.get<LongArray>(failedAddKey)?.toList()
    private var pendingOnAdded: (() -> Unit)? = null

    private val mutableState = MutableStateFlow(
        SessionEditorUiState(
            today = logicalDay.today(),
            addFailed = failedAddIds != null,
        ),
    )
    val state: StateFlow<SessionEditorUiState> = mutableState.asStateFlow()

    private val mutableSnapshotJson = MutableStateFlow<String?>(savedStateHandle.get<String>(handleKey))
    val snapshotJson: StateFlow<String?> = mutableSnapshotJson.asStateFlow()

    init {
        val restored = savedStateHandle.get<String>(handleKey)
        if (restored != null && applyJson(restored)) {
            // Restored synchronously from SavedStateHandle.
        } else {
            startLoad()
        }
    }

    private fun startLoad() {
        loadJob = viewModelScope.launch {
            try {
                loadFromDatabase()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                mutableState.update { it.copy(loadFailed = true) }
            }
        }
    }

    private suspend fun loadFromDatabase() {
        val draft = loadDraft(sessionId)
        if (draft == null) {
            mutableState.update { it.copy(loaded = true, gone = true, closed = true) }
            return
        }
        val session = sessions.observeSession(sessionId).first()
        val stepByExercise = mutableMapOf<Long, Int>()
        for (ex in draft.exercises) {
            if (ex.exerciseId !in stepByExercise) {
                stepByExercise[ex.exerciseId] =
                    loadExercise(ex.exerciseId)?.loadStepGrams ?: DEFAULT_LOAD_STEP_GRAMS
            }
        }
        var counter = 0
        val persistedExercises = draft.exercises.map { ex ->
            val exKey = "ex_${counter++}"
            val step = stepByExercise[ex.exerciseId] ?: DEFAULT_LOAD_STEP_GRAMS
            PersistedExercise(
                key = exKey,
                id = ex.id,
                exerciseId = ex.exerciseId,
                name = ex.name,
                type = ex.type,
                loadStepGrams = step,
                sets = ex.sets.map { set ->
                    toPersistedSet("set_${counter++}", ex.type, set)
                },
            )
        }
        val initial = PersistedDraft(
            epochDay = draft.day.toEpochDay(),
            startNanoOfDay = draft.start.toNanoOfDay(),
            endNanoOfDay = draft.end.toNanoOfDay(),
            exercises = persistedExercises,
        )
        val initialState = PersistedEditorState(
            workoutName = session?.name.orEmpty(),
            initial = initial,
            current = initial,
            nextKey = counter,
        )
        if (persisted == null) {
            commitPersisted(initialState)
        }
    }

    fun retryLoad() {
        if (persisted != null || !mutableState.value.loadFailed) return
        mutableState.update { it.copy(loadFailed = false) }
        startLoad()
    }

    fun focusHandled() {
        mutableState.update { it.copy(focus = null) }
    }

    fun addFailureHandled() {
        discardFailedAdd()
    }

    fun discardFailedAdd() {
        failedAddIds = null
        savedStateHandle[failedAddKey] = null
        pendingOnAdded = null
        mutableState.update { it.copy(addFailed = false) }
    }

    fun restoreFromJson(json: String) {
        if (persisted != null) return
        if (applyJson(json)) {
            loadJob?.cancel()
        }
    }

    fun setDay(day: LocalDate) = mutateDraft { current, nextKey ->
        current.copy(epochDay = day.toEpochDay()) to nextKey
    }.also {
        mutableState.update {
            it.copy(futureDayError = false, futureStartError = false, futureEndError = false)
        }
    }

    fun setStart(start: LocalTime) = mutateDraft { current, nextKey ->
        current.copy(startNanoOfDay = start.toNanoOfDay()) to nextKey
    }.also {
        mutableState.update { it.copy(futureStartError = false, futureEndError = false) }
    }

    fun setEnd(end: LocalTime) = mutateDraft { current, nextKey ->
        current.copy(endNanoOfDay = end.toNanoOfDay()) to nextKey
    }.also {
        mutableState.update { it.copy(futureEndError = false) }
    }

    fun typeLoad(setKey: String, text: String) = updateSet(setKey) { _, set ->
        set.copy(loadText = filterLoadInput(text))
    }

    fun typeReps(setKey: String, text: String) = updateSet(setKey) { _, set ->
        set.copy(repsText = filterRepsInput(text))
    }

    fun stepLoad(setKey: String, up: Boolean) = updateSet(setKey) { ex, set ->
        val next = stepLoadText(
            typedText = set.loadText,
            storedGrams = null,
            stepGrams = ex.loadStepGrams,
            up = up,
        ) ?: return@updateSet set
        set.copy(loadText = next)
    }

    fun stepReps(setKey: String, up: Boolean) = updateSet(setKey) { _, set ->
        val next = stepRepsText(
            typedText = set.repsText,
            storedReps = null,
            up = up,
        ) ?: return@updateSet set
        set.copy(repsText = next)
    }

    fun stepTime(setKey: String, up: Boolean) = updateSet(setKey) { _, set ->
        val current = set.targetSeconds ?: 30
        val next = stepTimeSeconds(current, up)
        set.copy(targetSeconds = next)
    }

    fun showLoad(setKey: String) = updateSet(setKey) { _, set ->
        if (set.loadText != null) set else set.copy(loadText = "")
    }

    fun typeMinutes(setKey: String, text: String) = updateSet(setKey) { _, set ->
        set.copy(minutesText = filterCardioMinutesInput(text))
    }

    fun typeSeconds(setKey: String, text: String) = updateSet(setKey) { _, set ->
        set.copy(secondsText = filterCardioSecondsInput(text))
    }

    fun typeDistance(setKey: String, text: String) = updateSet(setKey) { _, set ->
        set.copy(distanceText = filterDistanceInput(text))
    }

    fun addSet(exerciseKey: String, warmup: Boolean = false) {
        mutateDraft { current, nextKey ->
            var keyCounter = nextKey
            val updated = current.exercises.map { ex ->
                if (ex.key != exerciseKey) {
                    ex
                } else {
                    val template = ex.sets.lastOrNull { it.warmup == warmup }
                    val newSet = if (template != null) {
                        template.copy(key = "set_${keyCounter++}", id = null)
                    } else {
                        defaultPersistedSet("set_${keyCounter++}", ex.type, warmup)
                    }
                    val nextSets = if (warmup) {
                        val warmups = ex.sets.filter { it.warmup } + newSet
                        val work = ex.sets.filterNot { it.warmup }
                        warmups + work
                    } else {
                        ex.sets + newSet
                    }
                    ex.copy(sets = nextSets)
                }
            }
            current.copy(exercises = updated) to keyCounter
        }
        mutableState.update { it.copy(noSetsError = false) }
    }

    fun removeSet(setKey: String) {
        mutateDraft { current, nextKey ->
            val updated = current.exercises.map { ex ->
                ex.copy(sets = ex.sets.filterNot { it.key == setKey })
            }
            current.copy(exercises = updated) to nextKey
        }
        mutableState.update { it.copy(setErrors = it.setErrors - setKey) }
    }

    fun removeExercise(exerciseKey: String) {
        val removedSetKeys = persisted?.current?.exercises
            ?.firstOrNull { it.key == exerciseKey }
            ?.sets?.map { it.key }?.toSet().orEmpty()
        mutateDraft { current, nextKey ->
            current.copy(exercises = current.exercises.filterNot { it.key == exerciseKey }) to nextKey
        }
        mutableState.update { it.copy(setErrors = it.setErrors - removedSetKeys) }
    }

    fun addExercises(exerciseIds: List<Long>, onAdded: () -> Unit = {}) {
        if (exerciseIds.isEmpty()) return
        if (addJob?.isActive == true && addingIds == exerciseIds) {
            pendingOnAdded = onAdded
            return
        }
        if (mutableState.value.addFailed && failedAddIds == exerciseIds) {
            pendingOnAdded = onAdded
            return
        }
        startAddExercises(exerciseIds, onAdded)
    }

    fun retryAddExercises(onAdded: (() -> Unit)? = null) {
        val ids = failedAddIds ?: return
        if (addJob?.isActive == true) return
        startAddExercises(ids, onAdded ?: pendingOnAdded ?: {})
    }

    private fun startAddExercises(exerciseIds: List<Long>, onAdded: () -> Unit) {
        failedAddIds = null
        savedStateHandle[failedAddKey] = null
        addingIds = exerciseIds
        pendingOnAdded = onAdded
        mutableState.update { it.copy(adding = true, addFailed = false) }
        addJob = viewModelScope.launch {
            try {
                val loadedExercises = try {
                    loadJob?.join()
                    if (persisted == null || mutableState.value.saving) {
                        throw IllegalStateException("editor not loaded")
                    }
                    exerciseIds.mapNotNull { loadExercise(it) }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    failedAddIds = exerciseIds
                    savedStateHandle[failedAddKey] = exerciseIds.toLongArray()
                    mutableState.update { it.copy(adding = false, addFailed = true) }
                    return@launch
                }
                if (mutableState.value.saving) {
                    failedAddIds = exerciseIds
                    savedStateHandle[failedAddKey] = exerciseIds.toLongArray()
                    mutableState.update { it.copy(adding = false, addFailed = true) }
                    return@launch
                }
                if (loadedExercises.isNotEmpty()) {
                    mutateDraft { current, nextKey ->
                        var keyCounter = nextKey
                        val added = loadedExercises.map { ex ->
                            PersistedExercise(
                                key = "ex_${keyCounter++}",
                                id = null,
                                exerciseId = ex.id,
                                name = ex.name,
                                type = ex.type,
                                loadStepGrams = ex.loadStepGrams,
                                sets = listOf(defaultPersistedSet("set_${keyCounter++}", ex.type, warmup = false)),
                            )
                        }
                        current.copy(exercises = current.exercises + added) to keyCounter
                    }
                }
                mutableState.update { it.copy(adding = false, addFailed = false, noSetsError = false) }
                val callback = pendingOnAdded
                pendingOnAdded = null
                addingIds = null
                callback?.invoke()
            } finally {
                if (addingIds == exerciseIds) {
                    addingIds = null
                }
            }
        }
    }

    fun save(onSaved: () -> Unit) {
        val currentState = mutableState.value
        val active = persisted ?: return
        if (!currentState.loaded || currentState.saving || currentState.adding || currentState.closed) return

        val today = logicalDay.today()
        val draft = active.current
        val day = LocalDate.ofEpochDay(draft.epochDay)
        val start = LocalTime.ofNanoOfDay(draft.startNanoOfDay)
        val end = LocalTime.ofNanoOfDay(draft.endNanoOfDay)

        val futureDay = day > today
        val startInstant = logicalDay.instantOf(day, start.truncatedTo(ChronoUnit.MINUTES))
        val futureStart = !futureDay && startInstant.toEpochMilli() > logicalDay.nowMillis()
        val futureEnd = !futureDay && !futureStart && endChanged(active) &&
            endInstantOf(day, start, end).toEpochMilli() > logicalDay.nowMillis()

        val errors = validateSets(draft)
        val noSets = draft.exercises.sumOf { it.sets.size } == 0

        if (futureDay || futureStart || futureEnd || errors.isNotEmpty() || noSets) {
            val focus = when {
                futureDay -> EditorFocus.Date
                futureStart -> EditorFocus.Start
                futureEnd -> EditorFocus.End
                errors.isNotEmpty() -> errors.entries.first().let { EditorFocus.SetField(it.key, it.value) }
                else -> null
            }
            mutableState.update {
                it.copy(
                    today = today,
                    futureDayError = futureDay,
                    futureStartError = futureStart,
                    futureEndError = futureEnd,
                    focus = focus,
                    setErrors = errors,
                    noSetsError = noSets,
                    saveFailed = false,
                )
            }
            return
        }

        val sessionDraft = toSessionDraft(draft, day, start, end)
        mutableState.update {
            it.copy(
                saving = true,
                saveFailed = false,
                setErrors = emptyMap(),
                noSetsError = false,
                futureDayError = false,
                futureStartError = false,
                futureEndError = false,
                focus = null,
            )
        }

        viewModelScope.launch {
            try {
                when (val result = saveDraft(sessionDraft)) {
                    SaveDraftResult.Saved -> {
                        mutableState.update { it.copy(saving = false, closed = true) }
                        onSaved()
                    }
                    SaveDraftResult.Gone -> {
                        mutableState.update { it.copy(saving = false, gone = true, closed = true) }
                    }
                    is SaveDraftResult.Invalid -> {
                        mutableState.update {
                            it.copy(
                                saving = false,
                                noSetsError = result.reason == DraftProblem.NO_SETS,
                                futureDayError = result.reason == DraftProblem.FUTURE_DAY,
                                setErrors = if (result.reason == DraftProblem.MISSING_VALUE) {
                                    validateSets(active.current)
                                } else {
                                    emptyMap()
                                },
                            )
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                mutableState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    private fun endChanged(state: PersistedEditorState): Boolean {
        val initial = state.initial
        val current = state.current
        return initial.epochDay != current.epochDay ||
            initial.startNanoOfDay != current.startNanoOfDay ||
            initial.endNanoOfDay != current.endNanoOfDay
    }

    private fun endInstantOf(day: LocalDate, start: LocalTime, end: LocalTime): java.time.Instant {
        val startMinute = start.truncatedTo(ChronoUnit.MINUTES)
        val endMinute = end.truncatedTo(ChronoUnit.MINUTES)
        val startInstant = logicalDay.instantOf(day, startMinute)
        val plusDays = if (endMinute < startMinute) 1L else 0L
        val endInstant = logicalDay.sameDayAt(startInstant, endMinute, plusDays)
        return if (endInstant < startInstant) startInstant else endInstant
    }

    private fun validateSets(draft: PersistedDraft): Map<String, FieldErrorKind> {
        val errors = LinkedHashMap<String, FieldErrorKind>()
        draft.exercises.forEach { ex ->
            ex.sets.forEach { set ->
                val parsed = parseEditorSetValues(
                    type = ex.type,
                    loadText = set.loadText,
                    repsText = set.repsText,
                    targetSeconds = set.targetSeconds,
                    minutesText = set.minutesText,
                    secondsText = set.secondsText,
                    distanceText = set.distanceText,
                )
                if (parsed is SetParseResult.Invalid) {
                    errors[set.key] = parsed.error
                }
            }
        }
        return errors
    }

    private fun toSessionDraft(
        draft: PersistedDraft,
        day: LocalDate,
        start: LocalTime,
        end: LocalTime,
    ): SessionDraft = SessionDraft(
        sessionId = sessionId,
        day = day,
        start = start,
        end = end,
        exercises = draft.exercises.map { ex ->
            DraftExercise(
                id = ex.id,
                exerciseId = ex.exerciseId,
                name = ex.name,
                type = ex.type,
                sets = ex.sets.map { set ->
                    val parsed = parseEditorSetValues(
                        type = ex.type,
                        loadText = set.loadText,
                        repsText = set.repsText,
                        targetSeconds = set.targetSeconds,
                        minutesText = set.minutesText,
                        secondsText = set.secondsText,
                        distanceText = set.distanceText,
                    ) as SetParseResult.Valid
                    DraftSet(
                        id = set.id,
                        warmup = set.warmup,
                        values = parsed.values,
                    )
                },
            )
        },
    )

    private fun updateSet(
        setKey: String,
        transform: (PersistedExercise, PersistedSet) -> PersistedSet,
    ) {
        mutateDraft { current, nextKey ->
            val updated = current.exercises.map { ex ->
                ex.copy(
                    sets = ex.sets.map { set ->
                        if (set.key == setKey) transform(ex, set) else set
                    },
                )
            }
            current.copy(exercises = updated) to nextKey
        }
        mutableState.update { it.copy(setErrors = it.setErrors - setKey) }
    }

    private fun mutateDraft(transform: (PersistedDraft, Int) -> Pair<PersistedDraft, Int>) {
        if (mutableState.value.saving) return
        val existing = persisted ?: return
        val (nextDraft, nextKey) = transform(existing.current, existing.nextKey)
        commitPersisted(existing.copy(current = nextDraft, nextKey = nextKey))
    }

    private fun commitPersisted(next: PersistedEditorState) {
        persisted = next
        val encoded = editorJson.encodeToString(next)
        savedStateHandle[handleKey] = encoded
        mutableSnapshotJson.value = encoded
        publishUi(next)
    }

    private fun applyJson(json: String): Boolean {
        val decoded = runCatching { editorJson.decodeFromString<PersistedEditorState>(json) }.getOrNull()
            ?: return false
        persisted = decoded
        savedStateHandle[handleKey] = json
        mutableSnapshotJson.value = json
        publishUi(decoded)
        return true
    }

    private fun publishUi(state: PersistedEditorState) {
        val draft = state.current
        val day = LocalDate.ofEpochDay(draft.epochDay)
        val start = LocalTime.ofNanoOfDay(draft.startNanoOfDay)
        val end = LocalTime.ofNanoOfDay(draft.endNanoOfDay)
        val endsNextDay = end.truncatedTo(ChronoUnit.MINUTES) < start.truncatedTo(ChronoUnit.MINUTES)
        mutableState.update { ui ->
            ui.copy(
                loaded = true,
                workoutName = state.workoutName,
                today = logicalDay.today(),
                day = day,
                start = start,
                end = end,
                endsNextDay = endsNextDay,
                dirty = state.current != state.initial,
                exercises = draft.exercises.map { ex ->
                    EditorExerciseDraft(
                        key = ex.key,
                        id = ex.id,
                        exerciseId = ex.exerciseId,
                        name = ex.name,
                        type = ex.type,
                        loadStepGrams = ex.loadStepGrams,
                        sets = ex.sets.map { set ->
                            EditorSetDraft(
                                key = set.key,
                                id = set.id,
                                warmup = set.warmup,
                                loadText = set.loadText,
                                repsText = set.repsText,
                                targetSeconds = set.targetSeconds,
                                minutesText = set.minutesText,
                                secondsText = set.secondsText,
                                distanceText = set.distanceText,
                            )
                        },
                    )
                },
            )
        }
    }

    private fun toPersistedSet(key: String, type: ExerciseType, set: DraftSet): PersistedSet {
        val values = set.values
        val loadText = when (type) {
            ExerciseType.LOAD_REPS -> values.loadGrams?.let { formatKg(it).removeSuffix(" kg") }.orEmpty()
            ExerciseType.BODYWEIGHT -> values.loadGrams?.let { formatKg(it).removeSuffix(" kg") }
            ExerciseType.TIME, ExerciseType.CARDIO -> null
        }
        val repsText = values.reps?.toString().orEmpty()
        val targetSeconds = if (type == ExerciseType.TIME) values.seconds else null
        val totalSec = if (type == ExerciseType.CARDIO) values.seconds else null
        val minutesText = totalSec?.div(60)?.toString().orEmpty()
        val secondsText = totalSec?.rem(60)?.takeIf { it > 0 }?.toString()?.padStart(2, '0').orEmpty()
        val distanceText = if (type == ExerciseType.CARDIO) {
            values.distanceMeters?.let(::distanceInputText).orEmpty()
        } else {
            ""
        }
        return PersistedSet(
            key = key,
            id = set.id,
            warmup = set.warmup,
            loadText = loadText,
            repsText = repsText,
            targetSeconds = targetSeconds,
            minutesText = minutesText,
            secondsText = secondsText,
            distanceText = distanceText,
        )
    }

    private fun defaultPersistedSet(key: String, type: ExerciseType, warmup: Boolean): PersistedSet {
        val values = when (type) {
            ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> SetValues(reps = 8)
            ExerciseType.TIME -> SetValues(seconds = 30)
            ExerciseType.CARDIO -> SetValues()
        }
        return toPersistedSet(key, type, DraftSet(id = null, warmup = warmup, values = values))
    }
}
