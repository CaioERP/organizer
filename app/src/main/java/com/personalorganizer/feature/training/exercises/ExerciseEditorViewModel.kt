package com.personalorganizer.feature.training.exercises

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.R
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.ExerciseTypeLocked
import com.personalorganizer.domain.workout.DEFAULT_LOAD_STEP_GRAMS
import com.personalorganizer.domain.workout.DEFAULT_REST_SECONDS
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.defaultLoadStepGrams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val TAG = "ExerciseEditorViewModel"

const val MIN_LOAD_STEP_GRAMS = 500
const val MAX_LOAD_STEP_GRAMS = 20_000
const val LOAD_STEP_INCREMENT_GRAMS = 500
const val MIN_REST_SECONDS = 0
const val MAX_REST_SECONDS = 600
const val REST_STEP_SECONDS = 15

data class ExerciseEditorUiState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val isReady: Boolean = false,
    val archived: Boolean = false,
    val hasHistory: Boolean = false,
    val name: String = "",
    val muscle: MuscleGroup = MuscleGroup.CHEST,
    val type: ExerciseType = ExerciseType.LOAD_REPS,
    val equipment: Equipment? = Equipment.BARBELL,
    val loadStepGrams: Int = DEFAULT_LOAD_STEP_GRAMS,
    val note: String = "",
    val defaultRestSeconds: Int = DEFAULT_REST_SECONDS,
    @param:StringRes val nameErrorRes: Int? = null,
    @param:StringRes val typeErrorRes: Int? = null,
    @param:StringRes val actionErrorRes: Int? = null,
    val saving: Boolean = false,
    val dirty: Boolean = false,
    val notFound: Boolean = false,
)

private val exerciseEditorJson = Json { ignoreUnknownKeys = true }

class ExerciseEditorViewModel(
    private val exerciseId: Long?,
    prefillName: String? = null,
    private val repo: ExerciseRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private data class Snapshot(
        val name: String,
        val muscle: MuscleGroup,
        val type: ExerciseType,
        val equipment: Equipment?,
        val loadStepGrams: Int,
        val note: String,
        val defaultRestSeconds: Int,
    )

    @Serializable
    private data class PersistedDraft(
        val name: String,
        val muscle: MuscleGroup,
        val type: ExerciseType,
        val equipment: Equipment?,
        val loadStepGrams: Int,
        val note: String,
        val defaultRestSeconds: Int,
    )

    private val draftKey = "exercise_editor_draft_${exerciseId ?: "new"}"

    private var initial = Snapshot(
        name = prefillName.orEmpty(),
        muscle = MuscleGroup.CHEST,
        type = ExerciseType.LOAD_REPS,
        equipment = Equipment.BARBELL,
        loadStepGrams = DEFAULT_LOAD_STEP_GRAMS,
        note = "",
        defaultRestSeconds = DEFAULT_REST_SECONDS,
    )
    private var inFlight = false

    private val restoredOnCreate: PersistedDraft? = restoreDraft()

    private val _state = MutableStateFlow(
        if (exerciseId == null && restoredOnCreate != null) {
            val snap = Snapshot(
                name = restoredOnCreate.name,
                muscle = restoredOnCreate.muscle,
                type = restoredOnCreate.type,
                equipment = restoredOnCreate.equipment.takeIf { restoredOnCreate.type == ExerciseType.LOAD_REPS },
                loadStepGrams = restoredOnCreate.loadStepGrams,
                note = restoredOnCreate.note,
                defaultRestSeconds = restoredOnCreate.defaultRestSeconds,
            )
            ExerciseEditorUiState(
                loaded = true,
                isNew = true,
                name = restoredOnCreate.name,
                muscle = restoredOnCreate.muscle,
                type = restoredOnCreate.type,
                equipment = restoredOnCreate.equipment,
                loadStepGrams = restoredOnCreate.loadStepGrams,
                note = restoredOnCreate.note,
                defaultRestSeconds = restoredOnCreate.defaultRestSeconds,
                dirty = snap != initial,
            )
        } else {
            ExerciseEditorUiState(
                loaded = exerciseId == null,
                isNew = exerciseId == null,
                name = initial.name,
                dirty = !prefillName.isNullOrBlank(),
            )
        },
    )
    val state: StateFlow<ExerciseEditorUiState> = _state.asStateFlow()

    init {
        if (exerciseId != null) {
            viewModelScope.launch {
                val (existing, hasHistory) = try {
                    repo.get(exerciseId) to repo.hasHistory(exerciseId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Falha ao abrir o exercício", e)
                    _state.update { it.copy(actionErrorRes = R.string.exercise_load_failed) }
                    return@launch
                }
                if (existing == null) {
                    _state.update { it.copy(loaded = true, notFound = true) }
                    return@launch
                }
                initial = Snapshot(
                    name = existing.name,
                    muscle = existing.muscle,
                    type = existing.type,
                    equipment = existing.equipment.takeIf { existing.type == ExerciseType.LOAD_REPS },
                    loadStepGrams = existing.loadStepGrams,
                    note = existing.note.orEmpty(),
                    defaultRestSeconds = existing.defaultRestSeconds,
                )
                val restored = restoreDraft()
                if (restored != null) {
                    val effectiveType = if (hasHistory) existing.type else restored.type
                    val snap = Snapshot(
                        name = restored.name,
                        muscle = restored.muscle,
                        type = effectiveType,
                        equipment = restored.equipment.takeIf { effectiveType == ExerciseType.LOAD_REPS },
                        loadStepGrams = restored.loadStepGrams,
                        note = restored.note,
                        defaultRestSeconds = restored.defaultRestSeconds,
                    )
                    _state.value = ExerciseEditorUiState(
                        loaded = true,
                        isNew = false,
                        isReady = existing.isReady,
                        archived = existing.archived,
                        hasHistory = hasHistory,
                        name = restored.name,
                        muscle = restored.muscle,
                        type = effectiveType,
                        equipment = restored.equipment,
                        loadStepGrams = restored.loadStepGrams,
                        note = restored.note,
                        defaultRestSeconds = restored.defaultRestSeconds,
                        dirty = snap != initial,
                    )
                } else {
                    _state.value = ExerciseEditorUiState(
                        loaded = true,
                        isNew = false,
                        isReady = existing.isReady,
                        archived = existing.archived,
                        hasHistory = hasHistory,
                        name = existing.name,
                        muscle = existing.muscle,
                        type = existing.type,
                        equipment = existing.equipment,
                        loadStepGrams = existing.loadStepGrams,
                        note = existing.note.orEmpty(),
                        defaultRestSeconds = existing.defaultRestSeconds,
                        dirty = false,
                    )
                }
            }
        }
    }

    private fun restoreDraft(): PersistedDraft? {
        val raw = savedStateHandle.get<String>(draftKey) ?: return null
        return runCatching { exerciseEditorJson.decodeFromString<PersistedDraft>(raw) }.getOrNull()
    }

    private fun updateEditing(transform: (ExerciseEditorUiState) -> ExerciseEditorUiState) {
        _state.update { current ->
            val next = transform(current)
            val snap = Snapshot(
                name = next.name,
                muscle = next.muscle,
                type = next.type,
                equipment = next.equipment.takeIf { next.type == ExerciseType.LOAD_REPS },
                loadStepGrams = next.loadStepGrams,
                note = next.note,
                defaultRestSeconds = next.defaultRestSeconds,
            )
            savedStateHandle[draftKey] = exerciseEditorJson.encodeToString(
                PersistedDraft(
                    name = next.name,
                    muscle = next.muscle,
                    type = next.type,
                    equipment = next.equipment,
                    loadStepGrams = next.loadStepGrams,
                    note = next.note,
                    defaultRestSeconds = next.defaultRestSeconds,
                ),
            )
            next.copy(dirty = snap != initial)
        }
    }

    fun setName(value: String) = updateEditing { it.copy(name = value, nameErrorRes = null) }

    fun setMuscle(value: MuscleGroup) = updateEditing { it.copy(muscle = value) }

    fun setType(value: ExerciseType) = updateEditing { current ->
        if (current.hasHistory) return@updateEditing current
        // O equipamento escolhido fica guardado para a volta; save() só o grava em carga e repetições.
        val nextEquipment = if (value == ExerciseType.LOAD_REPS) {
            current.equipment ?: Equipment.BARBELL
        } else {
            current.equipment
        }
        val nextStep = if (
            value == ExerciseType.LOAD_REPS &&
            current.equipment == null &&
            current.loadStepGrams == defaultLoadStepGrams(null)
        ) {
            defaultLoadStepGrams(nextEquipment)
        } else {
            current.loadStepGrams
        }
        current.copy(type = value, equipment = nextEquipment, loadStepGrams = nextStep, typeErrorRes = null)
    }

    fun setEquipment(value: Equipment) = updateEditing { current ->
        val nextStep = if (current.loadStepGrams == defaultLoadStepGrams(current.equipment)) {
            defaultLoadStepGrams(value)
        } else {
            current.loadStepGrams
        }
        current.copy(equipment = value, loadStepGrams = nextStep)
    }

    fun stepLoadGrams(delta: Int) = updateEditing { current ->
        val next = (current.loadStepGrams + delta).coerceIn(MIN_LOAD_STEP_GRAMS, MAX_LOAD_STEP_GRAMS)
        current.copy(loadStepGrams = next)
    }

    fun setNote(value: String) = updateEditing { it.copy(note = value) }

    fun stepRestSeconds(delta: Int) = updateEditing { current ->
        val next = (current.defaultRestSeconds + delta).coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        current.copy(defaultRestSeconds = next)
    }

    fun save(onDone: () -> Unit) {
        if (inFlight) return
        val current = _state.value
        val trimmed = current.name.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(nameErrorRes = R.string.exercise_error_name_required) }
            return
        }
        // Só a falha solta a trava: depois de fechar, a tela ainda aceita toques durante a transição.
        inFlight = true
        _state.update { it.copy(saving = true, nameErrorRes = null, typeErrorRes = null, actionErrorRes = null) }
        val draft = ExerciseDraft(
            name = trimmed,
            muscle = current.muscle,
            type = current.type,
            equipment = current.equipment.takeIf { current.type == ExerciseType.LOAD_REPS },
            loadStepGrams = current.loadStepGrams,
            note = current.note,
            defaultRestSeconds = current.defaultRestSeconds,
        )
        viewModelScope.launch {
            var done = false
            try {
                if (exerciseId == null) {
                    repo.create(draft)
                } else {
                    repo.update(exerciseId, draft)
                }
                done = true
                onDone()
            } catch (_: ExerciseTypeLocked) {
                _state.update { it.copy(typeErrorRes = R.string.exercise_type_locked_hint, hasHistory = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _state.update { it.copy(actionErrorRes = R.string.session_save_failed) }
            } finally {
                if (!done) {
                    inFlight = false
                    _state.update { it.copy(saving = false) }
                }
            }
        }
    }

    fun toggleHidden(onDone: () -> Unit) {
        val id = exerciseId ?: return
        if (inFlight || !_state.value.isReady) return
        inFlight = true
        _state.update { it.copy(actionErrorRes = null) }
        val targetHidden = !_state.value.archived
        viewModelScope.launch {
            var done = false
            try {
                repo.setHidden(id, targetHidden)
                done = true
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _state.update { it.copy(actionErrorRes = R.string.session_save_failed) }
            } finally {
                if (!done) inFlight = false
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = exerciseId ?: return
        if (inFlight || _state.value.isReady) return
        inFlight = true
        _state.update { it.copy(actionErrorRes = null) }
        viewModelScope.launch {
            var done = false
            try {
                repo.delete(id)
                done = true
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _state.update { it.copy(actionErrorRes = R.string.history_delete_failed) }
            } finally {
                if (!done) inFlight = false
            }
        }
    }

    fun clearActionError() {
        _state.update { it.copy(actionErrorRes = null) }
    }
}
