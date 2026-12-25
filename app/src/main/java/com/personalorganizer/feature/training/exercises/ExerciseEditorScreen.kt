package com.personalorganizer.feature.training.exercises

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.ui.common.NumberStepper
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.newCameraFile
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.io.File

@Composable
fun ExerciseEditorScreen(
    id: Long?,
    prefillName: String?,
    container: AppContainer,
    onClose: () -> Unit,
    cameraUriForFile: (File) -> Uri = { file ->
        FileProvider.getUriForFile(
            container.appContext,
            "${container.appContext.packageName}.fileprovider",
            file,
        )
    },
) {
    val vm: ExerciseEditorViewModel = viewModel(
        key = "exercise_editor_${id ?: "new"}_${prefillName.orEmpty()}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                ExerciseEditorViewModel(
                    exerciseId = id,
                    prefillName = prefillName,
                    repo = container.exercises,
                    media = container.workoutMedia,
                    contentResolver = container.appContext.contentResolver,
                    savedStateHandle = extras.createSavedStateHandle(),
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val appContext = container.appContext

    var showCaptureChoice by rememberSaveable { mutableStateOf(false) }
    var showReplaceSheet by rememberSaveable { mutableStateOf(false) }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) vm.onMediaPicked(uri) else vm.onPickCancelled()
    }
    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        vm.onCaptureResult(success)
    }
    val videoLauncher = rememberLauncherForActivityResult(
        contract = CaptureShortVideo(),
    ) { success ->
        vm.onCaptureResult(success)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        vm.refreshUsage()
    }

    val launchDevicePicker = {
        if (vm.beginPick()) {
            pickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
            )
        }
    }

    ExerciseEditorContent(
        state = state,
        onClose = { vm.discardChanges(onClose) },
        onNameChange = vm::setName,
        onMuscleChange = vm::setMuscle,
        onTypeChange = vm::setType,
        onEquipmentChange = vm::setEquipment,
        onStepLoad = vm::stepLoadGrams,
        onNoteChange = vm::setNote,
        onStepRest = vm::stepRestSeconds,
        onSave = { vm.save(onClose) },
        onToggleHidden = { vm.toggleHidden(onClose) },
        onDelete = { vm.delete(onClose) },
        resolveSavedFile = container.workoutMedia::exerciseFile,
        onRecordOrPhoto = {
            if (!state.copying && !state.saving) showCaptureChoice = true
        },
        onPickFromDevice = launchDevicePicker,
        onUseLink = {
            if (!state.copying && !state.saving) vm.openLinkDialog()
        },
        onChangeMedia = {
            if (!state.copying && !state.saving) showReplaceSheet = true
        },
        onRemoveMedia = vm::removeMedia,
        onCancelCopy = vm::cancelCopy,
    )

    if (showCaptureChoice) {
        CaptureChoiceSheet(
            onCaptureVideo = {
                if (!showCaptureChoice) return@CaptureChoiceSheet
                showCaptureChoice = false
                val videoFile = newCameraFile(appContext.cacheDir, extension = "mp4")
                val uri = cameraUriForFile(videoFile)
                vm.prepareCapture(ExerciseMediaKind.VIDEO, videoFile, uri)
                try {
                    videoLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    vm.onCameraAbsent(videoFile)
                }
            },
            onCapturePhoto = {
                if (!showCaptureChoice) return@CaptureChoiceSheet
                showCaptureChoice = false
                val photoFile = newCameraFile(appContext.cacheDir)
                val uri = cameraUriForFile(photoFile)
                vm.prepareCapture(ExerciseMediaKind.PHOTO, photoFile, uri)
                try {
                    photoLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    vm.onCameraAbsent(photoFile)
                }
            },
            onDismiss = { showCaptureChoice = false },
        )
    }

    if (showReplaceSheet) {
        ReplaceMediaSourceSheet(
            onRecordOrPhoto = {
                if (!showReplaceSheet) return@ReplaceMediaSourceSheet
                showReplaceSheet = false
                showCaptureChoice = true
            },
            onPickFromDevice = {
                if (!showReplaceSheet) return@ReplaceMediaSourceSheet
                showReplaceSheet = false
                launchDevicePicker()
            },
            onUseLink = {
                if (!showReplaceSheet) return@ReplaceMediaSourceSheet
                showReplaceSheet = false
                vm.openLinkDialog()
            },
            onDismiss = { showReplaceSheet = false },
        )
    }

    if (state.linkDialogOpen) {
        ExerciseLinkDialog(
            text = state.linkInputText,
            errorRes = state.linkErrorRes,
            onTextChange = vm::setLinkInputText,
            onConfirm = vm::confirmLink,
            onDismiss = vm::dismissLinkDialog,
        )
    }
}

@Composable
fun ExerciseEditorContent(
    state: ExerciseEditorUiState,
    onClose: () -> Unit,
    onNameChange: (String) -> Unit,
    onMuscleChange: (MuscleGroup) -> Unit,
    onTypeChange: (ExerciseType) -> Unit,
    onEquipmentChange: (Equipment) -> Unit,
    onStepLoad: (Int) -> Unit,
    onNoteChange: (String) -> Unit,
    onStepRest: (Int) -> Unit,
    onSave: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
    resolveSavedFile: (String) -> File = { File(it) },
    onRecordOrPhoto: () -> Unit = {},
    onPickFromDevice: () -> Unit = {},
    onUseLink: () -> Unit = {},
    onChangeMedia: () -> Unit = {},
    onRemoveMedia: () -> Unit = {},
    onCancelCopy: () -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }

    val attemptClose = {
        if (state.dirty) showDiscardConfirm = true else onClose()
    }
    BackHandler(enabled = state.dirty || state.copying, onBack = attemptClose)
    LaunchedEffect(state.notFound) {
        if (state.notFound) onClose()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = attemptClose,
                )
                ScreenTitle(
                    text = stringResource(
                        if (state.isNew) R.string.exercise_new_title else R.string.exercise_edit_title,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = onSave,
                    enabled = state.loaded && !state.saving && !state.copying,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Space.screen, vertical = Space.m)
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.exercise_save))
                }
            }
        },
    ) { innerPadding ->
        if (!state.loaded) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.screen, vertical = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.exercise_name_label)) },
                    isError = state.nameErrorRes != null,
                    supportingText = state.nameErrorRes?.let { res ->
                        {
                            Text(
                                text = stringResource(res),
                                color = colors.alert,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                ChoiceDropdownField(
                    label = stringResource(R.string.exercise_muscle_label),
                    valueText = stringResource(state.muscle.labelRes),
                    options = MuscleGroup.entries,
                    optionLabel = { stringResource(it.labelRes) },
                    onSelect = onMuscleChange,
                )

                ChoiceDropdownField(
                    label = stringResource(R.string.exercise_type_label),
                    valueText = stringResource(state.type.labelRes),
                    options = ExerciseType.entries,
                    optionLabel = { stringResource(it.labelRes) },
                    onSelect = onTypeChange,
                    enabled = !state.hasHistory,
                    helperText = if (state.hasHistory || state.typeErrorRes != null) {
                        stringResource(R.string.exercise_type_locked_hint)
                    } else {
                        null
                    },
                )

                if (state.type == ExerciseType.LOAD_REPS) {
                    val currentEquip = state.equipment ?: Equipment.BARBELL
                    ChoiceDropdownField(
                        label = stringResource(R.string.exercise_equipment_label),
                        valueText = stringResource(currentEquip.labelRes),
                        options = Equipment.entries,
                        optionLabel = { stringResource(it.labelRes) },
                        onSelect = onEquipmentChange,
                    )
                }

                if (state.type == ExerciseType.LOAD_REPS || state.type == ExerciseType.BODYWEIGHT) {
                    NumberStepper(
                        label = stringResource(R.string.exercise_load_step_label),
                        valueText = formatKg(state.loadStepGrams),
                        onDecrease = { onStepLoad(-LOAD_STEP_INCREMENT_GRAMS) },
                        onIncrease = { onStepLoad(LOAD_STEP_INCREMENT_GRAMS) },
                        canDecrease = state.loadStepGrams > MIN_LOAD_STEP_GRAMS,
                        canIncrease = state.loadStepGrams < MAX_LOAD_STEP_GRAMS,
                    )
                }

                OutlinedTextField(
                    value = state.note,
                    onValueChange = onNoteChange,
                    label = { Text(stringResource(R.string.exercise_note_label)) },
                    minLines = 2,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                ExerciseMediaSection(
                    mediaDraft = state.mediaDraft,
                    copying = state.copying,
                    saving = state.saving,
                    usedBytes = state.usedBytes,
                    mediaErrorRes = state.mediaErrorRes,
                    resolveSavedFile = resolveSavedFile,
                    onRecordOrPhoto = onRecordOrPhoto,
                    onPickFromDevice = onPickFromDevice,
                    onUseLink = onUseLink,
                    onChangeMedia = onChangeMedia,
                    onRemoveMedia = onRemoveMedia,
                    onCancelCopy = onCancelCopy,
                )

                NumberStepper(
                    label = stringResource(R.string.exercise_rest_label),
                    valueText = if (state.defaultRestSeconds == 0) {
                        stringResource(R.string.exercise_rest_none)
                    } else {
                        formatDuration(state.defaultRestSeconds)
                    },
                    onDecrease = { onStepRest(-REST_STEP_SECONDS) },
                    onIncrease = { onStepRest(REST_STEP_SECONDS) },
                    canDecrease = state.defaultRestSeconds > MIN_REST_SECONDS,
                    canIncrease = state.defaultRestSeconds < MAX_REST_SECONDS,
                )

                if (!state.isNew) {
                    if (state.isReady) {
                        OrganizerOutlinedButton(
                            onClick = onToggleHidden,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (state.archived) R.string.exercise_show_again else R.string.exercise_hide,
                                ),
                            )
                        }
                    } else {
                        TextButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.exercise_delete),
                                color = colors.alert,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        val body = buildString {
            append(stringResource(R.string.exercise_delete_body))
            if (state.hasHistory) {
                append(" ")
                append(stringResource(R.string.exercise_delete_history_kept))
            }
            if (state.hasSavedMediaFile) {
                append(" ")
                append(stringResource(R.string.exercise_delete_media_deleted))
            }
        }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.exercise_delete_title)) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text(stringResource(R.string.exercise_delete), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.exercise_discard_title)) },
            text = {
                Text(
                    stringResource(
                        if (state.alreadyCreated) R.string.exercise_discard_body_created else R.string.exercise_discard_body,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardConfirm = false
                    onClose()
                }) {
                    Text(stringResource(R.string.exercise_discard_action), color = colors.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.exercise_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun <T> ChoiceDropdownField(
    label: String,
    valueText: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    helperText: String? = null,
) {
    val colors = MaterialTheme.organizerColors
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.soft,
        )
        Box {
            OrganizerOutlinedButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = valueText, modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = OrganizerIcons.ExpandMore,
                        contentDescription = null,
                        tint = if (enabled) colors.soft else colors.outline.copy(alpha = 0.38f),
                    )
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option)) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        },
                    )
                }
            }
        }
        if (helperText != null) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.soft,
            )
        }
    }
}
