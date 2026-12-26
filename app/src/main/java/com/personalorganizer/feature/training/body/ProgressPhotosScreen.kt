package com.personalorganizer.feature.training.body

import android.content.ActivityNotFoundException
import android.content.res.Resources
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.ProgressPhoto
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.LocalImage
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.ZoomableImage
import com.personalorganizer.ui.common.newCameraFile
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val MAX_COMPARE_SELECTION = 2
private const val BYTES_PER_MIB = 1024.0 * 1024.0

@Composable
fun ProgressPhotosScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenPhoto: (Long) -> Unit,
    onCompare: (Long, Long) -> Unit,
    deletedPhotoId: Long? = null,
    onConsumeDeletedPhoto: () -> Unit = {},
    cameraUriForFile: (java.io.File) -> Uri = { file ->
        FileProvider.getUriForFile(
            container.appContext,
            "${container.appContext.packageName}.fileprovider",
            file,
        )
    },
) {
    val vm: ProgressPhotosViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ProgressPhotosViewModel(
                body = container.body,
                workoutMedia = container.workoutMedia,
                logicalDay = container.logicalDay,
                appContext = container.appContext,
                appScope = container.appScope,
            ) as T
        },
    )
    val state by vm.state.collectAsState()
    val appContext = container.appContext
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val undoWindow = rememberUndoWindow()
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)

    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var addEpochDay by rememberSaveable { mutableStateOf(container.logicalDay.today().toEpochDay()) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var cameraAbsent by rememberSaveable { mutableStateOf(false) }

    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(longArrayOf()) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_GALLERY_BATCH),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            showAddSheet = false
            vm.importGalleryPhotos(uris, LocalDate.ofEpochDay(addEpochDay))
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val path = pendingCameraPath
        val epoch = pendingCameraEpochDay ?: addEpochDay
        pendingCameraPath = null
        pendingCameraEpochDay = null
        if (success) showAddSheet = false
        vm.importCameraPhoto(path, success, LocalDate.ofEpochDay(epoch))
    }

    BackHandler(enabled = selecting) {
        selecting = false
        selectedIds = longArrayOf()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        vm.refreshUsage()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }

    LaunchedEffect(deletedPhotoId) {
        if (deletedPhotoId != null) {
            vm.deletePhoto(deletedPhotoId, undoWindow())
            undoAnnouncer.announce(R.string.progress_photo_deleted_message) { vm.undoDelete() }
            onConsumeDeletedPhoto()
        }
    }

    LaunchedEffect(state.notice) {
        val current = state.notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = current.format(resources),
            duration = SnackbarDuration.Long,
        )
        vm.clearNotice()
    }

    val visibleIds = remember(state.groups) {
        state.groups.flatMap { it.photos }.map { it.id }.toSet()
    }
    val validSelected = remember(selectedIds, visibleIds) {
        selectedIds.filter { it in visibleIds }
    }
    LaunchedEffect(state.loaded, state.totalCount) {
        if (selecting && state.loaded && state.totalCount < MAX_COMPARE_SELECTION) {
            selecting = false
            selectedIds = longArrayOf()
        }
    }

    ProgressPhotosContent(
        state = state,
        selecting = selecting,
        selectedIds = validSelected,
        snackbarHostState = snackbarHostState,
        progressFile = container.workoutMedia::progressFile,
        onBack = {
            if (selecting) {
                selecting = false
                selectedIds = longArrayOf()
            } else {
                onBack()
            }
        },
        onAddPhotos = {
            addEpochDay = container.logicalDay.today().toEpochDay()
            cameraAbsent = false
            showAddSheet = true
        },
        onStartCompare = {
            undoAnnouncer.dismiss()
            selecting = true
            selectedIds = longArrayOf()
        },
        onToggleSelect = { id ->
            selectedIds = if (id in validSelected) {
                validSelected.filterNot { it == id }.toLongArray()
            } else if (validSelected.size < MAX_COMPARE_SELECTION) {
                (validSelected + id).toLongArray()
            } else {
                validSelected.toLongArray()
            }
        },
        onOpenPhoto = { id ->
            undoAnnouncer.dismiss()
            vm.flushPending()
            onOpenPhoto(id)
        },
        onConfirmCompare = {
            if (validSelected.size == MAX_COMPARE_SELECTION) {
                val first = validSelected[0]
                val second = validSelected[1]
                selecting = false
                selectedIds = longArrayOf()
                onCompare(first, second)
            }
        },
    )

    if (showAddSheet) {
        AddProgressPhotosSheet(
            today = state.today,
            day = LocalDate.ofEpochDay(addEpochDay),
            cameraAbsent = cameraAbsent,
            onSelectDay = { addEpochDay = it.toEpochDay() },
            onCamera = {
                cameraAbsent = false
                val photoFile = newCameraFile(appContext.cacheDir)
                val uri = cameraUriForFile(photoFile)
                pendingCameraPath = photoFile.absolutePath
                pendingCameraEpochDay = addEpochDay
                try {
                    cameraLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    pendingCameraPath = null
                    pendingCameraEpochDay = null
                    photoFile.delete()
                    cameraAbsent = true
                }
            },
            onGallery = {
                cameraAbsent = false
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onDismiss = {
                cameraAbsent = false
                showAddSheet = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressPhotosContent(
    state: ProgressPhotosUiState,
    selecting: Boolean,
    selectedIds: List<Long>,
    snackbarHostState: SnackbarHostState,
    progressFile: (String) -> java.io.File,
    onBack: () -> Unit,
    onAddPhotos: () -> Unit,
    onStartCompare: () -> Unit,
    onToggleSelect: (Long) -> Unit,
    onOpenPhoto: (Long) -> Unit,
    onConfirmCompare: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val resources = LocalResources.current
    val missingText = stringResource(R.string.progress_photo_missing)
    var missingIds by remember { mutableStateOf(emptySet<Long>()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(inner),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                )
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val titleText = if (selecting) {
                        stringResource(R.string.progress_photos_selection_count, selectedIds.size)
                    } else {
                        stringResource(R.string.progress_photos_title)
                    }
                    ScreenTitle(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge.let {
                            if (selecting) it.merge(OrganizerTextStyles.numeric) else it
                        },
                    )
                    if (!selecting && state.totalCount >= MAX_COMPARE_SELECTION) {
                        TextButton(
                            onClick = onStartCompare,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.progress_photos_compare))
                        }
                    }
                }
            }

            if (state.importing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.action,
                    trackColor = colors.line,
                )
            }

            if (!state.loaded) return@Column

            if (state.totalCount == 0) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Space.screen),
                ) {
                    EmptyState(
                        icon = OrganizerIcons.Photo,
                        message = stringResource(R.string.progress_photos_empty),
                        action = {
                            Button(
                                onClick = onAddPhotos,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            ) {
                                Text(stringResource(R.string.progress_photos_add))
                            }
                        },
                    )
                    if (state.usedBytes > 0L) {
                        StorageFooter(
                            usedBytes = state.usedBytes,
                            modifier = Modifier.padding(top = Space.m, bottom = Space.l),
                        )
                    }
                }
                return@Column
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = Space.screen,
                    end = Space.screen,
                    top = Space.xs,
                    bottom = Space.l,
                ),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                state.groups.forEach { group ->
                    val dayLabel = resources.formatPhotoDay(group.day, state.today)
                    item(key = "header_${group.day.toEpochDay()}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            modifier = Modifier
                                .padding(top = Space.s, bottom = Space.xs)
                                .semantics { heading() },
                        )
                    }
                    itemsIndexed(group.photos, key = { _, photo -> photo.id }) { index, photo ->
                        val isSelected = photo.id in selectedIds
                        val isMissing = photo.id in missingIds
                        val baseDescription = stringResource(
                            R.string.progress_photos_cell_cd,
                            dayLabel,
                            index + 1,
                            group.photos.size,
                        )
                        val cellDescription = if (isMissing) {
                            stringResource(R.string.progress_photos_cell_missing_cd, baseDescription, missingText)
                        } else {
                            baseDescription
                        }
                        val interactionModifier = if (selecting) {
                            Modifier.toggleable(
                                value = isSelected,
                                role = Role.Checkbox,
                                onValueChange = { onToggleSelect(photo.id) },
                            )
                        } else {
                            Modifier.clickable { onOpenPhoto(photo.id) }
                        }
                        val selectionBorder = if (selecting && isSelected) {
                            Modifier.border(2.dp, colors.action, MaterialTheme.shapes.small)
                        } else {
                            Modifier
                        }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(MaterialTheme.shapes.small)
                                .then(selectionBorder)
                                .semantics { contentDescription = cellDescription }
                                .then(interactionModifier),
                        ) {
                            LocalImage(
                                file = progressFile(photo.fileName),
                                description = null,
                                missingText = missingText,
                                modifier = Modifier.fillMaxSize(),
                                onMissingChanged = { missing ->
                                    missingIds = if (missing) missingIds + photo.id else missingIds - photo.id
                                },
                            )
                            if (selecting) {
                                SelectionBadge(
                                    selected = isSelected,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(Space.xs),
                                )
                            }
                        }
                    }
                }
                item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                    StorageFooter(
                        usedBytes = state.usedBytes,
                        modifier = Modifier.padding(top = Space.m),
                    )
                }
            }

            if (selecting) {
                Button(
                    onClick = onConfirmCompare,
                    enabled = selectedIds.size == MAX_COMPARE_SELECTION,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.screen, vertical = Space.m)
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.progress_photos_compare))
                }
            } else {
                Button(
                    onClick = onAddPhotos,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.screen, vertical = Space.m)
                        .heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.progress_photos_add))
                }
            }
        }
    }
}

@Composable
private fun SelectionBadge(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.organizerColors
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) colors.action else colors.surface.copy(alpha = 0.8f))
            .border(
                width = 1.5.dp,
                color = if (selected) colors.action else colors.outline,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = OrganizerIcons.Check,
                contentDescription = null,
                tint = colors.onAction,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun StorageFooter(usedBytes: Long, modifier: Modifier = Modifier) {
    val mb = (usedBytes / BYTES_PER_MIB).roundToInt()
    Text(
        text = stringResource(R.string.progress_photos_storage_footer, mb),
        style = MaterialTheme.typography.bodySmall.merge(OrganizerTextStyles.numeric),
        color = MaterialTheme.organizerColors.soft,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddProgressPhotosSheet(
    today: LocalDate,
    day: LocalDate,
    cameraAbsent: Boolean,
    onSelectDay: (LocalDate) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MaterialTheme.organizerColors
    val stackButtons = LocalDensity.current.fontScale >= 1.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s)
                .padding(bottom = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Text(
                text = stringResource(R.string.progress_photos_add),
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            DayRow(day = day, today = today, onClick = { showPicker = true })
            if (cameraAbsent) {
                Text(
                    text = stringResource(R.string.progress_photos_camera_absent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.alert,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (stackButtons) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OrganizerOutlinedButton(
                        onClick = onCamera,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.progress_photos_camera))
                    }
                    OrganizerOutlinedButton(
                        onClick = onGallery,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.progress_photos_gallery))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OrganizerOutlinedButton(
                        onClick = onCamera,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.progress_photos_camera))
                    }
                    OrganizerOutlinedButton(
                        onClick = onGallery,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.progress_photos_gallery))
                    }
                }
            }
        }
    }

    if (showPicker) {
        DayPickerDialog(
            day = day,
            today = today,
            onDismiss = { showPicker = false },
            onSelect = { picked ->
                onSelectDay(picked)
                showPicker = false
            },
        )
    }
}

private fun ProgressPhotosNotice.format(resources: Resources): String = when (this) {
    is ProgressPhotosNotice.PartialFailure ->
        resources.getQuantityString(R.plurals.progress_photos_add_failed, count, count)
    is ProgressPhotosNotice.QuotaExceeded -> {
        val cause = resources.getString(R.string.progress_photos_quota_exceeded)
        if (failedCount > 0) {
            val countText = resources.getQuantityString(R.plurals.progress_photos_add_failed, failedCount, failedCount)
            resources.getString(R.string.progress_photos_quota_batch, cause, countText)
        } else {
            cause
        }
    }
    is ProgressPhotosNotice.NoSpace -> {
        val cause = resources.getString(R.string.progress_photos_no_space)
        if (failedCount > 0) {
            val countText = resources.getQuantityString(R.plurals.progress_photos_add_failed, failedCount, failedCount)
            resources.getString(R.string.progress_photos_no_space_batch, cause, countText)
        } else {
            cause
        }
    }
    ProgressPhotosNotice.BatchLimit -> resources.getString(R.string.progress_photos_batch_limit)
    is ProgressPhotosNotice.FailedOverLimit ->
        resources.getString(R.string.progress_photos_failed_over_limit, cause.format(resources).removeSuffix("."))
}

/** Foto de progresso aberta: data, zoom e menu para mudar data ou apagar. */
@Composable
fun ProgressPhotoScreen(
    photoId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onDeleted: (Long) -> Unit,
) {
    val photoState by produceState<Pair<Boolean, ProgressPhoto?>>(
        initialValue = false to null,
        key1 = photoId,
    ) {
        container.body.observePhotos().collect { list ->
            value = true to list.firstOrNull { it.id == photoId }
        }
    }
    val (loaded, photo) = photoState
    var popped by remember { mutableStateOf(false) }
    LaunchedEffect(loaded, photo) {
        if (loaded && photo == null && !popped) {
            popped = true
            onBack()
        }
    }

    val today = container.logicalDay.today()
    val resources = LocalResources.current
    var menuOpen by remember { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var moveFailed by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val inComposition = remember { AtomicBoolean(true) }
    val colors = MaterialTheme.organizerColors

    DisposableEffect(Unit) {
        inComposition.set(true)
        onDispose { inComposition.set(false) }
    }

    val moveFailedMessage = stringResource(R.string.session_save_failed)
    LaunchedEffect(moveFailed) {
        if (moveFailed) {
            try {
                snackbarHostState.showSnackbar(moveFailedMessage)
            } finally {
                moveFailed = false
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onBack,
                )
                Text(
                    text = photo?.let { resources.formatPhotoDay(it.day, today) }.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (photo != null) {
                    Box {
                        OrganizerIconButton(
                            icon = OrganizerIcons.More,
                            contentDescription = stringResource(R.string.action_more),
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.progress_photo_move_day)) },
                                onClick = {
                                    menuOpen = false
                                    showPicker = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.progress_photo_delete)) },
                                onClick = {
                                    menuOpen = false
                                    popped = true
                                    onDeleted(photo.id)
                                },
                            )
                        }
                    }
                }
            }

            if (photo != null) {
                val fullDate = formatFullDate(photo.day)
                ZoomableImage(
                    file = container.workoutMedia.progressFile(photo.fileName),
                    description = stringResource(R.string.progress_photo_compare_cd, fullDate),
                    missingText = stringResource(R.string.progress_photo_missing),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }

    if (showPicker && photo != null) {
        DayPickerDialog(
            day = photo.day,
            today = today,
            onDismiss = { showPicker = false },
            onSelect = { picked ->
                showPicker = false
                container.appScope.launch {
                    val failed = try {
                        container.body.movePhoto(photo.id, picked)
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.e("ProgressPhoto", "Falha ao mudar a data da foto", e)
                        true
                    }
                    if (failed) {
                        withContext(Dispatchers.Main.immediate) {
                            if (inComposition.get()) moveFailed = true
                        }
                    }
                }
            },
        )
    }
}
