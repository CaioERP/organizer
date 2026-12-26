package com.personalorganizer.feature.training.history

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.feature.training.session.numericDigits
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.deleteDocumentSafely
import com.personalorganizer.ui.common.openForExport
import com.personalorganizer.ui.common.queryDocumentSize
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

@Composable
fun HistoryScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    deletedSessionId: Long? = null,
    onConsumeDeletedSession: () -> Unit = {},
) {
    val vm: HistoryViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HistoryViewModel(
                    history = container.history,
                    logicalDay = container.logicalDay,
                    appScope = container.appScope,
                ) as T
        },
    )
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val appContext = context.applicationContext
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)
    val undoWindow = rememberUndoWindow()
    var pickingExport by rememberSaveable { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        pickingExport = false
        if (uri != null) {
            val resources = appContext.resources
            vm.export(
                muscleLabel = { resources.getString(it.labelRes) },
                typeLabel = { resources.getString(it.labelRes) },
                open = { openForExport { mode -> appContext.contentResolver.openOutputStream(uri, mode) } },
                documentSize = { queryDocumentSize(appContext.contentResolver, uri) },
                deleteDocument = { deleteDocumentSafely(appContext.contentResolver, uri) },
            )
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (context.findActivity()?.isChangingConfigurations != true) {
            vm.flushPending()
        }
    }
    DisposableEffect(vm) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                vm.flushPending()
            }
        }
    }

    var undoVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.hasPendingDeletion) {
        if (state.hasPendingDeletion) {
            if (!undoVisible) {
                undoVisible = true
                undoAnnouncer.announce(R.string.history_deleted_message) { vm.undoDelete() }
            }
        } else {
            if (undoVisible) undoAnnouncer.dismiss()
            undoVisible = false
        }
    }

    LaunchedEffect(deletedSessionId) {
        if (deletedSessionId != null) {
            undoVisible = true
            vm.deleteSession(deletedSessionId, undoWindow())
            undoAnnouncer.announce(R.string.history_deleted_message) { vm.undoDelete() }
            onConsumeDeletedSession()
        }
    }

    val exportDoneText = stringResource(R.string.history_export_done)
    val exportFailedText = stringResource(R.string.history_export_failed)
    LaunchedEffect(state.exportMessage) {
        val message = state.exportMessage ?: return@LaunchedEffect
        val text = when (message) {
            HistoryExportMessage.Done -> exportDoneText
            HistoryExportMessage.Failed -> exportFailedText
        }
        snackbarHostState.showSnackbar(text)
        vm.consumeExportMessage()
    }

    val deleteFailedText = stringResource(R.string.history_delete_failed)
    LaunchedEffect(state.deleteFailed) {
        if (state.deleteFailed) {
            try {
                snackbarHostState.showSnackbar(deleteFailedText)
            } finally {
                vm.consumeDeleteFailed()
            }
        }
    }

    HistoryContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenSession = onOpenSession,
        onExport = {
            if (!state.exporting && !pickingExport) {
                pickingExport = true
                try {
                    exportLauncher.launch("treinos-${state.today}.csv")
                } catch (_: ActivityNotFoundException) {
                    pickingExport = false
                    vm.reportExportFailed()
                }
            }
        },
    )
}

@Composable
fun HistoryContent(
    state: HistoryUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onExport: () -> Unit = {},
) {
    val colors = MaterialTheme.organizerColors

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
                ScreenTitle(
                    text = stringResource(R.string.history_title),
                    modifier = Modifier.weight(1f),
                )
                if (state.loaded && state.groups.isNotEmpty()) {
                    OrganizerIconButton(
                        icon = HistoryExportIcon,
                        contentDescription = stringResource(R.string.history_export),
                        onClick = onExport,
                        enabled = !state.exporting,
                    )
                }
            }

            if (!state.loaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (state.groups.isEmpty()) {
                EmptyState(
                    icon = OrganizerIcons.Clock,
                    message = stringResource(R.string.history_empty),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Space.screen),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Space.screen,
                        end = Space.screen,
                        top = Space.xs,
                        bottom = Space.xxxl,
                    ),
                ) {
                    state.groups.forEach { group ->
                        item(key = "month_${group.month}") {
                            Text(
                                text = formatHistoryMonthHeader(group.month, state.today),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.soft,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = Space.m, bottom = Space.xs)
                                    .semantics { heading() },
                            )
                        }
                        itemsIndexed(group.entries, key = { _, item -> item.id }) { index, entry ->
                            if (index > 0) HorizontalDivider(color = colors.line)
                            ListItemRow(
                                icon = OrganizerIcons.Dumbbell,
                                title = entry.name,
                                supportingAnnotated = numericDigits(
                                    formatHistoryRowSupporting(entry.day, entry.startedAt, entry.endedAt),
                                ),
                                onClick = { onOpenSession(entry.id) },
                                trailing = {
                                    Icon(
                                        imageVector = OrganizerIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.soft,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private val HistoryExportIcon: ImageVector by lazy {
    val ink = SolidColor(Color.Black)
    ImageVector.Builder(
        name = "HistoryExport",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        listOf(
            "M12 4 V15",
            "M7 10 L12 15 L17 10",
            "M5 17 V19 A2 2 0 0 0 7 21 H17 A2 2 0 0 0 19 19 V17",
        ).forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
