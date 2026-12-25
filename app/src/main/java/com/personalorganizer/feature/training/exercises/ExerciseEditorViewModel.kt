package com.personalorganizer.feature.training.exercises

import android.content.ContentResolver
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.R
import com.personalorganizer.data.backup.isNoSpaceError
import com.personalorganizer.data.media.MediaQuotaException
import com.personalorganizer.data.media.StageResult
import com.personalorganizer.data.media.StagedMedia
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.data.repo.Exercise
import com.personalorganizer.data.repo.ExerciseDraft
import com.personalorganizer.data.repo.ExerciseRepository
import com.personalorganizer.data.repo.ExerciseTypeLocked
import com.personalorganizer.domain.workout.DEFAULT_LOAD_STEP_GRAMS
import com.personalorganizer.domain.workout.DEFAULT_REST_SECONDS
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.defaultLoadStepGrams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI
import java.util.Locale

const val MIN_LOAD_STEP_GRAMS = 500
const val MAX_LOAD_STEP_GRAMS = 20_000
const val LOAD_STEP_INCREMENT_GRAMS = 500
const val MIN_REST_SECONDS = 0
const val MAX_REST_SECONDS = 600
const val REST_STEP_SECONDS = 15

sealed interface MediaDraft {
    data object None : MediaDraft
    data class Saved(val kind: ExerciseMediaKind, val value: String) : MediaDraft
    data class New(val staged: StagedMedia) : MediaDraft
    data class Link(val url: String) : MediaDraft
}

/**
 * Só http/https com domínio (ponto no host), sem usuário/senha e sem espaços no meio.
 * Sem esquema recebe `https://`; qualquer outro esquema retorna `null`.
 */
fun normalizeExerciseLink(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
    val hasSchemeSeparator = trimmed.contains("://")
    val candidate = if (hasSchemeSeparator) {
        val colonIdx = trimmed.indexOf(':')
        val schemeIdx = trimmed.indexOf("://")
        if (colonIdx != schemeIdx) return null
        val scheme = trimmed.substring(0, schemeIdx).lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        "$scheme://${trimmed.substring(schemeIdx + 3)}"
    } else {
        val beforeSep = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
        if (':' in beforeSep) {
            val prefix = beforeSep.substringBefore(':')
            val port = beforeSep.substringAfter(':')
            val isHostWithPort = '.' in prefix && port.isNotEmpty() && port.all { it.isDigit() }
            if (!isHostWithPort) return null
        }
        "https://$trimmed"
    }
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return null
    if (uri.userInfo != null || uri.rawUserInfo != null) return null
    if (uri.rawAuthority?.contains('@') == true) return null
    val host = uri.host ?: return null
    val labels = host.split('.')
    if (labels.size < 2 || labels.any { it.isEmpty() }) return null
    return candidate
}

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
    val mediaDraft: MediaDraft = MediaDraft.None,
    val persistedMediaKind: ExerciseMediaKind? = null,
    val copying: Boolean = false,
    val usedBytes: Long = 0L,
    @param:StringRes val mediaErrorRes: Int? = null,
    val linkDialogOpen: Boolean = false,
    val linkInputText: String = "",
    @param:StringRes val linkErrorRes: Int? = null,
    @param:StringRes val nameErrorRes: Int? = null,
    @param:StringRes val typeErrorRes: Int? = null,
    val saving: Boolean = false,
    val alreadyCreated: Boolean = false,
    val dirty: Boolean = false,
    val notFound: Boolean = false,
) {
    val hasSavedMediaFile: Boolean
        get() = persistedMediaKind == ExerciseMediaKind.PHOTO || persistedMediaKind == ExerciseMediaKind.VIDEO
}

class ExerciseEditorViewModel(
    private val exerciseId: Long?,
    private val prefillName: String? = null,
    private val repo: ExerciseRepository,
    private val media: WorkoutMediaStore? = null,
    private val contentResolver: ContentResolver? = null,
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
        val mediaDraft: MediaDraft,
    )

    private var initial = Snapshot(
        name = prefillName.orEmpty(),
        muscle = MuscleGroup.CHEST,
        type = ExerciseType.LOAD_REPS,
        equipment = Equipment.BARBELL,
        loadStepGrams = DEFAULT_LOAD_STEP_GRAMS,
        note = "",
        defaultRestSeconds = DEFAULT_REST_SECONDS,
        mediaDraft = MediaDraft.None,
    )
    private var persistedMedia: MediaDraft.Saved? = null
    private var inFlight = false
    private var copyJob: Job? = null
    // Uma cópia cancelada ainda pode voltar tarde (a leitura em curso só checa o cancelamento entre blocos).
    private var copyGeneration = 0
    private var pickPending = false

    private val _state: MutableStateFlow<ExerciseEditorUiState>

    init {
        val currentId = effectiveId()
        val restoredName = savedStateHandle.get<String>(KEY_NAME) ?: initial.name
        val restoredMuscle = savedStateHandle.enumOrNull<MuscleGroup>(KEY_MUSCLE) ?: initial.muscle
        val restoredType = savedStateHandle.enumOrNull<ExerciseType>(KEY_TYPE) ?: initial.type
        val restoredEquipment = savedStateHandle.enumOrNull<Equipment>(KEY_EQUIPMENT) ?: initial.equipment
        val restoredLoadStep = savedStateHandle.get<Int>(KEY_LOAD_STEP) ?: initial.loadStepGrams
        val restoredNote = savedStateHandle.get<String>(KEY_NOTE) ?: initial.note
        val restoredRest = savedStateHandle.get<Int>(KEY_REST) ?: initial.defaultRestSeconds
        val restoredMedia = restoreMediaDraft() ?: MediaDraft.None
        val restoredLinkOpen = savedStateHandle.get<Boolean>(KEY_LINK_DIALOG_OPEN) ?: false
        val restoredLinkInput = savedStateHandle.get<String>(KEY_LINK_INPUT_TEXT).orEmpty()

        val initialState = ExerciseEditorUiState(
            loaded = currentId == null,
            isNew = exerciseId == null,
            name = restoredName,
            muscle = restoredMuscle,
            type = restoredType,
            equipment = restoredEquipment,
            loadStepGrams = restoredLoadStep,
            note = restoredNote,
            defaultRestSeconds = restoredRest,
            mediaDraft = restoredMedia,
            linkDialogOpen = restoredLinkOpen,
            linkInputText = restoredLinkInput,
            alreadyCreated = exerciseId == null && savedStateHandle.contains(KEY_CREATED_ID),
            dirty = false,
        )
        _state = MutableStateFlow(initialState.withComputedDirty())

        viewModelScope.launch {
            refreshUsage()
        }

        if (currentId != null) {
            viewModelScope.launch {
                val existing = repo.get(currentId)
                if (existing == null) {
                    _state.update { it.copy(loaded = true, notFound = true) }
                    return@launch
                }
                val hasHistory = repo.hasHistory(currentId)
                val dbMedia = existing.toSavedMediaDraft()
                persistedMedia = dbMedia
                initial = Snapshot(
                    name = existing.name,
                    muscle = existing.muscle,
                    type = existing.type,
                    equipment = existing.equipment.takeIf { existing.type == ExerciseType.LOAD_REPS },
                    loadStepGrams = existing.loadStepGrams,
                    note = existing.note.orEmpty(),
                    defaultRestSeconds = existing.defaultRestSeconds,
                    mediaDraft = dbMedia ?: MediaDraft.None,
                )
                _state.update { current ->
                    val name = savedStateHandle.get<String>(KEY_NAME) ?: existing.name
                    val muscle = savedStateHandle.enumOrNull<MuscleGroup>(KEY_MUSCLE) ?: existing.muscle
                    val type = savedStateHandle.enumOrNull<ExerciseType>(KEY_TYPE) ?: existing.type
                    val equipment = if (savedStateHandle.contains(KEY_EQUIPMENT)) {
                        savedStateHandle.enumOrNull<Equipment>(KEY_EQUIPMENT)
                    } else {
                        existing.equipment
                    }
                    val loadStep = savedStateHandle.get<Int>(KEY_LOAD_STEP) ?: existing.loadStepGrams
                    val note = savedStateHandle.get<String>(KEY_NOTE) ?: existing.note.orEmpty()
                    val rest = savedStateHandle.get<Int>(KEY_REST) ?: existing.defaultRestSeconds
                    val draft = restoreMediaDraft() ?: (dbMedia ?: MediaDraft.None)

                    current.copy(
                        loaded = true,
                        isNew = exerciseId == null,
                        isReady = existing.isReady,
                        archived = existing.archived,
                        hasHistory = hasHistory,
                        name = name,
                        muscle = muscle,
                        type = type,
                        equipment = equipment,
                        loadStepGrams = loadStep,
                        note = note,
                        defaultRestSeconds = rest,
                        mediaDraft = draft,
                        persistedMediaKind = existing.mediaKind,
                    ).withComputedDirty()
                }
            }
        }
    }

    val state: StateFlow<ExerciseEditorUiState> = _state.asStateFlow()

    private fun effectiveId(): Long? = exerciseId ?: savedStateHandle.get<Long>(KEY_CREATED_ID)

    private fun ExerciseEditorUiState.withComputedDirty(): ExerciseEditorUiState {
        val snap = Snapshot(
            name = name,
            muscle = muscle,
            type = type,
            equipment = equipment.takeIf { type == ExerciseType.LOAD_REPS },
            loadStepGrams = loadStepGrams,
            note = note,
            defaultRestSeconds = defaultRestSeconds,
            mediaDraft = mediaDraft,
        )
        val hasPrefillDirty = exerciseId == null &&
            savedStateHandle.get<Long>(KEY_CREATED_ID) == null &&
            !prefillName.isNullOrBlank() &&
            name.isNotBlank()
        return copy(dirty = snap != initial || hasPrefillDirty)
    }

    private fun updateEditing(transform: (ExerciseEditorUiState) -> ExerciseEditorUiState) {
        _state.update { current ->
            transform(current).withComputedDirty()
        }
    }

    fun setName(value: String) {
        savedStateHandle[KEY_NAME] = value
        updateEditing { it.copy(name = value, nameErrorRes = null) }
    }

    fun setMuscle(value: MuscleGroup) {
        savedStateHandle[KEY_MUSCLE] = value.name
        updateEditing { it.copy(muscle = value) }
    }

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
        savedStateHandle[KEY_TYPE] = value.name
        if (nextEquipment != null) savedStateHandle[KEY_EQUIPMENT] = nextEquipment.name
        savedStateHandle[KEY_LOAD_STEP] = nextStep
        current.copy(type = value, equipment = nextEquipment, loadStepGrams = nextStep, typeErrorRes = null)
    }

    fun setEquipment(value: Equipment) = updateEditing { current ->
        val nextStep = if (current.loadStepGrams == defaultLoadStepGrams(current.equipment)) {
            defaultLoadStepGrams(value)
        } else {
            current.loadStepGrams
        }
        savedStateHandle[KEY_EQUIPMENT] = value.name
        savedStateHandle[KEY_LOAD_STEP] = nextStep
        current.copy(equipment = value, loadStepGrams = nextStep)
    }

    fun stepLoadGrams(delta: Int) = updateEditing { current ->
        val next = (current.loadStepGrams + delta).coerceIn(MIN_LOAD_STEP_GRAMS, MAX_LOAD_STEP_GRAMS)
        savedStateHandle[KEY_LOAD_STEP] = next
        current.copy(loadStepGrams = next)
    }

    fun setNote(value: String) {
        savedStateHandle[KEY_NOTE] = value
        updateEditing { it.copy(note = value) }
    }

    fun stepRestSeconds(delta: Int) = updateEditing { current ->
        val next = (current.defaultRestSeconds + delta).coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        savedStateHandle[KEY_REST] = next
        current.copy(defaultRestSeconds = next)
    }

    fun refreshUsage() {
        val store = media ?: return
        viewModelScope.launch {
            val bytes = store.usedBytes()
            _state.update { it.copy(usedBytes = bytes) }
        }
    }

    fun prepareCapture(kind: ExerciseMediaKind, file: File, uri: Uri) {
        savedStateHandle[KEY_PENDING_CAPTURE_PATH] = file.absolutePath
        savedStateHandle[KEY_PENDING_CAPTURE_KIND] = kind.name
        savedStateHandle[KEY_PENDING_CAPTURE_URI] = uri.toString()
        _state.update { it.copy(mediaErrorRes = null) }
    }

    fun onCameraAbsent(file: File) {
        clearPendingCapture()
        viewModelScope.launch(Dispatchers.IO) { file.delete() }
        _state.update { it.copy(mediaErrorRes = R.string.progress_photos_camera_absent) }
    }

    fun onCaptureResult(success: Boolean) {
        val path = savedStateHandle.get<String>(KEY_PENDING_CAPTURE_PATH) ?: return
        val kind = savedStateHandle.enumOrNull<ExerciseMediaKind>(KEY_PENDING_CAPTURE_KIND) ?: return
        val uriString = savedStateHandle.get<String>(KEY_PENDING_CAPTURE_URI)
        clearPendingCapture()

        val store = media ?: return
        val file = File(path)
        if (kind == ExerciseMediaKind.PHOTO) {
            if (!success || !file.isFile || file.length() == 0L) {
                viewModelScope.launch(Dispatchers.IO) { file.delete() }
                if (success) reportUnreadableCapture()
                return
            }
            launchStaging(cleanupFile = file) {
                store.stagePhotoFile(file)
            }
        } else if (kind == ExerciseMediaKind.VIDEO) {
            // Alguns aparelhos devolvem false quando EXTRA_DURATION_LIMIT encerra a gravação.
            val hasContent = file.isFile && file.length() > 0L
            if (!hasContent) {
                viewModelScope.launch(Dispatchers.IO) { file.delete() }
                if (success) reportUnreadableCapture()
                return
            }
            val resolver = contentResolver ?: run {
                viewModelScope.launch(Dispatchers.IO) { file.delete() }
                return
            }
            val uri = uriString?.let(Uri::parse) ?: run {
                viewModelScope.launch(Dispatchers.IO) { file.delete() }
                return
            }
            launchStaging(cleanupFile = file) {
                store.stage(uri, resolver)
            }
        }
    }

    private fun reportUnreadableCapture() {
        _state.update { it.copy(mediaErrorRes = R.string.exercise_media_error_unreadable) }
    }

    fun onMediaPicked(uri: Uri) {
        pickPending = false
        val store = media ?: return
        val resolver = contentResolver ?: return
        launchStaging(cleanupFile = null) {
            store.stage(uri, resolver)
        }
    }

    /** Só um seletor por vez: o segundo toque de um toque duplo não abre outro. */
    fun beginPick(): Boolean {
        val current = _state.value
        if (pickPending || current.copying || current.saving) return false
        pickPending = true
        return true
    }

    fun onPickCancelled() {
        pickPending = false
    }

    fun cancelCopy() {
        copyGeneration++
        copyJob?.cancel()
        copyJob = null
        _state.update { it.copy(copying = false) }
    }

    fun openLinkDialog() {
        val currentUrl = when (val draft = _state.value.mediaDraft) {
            is MediaDraft.Link -> draft.url
            is MediaDraft.Saved -> if (draft.kind == ExerciseMediaKind.LINK) draft.value else ""
            else -> ""
        }
        savedStateHandle[KEY_LINK_DIALOG_OPEN] = true
        savedStateHandle[KEY_LINK_INPUT_TEXT] = currentUrl
        _state.update {
            it.copy(
                linkDialogOpen = true,
                linkInputText = currentUrl,
                linkErrorRes = null,
            )
        }
    }

    fun setLinkInputText(text: String) {
        savedStateHandle[KEY_LINK_INPUT_TEXT] = text
        _state.update { it.copy(linkInputText = text, linkErrorRes = null) }
    }

    fun dismissLinkDialog() {
        savedStateHandle[KEY_LINK_DIALOG_OPEN] = false
        savedStateHandle.remove<String>(KEY_LINK_INPUT_TEXT)
        _state.update { it.copy(linkDialogOpen = false, linkInputText = "", linkErrorRes = null) }
    }

    fun confirmLink() {
        val normalized = normalizeExerciseLink(_state.value.linkInputText)
        if (normalized == null) {
            _state.update { it.copy(linkErrorRes = R.string.exercise_media_error_invalid_link) }
            return
        }
        savedStateHandle[KEY_LINK_DIALOG_OPEN] = false
        savedStateHandle.remove<String>(KEY_LINK_INPUT_TEXT)
        replaceDraft(MediaDraft.Link(normalized))
        _state.update { it.copy(linkDialogOpen = false, linkInputText = "", linkErrorRes = null, mediaErrorRes = null) }
    }

    fun removeMedia() {
        replaceDraft(MediaDraft.None)
        _state.update { it.copy(mediaErrorRes = null) }
    }

    fun discardChanges(onDone: () -> Unit) {
        if (inFlight) return
        inFlight = true
        copyGeneration++
        copyJob?.cancel()
        copyJob = null
        val stagedToDiscard = (_state.value.mediaDraft as? MediaDraft.New)?.staged
        val pendingPath = savedStateHandle.get<String>(KEY_PENDING_CAPTURE_PATH)
        clearPendingCapture()
        if (stagedToDiscard != null) {
            media?.discard(stagedToDiscard)
        }
        if (pendingPath != null) {
            File(pendingPath).delete()
        }
        onDone()
    }

    private fun launchStaging(cleanupFile: File?, stageBlock: suspend () -> StageResult) {
        copyJob?.cancel()
        val generation = ++copyGeneration
        _state.update { it.copy(copying = true, mediaErrorRes = null) }
        copyJob = viewModelScope.launch {
            try {
                val result = stageBlock()
                if (cleanupFile != null) {
                    withContext(NonCancellable + Dispatchers.IO) { cleanupFile.delete() }
                }
                if (generation != copyGeneration) {
                    // Cópia cancelada que terminou tarde: não mexe na tela da cópia seguinte.
                    if (result is StageResult.Ready) media?.discard(result.media)
                    return@launch
                }
                when (result) {
                    is StageResult.Ready -> replaceDraft(MediaDraft.New(result.media))
                    StageResult.VideoTooLarge ->
                        _state.update { it.copy(mediaErrorRes = R.string.exercise_media_error_video_too_large) }
                    StageResult.Unreadable ->
                        _state.update { it.copy(mediaErrorRes = R.string.exercise_media_error_unreadable) }
                    StageResult.NoSpace ->
                        _state.update { it.copy(mediaErrorRes = R.string.progress_photos_no_space) }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (cleanupFile != null) {
                    withContext(NonCancellable + Dispatchers.IO) { cleanupFile.delete() }
                }
                if (generation == copyGeneration) _state.update { it.copy(copying = false) }
            }
        }
    }

    private fun replaceDraft(next: MediaDraft) {
        val previousNew = (_state.value.mediaDraft as? MediaDraft.New)?.staged
        if (previousNew != null && previousNew != (next as? MediaDraft.New)?.staged) {
            media?.discard(previousNew)
        }
        persistMediaDraft(next)
        updateEditing { it.copy(mediaDraft = next, mediaErrorRes = null) }
    }

    fun save(onDone: () -> Unit) {
        val current = _state.value
        if (inFlight || !current.loaded || current.copying) return
        val trimmed = current.name.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(nameErrorRes = R.string.exercise_error_name_required) }
            return
        }
        if (current.mediaDraft is MediaDraft.New && !File(current.mediaDraft.staged.path).isFile) {
            val fallback = persistedMedia ?: MediaDraft.None
            persistMediaDraft(fallback)
            updateEditing {
                it.copy(mediaDraft = fallback, mediaErrorRes = R.string.exercise_media_error_lost_draft)
            }
            return
        }
        // Só a falha solta a trava: depois de fechar, a tela ainda aceita toques durante a transição.
        inFlight = true
        _state.update {
            it.copy(saving = true, nameErrorRes = null, typeErrorRes = null, mediaErrorRes = null)
        }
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
                val targetId = effectiveId()
                val savedId = if (targetId == null) {
                    repo.create(draft).also { created ->
                        savedStateHandle[KEY_CREATED_ID] = created
                        _state.update { it.copy(alreadyCreated = true) }
                    }
                } else {
                    repo.update(targetId, draft)
                    targetId
                }
                initial = initial.copy(
                    name = trimmed,
                    muscle = draft.muscle,
                    type = draft.type,
                    equipment = draft.equipment,
                    loadStepGrams = draft.loadStepGrams,
                    note = draft.note?.trim().orEmpty(),
                    defaultRestSeconds = draft.defaultRestSeconds,
                )

                val currentPersisted = persistedMedia
                val oldFileName = currentPersisted
                    ?.takeIf { it.kind == ExerciseMediaKind.PHOTO || it.kind == ExerciseMediaKind.VIDEO }
                    ?.value
                val desiredMedia = current.mediaDraft

                when (desiredMedia) {
                    is MediaDraft.New -> {
                        val store = requireNotNull(media) { "WorkoutMediaStore necessário para salvar arquivo" }
                        val savedName = store.commitExercise(desiredMedia.staged, replacing = oldFileName) { fileName ->
                            repo.setMedia(savedId, desiredMedia.staged.kind, fileName)
                            fileName
                        }
                        val nextSaved = MediaDraft.Saved(desiredMedia.staged.kind, savedName)
                        persistedMedia = nextSaved
                        initial = initial.copy(mediaDraft = nextSaved)
                        persistMediaDraft(nextSaved)
                    }
                    is MediaDraft.Link -> {
                        if (currentPersisted?.kind != ExerciseMediaKind.LINK || currentPersisted.value != desiredMedia.url) {
                            repo.setMedia(savedId, ExerciseMediaKind.LINK, desiredMedia.url)
                            if (oldFileName != null) media?.deleteExercise(oldFileName)
                        }
                        val nextSaved = MediaDraft.Saved(ExerciseMediaKind.LINK, desiredMedia.url)
                        persistedMedia = nextSaved
                        initial = initial.copy(mediaDraft = nextSaved)
                        persistMediaDraft(nextSaved)
                    }
                    MediaDraft.None -> {
                        if (currentPersisted != null) {
                            repo.setMedia(savedId, null, null)
                            if (oldFileName != null) media?.deleteExercise(oldFileName)
                            persistedMedia = null
                            initial = initial.copy(mediaDraft = MediaDraft.None)
                            persistMediaDraft(MediaDraft.None)
                        }
                    }
                    is MediaDraft.Saved -> Unit
                }

                done = true
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: ExerciseTypeLocked) {
                _state.update { it.copy(typeErrorRes = R.string.exercise_type_locked_hint, hasHistory = true) }
            } catch (_: MediaQuotaException) {
                _state.update { it.copy(mediaErrorRes = R.string.progress_photos_quota_exceeded) }
            } catch (_: FileNotFoundException) {
                val fallback = persistedMedia ?: MediaDraft.None
                persistMediaDraft(fallback)
                updateEditing {
                    it.copy(mediaDraft = fallback, mediaErrorRes = R.string.exercise_media_error_lost_draft)
                }
            } catch (e: IOException) {
                val errRes = if (isNoSpaceError(e)) {
                    R.string.progress_photos_no_space
                } else {
                    R.string.exercise_media_error_unreadable
                }
                _state.update { it.copy(mediaErrorRes = errRes) }
            } catch (e: Exception) {
                // Banco cheio ou qualquer outra falha do Room: a tela fica aberta, sem derrubar o app.
                val errRes = if (isNoSpaceError(e)) {
                    R.string.progress_photos_no_space
                } else {
                    R.string.session_save_failed
                }
                _state.update { it.copy(mediaErrorRes = errRes) }
            } finally {
                if (!done) {
                    inFlight = false
                    _state.update { it.copy(saving = false).withComputedDirty() }
                }
            }
        }
    }

    fun toggleHidden(onDone: () -> Unit) {
        val id = exerciseId ?: return
        if (inFlight || !_state.value.isReady) return
        inFlight = true
        val targetHidden = !_state.value.archived
        viewModelScope.launch {
            var done = false
            try {
                repo.setHidden(id, targetHidden)
                done = true
                onDone()
            } finally {
                if (!done) inFlight = false
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = exerciseId ?: return
        if (inFlight || _state.value.isReady) return
        inFlight = true
        copyGeneration++
        copyJob?.cancel()
        copyJob = null
        val stagedToDiscard = (_state.value.mediaDraft as? MediaDraft.New)?.staged
        val pendingPath = savedStateHandle.get<String>(KEY_PENDING_CAPTURE_PATH)
        clearPendingCapture()
        viewModelScope.launch {
            var done = false
            try {
                repo.delete(id)
                if (stagedToDiscard != null) media?.discard(stagedToDiscard)
                if (pendingPath != null) File(pendingPath).delete()
                done = true
                onDone()
            } finally {
                if (!done) inFlight = false
            }
        }
    }

    private fun clearPendingCapture() {
        savedStateHandle.remove<String>(KEY_PENDING_CAPTURE_PATH)
        savedStateHandle.remove<String>(KEY_PENDING_CAPTURE_KIND)
        savedStateHandle.remove<String>(KEY_PENDING_CAPTURE_URI)
    }

    private fun persistMediaDraft(draft: MediaDraft) {
        when (draft) {
            MediaDraft.None -> {
                savedStateHandle[KEY_MEDIA_DRAFT_KIND] = DRAFT_NONE
                savedStateHandle.remove<String>(KEY_MEDIA_DRAFT_MEDIA_KIND)
                savedStateHandle.remove<String>(KEY_MEDIA_DRAFT_VALUE)
                savedStateHandle.remove<Long>(KEY_MEDIA_DRAFT_BYTES)
            }
            is MediaDraft.Saved -> {
                savedStateHandle[KEY_MEDIA_DRAFT_KIND] = DRAFT_SAVED
                savedStateHandle[KEY_MEDIA_DRAFT_MEDIA_KIND] = draft.kind.name
                savedStateHandle[KEY_MEDIA_DRAFT_VALUE] = draft.value
                savedStateHandle.remove<Long>(KEY_MEDIA_DRAFT_BYTES)
            }
            is MediaDraft.New -> {
                savedStateHandle[KEY_MEDIA_DRAFT_KIND] = DRAFT_NEW
                savedStateHandle[KEY_MEDIA_DRAFT_MEDIA_KIND] = draft.staged.kind.name
                savedStateHandle[KEY_MEDIA_DRAFT_VALUE] = draft.staged.path
                savedStateHandle[KEY_MEDIA_DRAFT_BYTES] = draft.staged.bytes
            }
            is MediaDraft.Link -> {
                savedStateHandle[KEY_MEDIA_DRAFT_KIND] = DRAFT_LINK
                savedStateHandle.remove<String>(KEY_MEDIA_DRAFT_MEDIA_KIND)
                savedStateHandle[KEY_MEDIA_DRAFT_VALUE] = draft.url
                savedStateHandle.remove<Long>(KEY_MEDIA_DRAFT_BYTES)
            }
        }
    }

    private fun restoreMediaDraft(): MediaDraft? {
        return when (savedStateHandle.get<String>(KEY_MEDIA_DRAFT_KIND)) {
            DRAFT_NONE -> MediaDraft.None
            DRAFT_SAVED -> {
                val kind = savedStateHandle.enumOrNull<ExerciseMediaKind>(KEY_MEDIA_DRAFT_MEDIA_KIND) ?: return null
                val value = savedStateHandle.get<String>(KEY_MEDIA_DRAFT_VALUE) ?: return null
                MediaDraft.Saved(kind, value)
            }
            DRAFT_NEW -> {
                val kind = savedStateHandle.enumOrNull<ExerciseMediaKind>(KEY_MEDIA_DRAFT_MEDIA_KIND) ?: return null
                val path = savedStateHandle.get<String>(KEY_MEDIA_DRAFT_VALUE) ?: return null
                val bytes = savedStateHandle.get<Long>(KEY_MEDIA_DRAFT_BYTES) ?: return null
                MediaDraft.New(StagedMedia(path, kind, bytes))
            }
            DRAFT_LINK -> {
                val url = savedStateHandle.get<String>(KEY_MEDIA_DRAFT_VALUE) ?: return null
                MediaDraft.Link(url)
            }
            else -> null
        }
    }

    private fun Exercise.toSavedMediaDraft(): MediaDraft.Saved? {
        val kind = mediaKind ?: return null
        val value = mediaValue ?: return null
        return MediaDraft.Saved(kind, value)
    }

    private inline fun <reified E : Enum<E>> SavedStateHandle.enumOrNull(key: String): E? {
        val raw = get<String>(key) ?: return null
        return enumValues<E>().firstOrNull { it.name == raw }
    }

    private companion object {
        const val KEY_CREATED_ID = "created_id"
        const val KEY_NAME = "name"
        const val KEY_MUSCLE = "muscle"
        const val KEY_TYPE = "type"
        const val KEY_EQUIPMENT = "equipment"
        const val KEY_LOAD_STEP = "load_step"
        const val KEY_NOTE = "note"
        const val KEY_REST = "rest"
        const val KEY_MEDIA_DRAFT_KIND = "media_draft_kind"
        const val KEY_MEDIA_DRAFT_MEDIA_KIND = "media_draft_media_kind"
        const val KEY_MEDIA_DRAFT_VALUE = "media_draft_value"
        const val KEY_MEDIA_DRAFT_BYTES = "media_draft_bytes"
        const val KEY_PENDING_CAPTURE_PATH = "pending_capture_path"
        const val KEY_PENDING_CAPTURE_KIND = "pending_capture_kind"
        const val KEY_PENDING_CAPTURE_URI = "pending_capture_uri"
        const val KEY_LINK_DIALOG_OPEN = "link_dialog_open"
        const val KEY_LINK_INPUT_TEXT = "link_input_text"

        const val DRAFT_NONE = "NONE"
        const val DRAFT_SAVED = "SAVED"
        const val DRAFT_NEW = "NEW"
        const val DRAFT_LINK = "LINK"
    }
}
