package com.personalorganizer.feature.brain

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.LaunchedEffect
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.common.SegmentedControl
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.repo.LIST_SEARCH_DAY
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.debts.debtsItems
import com.personalorganizer.feature.brain.debts.rememberDebtSettler
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.lists.listsItems
import com.personalorganizer.feature.brain.reminders.remindersItems
import com.personalorganizer.feature.brain.reminders.RemindersSubTab
import com.personalorganizer.feature.brain.tasks.TaskEditorSheet
import com.personalorganizer.feature.brain.tasks.tasksItems
import com.personalorganizer.feature.brain.watch.WatchEditorSheet
import com.personalorganizer.feature.brain.watch.WatchRatingDialog
import com.personalorganizer.feature.brain.watch.watchItems
import com.personalorganizer.feature.today.formatLongDate
import androidx.annotation.StringRes
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

@Composable
fun BrainScreen(
    container: AppContainer,
    onNewNote: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onNewLink: () -> Unit,
    onEditLink: (Long) -> Unit,
    onNewReminder: () -> Unit = {},
    onEditReminder: (Long) -> Unit = {},
    onNewDate: () -> Unit = {},
    onEditDate: (Long) -> Unit = {},
    onOpenList: (Long) -> Unit = {},
) {
    val vm: BrainViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BrainViewModel(
                    notes = container.notes,
                    links = container.links,
                    tasks = container.tasks,
                    tags = container.tags,
                    search = container.brainSearch,
                    logicalDay = container.logicalDay,
                    brainReminders = container.brainReminders,
                    lists = container.lists,
                    watchItems = container.watchItems,
                    debts = container.debts,
                    reminderScheduler = container.reminders,
                    appScope = container.appScope,
                ) as T
            }
        },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshToday()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushPending()
    }
    // Se a tela sai de cena (troca de aba), o snackbar morre junto: grava o que esperava por ele.
    DisposableEffect(vm) {
        onDispose { vm.flushPending() }
    }
    val undoWindow = rememberUndoWindow()
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    // Folhas e diálogos sobrevivem à rotação. Itens em edição são guardados pelo id e relidos do estado
    // atual, para a folha refletir o banco e fechar sozinha se o item deixar de existir.
    var showQuickCapture by rememberSaveable { mutableStateOf(false) }
    var showTaskSheet by rememberSaveable { mutableStateOf(false) }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showListDialog by rememberSaveable { mutableStateOf(false) }
    // A leitura das tags é assíncrona: a resposta tardia de um item não pode trocar a folha de outro.
    var watchJob by remember { mutableStateOf<Job?>(null) }
    var showWatchSheet by rememberSaveable { mutableStateOf(false) }
    var editingWatchId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingWatchTags by rememberSaveable(
        stateSaver = listSaver<List<String>, String>(save = { it }, restore = { it }),
    ) { mutableStateOf<List<String>>(emptyList()) }
    var showDebtSheet by rememberSaveable { mutableStateOf(false) }
    var editingDebtId by rememberSaveable { mutableStateOf<Long?>(null) }

    val editingTask = editingTaskId?.let { id ->
        (state.pendingTasks + state.completedTasks).firstOrNull { it.id == id }
    }
    val editingWatch = editingWatchId?.let { id -> state.watchItems.firstOrNull { it.id == id } }
    val editingDebt = editingDebtId?.let { id ->
        (state.openDebts + state.paidDebts).firstOrNull { it.id == id }
    }
    // Item apagado enquanto a folha estava aberta (ou id restaurado que não existe mais): fecha a folha.
    LaunchedEffect(state.loaded, showTaskSheet, editingTaskId, editingTask) {
        if (state.loaded && showTaskSheet && editingTaskId != null && editingTask == null) {
            showTaskSheet = false
            editingTaskId = null
        }
    }
    LaunchedEffect(state.loaded, showWatchSheet, editingWatchId, editingWatch) {
        if (state.loaded && showWatchSheet && editingWatchId != null && editingWatch == null) {
            showWatchSheet = false
            editingWatchId = null
        }
    }
    LaunchedEffect(state.loaded, showDebtSheet, editingDebtId, editingDebt) {
        if (state.loaded && showDebtSheet && editingDebtId != null && editingDebt == null) {
            showDebtSheet = false
            editingDebtId = null
        }
    }

    BrainContent(
        state = state,
        onSelectFilter = vm::setFilter,
        onSelectLinkFilter = vm::setLinkFilter,
        onSelectRemindersSubTab = vm::setRemindersSubTab,
        onSelectWatchStatus = vm::setWatchStatus,
        onSelectWatchKind = vm::setWatchKind,
        onQueryChange = vm::setQuery,
        onOpenNote = onOpenNote,
        onOpenLink = { link -> openUrlExternally(container.appContext, link.url) },
        onEditLink = onEditLink,
        onToggleLinkStatus = vm::toggleLinkStatus,
        onToggleTaskComplete = vm::toggleTaskComplete,
        onEditTask = { task ->
            editingTaskId = task.id
            showTaskSheet = true
        },
        onMarkReminderDone = vm::markReminderDone,
        onSkipReminder = vm::skipReminder,
        onEditReminder = onEditReminder,
        onEditDate = onEditDate,
        onOpenList = onOpenList,
        onChangeWatchStatus = { item, st -> vm.setWatchStatus(item.id, st) },
        onRateWatch = vm::setWatchRating,
        onEditWatch = { item ->
            watchJob?.cancel()
            watchJob = scope.launch {
                editingWatchTags = container.watchItems.tagsFor(item.id)
                editingWatchId = item.id
                showWatchSheet = true
            }
        },
        swipe = SwipeActions(
            completeTask = { id -> vm.completeTaskWithUndo(id, undoWindow()) },
            deleteTask = { id -> vm.deleteTaskWithUndo(id, undoWindow()) },
            doneReminder = { id, due -> vm.markReminderDoneWithUndo(id, due, undoWindow()) },
            deleteReminder = { id -> vm.deleteReminderWithUndo(id, undoWindow()) },
            payDebt = { id -> vm.markDebtPaidWithUndo(id, undoWindow()) },
            deleteDebt = { id -> vm.deleteDebtWithUndo(id, undoWindow()) },
            undo = { vm.undoPending() },
        ),
        onMarkDebtPaid = vm::markDebtPaid,
        onReopenDebt = vm::reopenDebt,
        onSettleDebts = vm::settleDebts,
        onReopenDebts = vm::reopenDebts,
        onEditDebt = { debt ->
            editingDebtId = debt.id
            showDebtSheet = true
        },
        onQuickAdd = { showQuickCapture = true },
    )

    if (showQuickCapture) {
        QuickCaptureSheet(
            onDismiss = { showQuickCapture = false },
            onNewNote = onNewNote,
            onNewLink = onNewLink,
            onNewTask = {
                editingTaskId = null
                showTaskSheet = true
            },
            onNewReminder = onNewReminder,
            onNewDate = onNewDate,
            onNewList = { showListDialog = true },
            onNewWatch = {
                watchJob?.cancel()
                editingWatchId = null
                editingWatchTags = emptyList()
                showWatchSheet = true
            },
            onNewDebt = {
                editingDebtId = null
                showDebtSheet = true
            },
        )
    }

    // Sem item para editar e ainda carregando: não abre uma folha vazia no lugar da edição.
    if (showTaskSheet && (editingTaskId == null || editingTask != null)) {
        TaskEditorSheet(
            editingTask = editingTask,
            availableTags = state.availableTags,
            onDismiss = {
                showTaskSheet = false
                editingTaskId = null
            },
            onSave = { id, title, note, important, tags ->
                vm.saveTask(id, title, note, important, tags)
                showTaskSheet = false
                editingTaskId = null
            },
            onDelete = { id ->
                vm.deleteTask(id)
                showTaskSheet = false
                editingTaskId = null
            },
        )
    }

    if (showListDialog) {
        ListEditorDialog(
            initial = null,
            onDismiss = { showListDialog = false },
            onSave = { name, emoji, pinned ->
                showListDialog = false
                vm.createList(name, emoji, pinned, onOpenList)
            },
        )
    }

    if (showWatchSheet && (editingWatchId == null || editingWatch != null)) {
        WatchEditorSheet(
            editingItem = editingWatch,
            initialTags = editingWatchTags,
            availableTags = state.availableTags,
            onDismiss = {
                showWatchSheet = false
                editingWatchId = null
            },
            onSave = { id, title, kind, note, tags ->
                vm.saveWatchItem(id, title, kind, note, tags)
                showWatchSheet = false
                editingWatchId = null
            },
            onDelete = { id ->
                vm.deleteWatchItem(id)
                showWatchSheet = false
                editingWatchId = null
            },
        )
    }

    if (showDebtSheet && (editingDebtId == null || editingDebt != null)) {
        DebtEditorSheet(
            editingDebt = editingDebt,
            knownPeople = (state.openDebts + state.paidDebts).map { it.person },
            today = state.today,
            onDismiss = {
                showDebtSheet = false
                editingDebtId = null
            },
            onSave = { id, direction, person, cents, desc, day ->
                vm.saveDebt(id, direction, person, cents, desc, day)
                showDebtSheet = false
                editingDebtId = null
            },
            onDelete = { id ->
                vm.deleteDebt(id)
                showDebtSheet = false
                editingDebtId = null
            },
        )
    }
}

@Composable
fun BrainContent(
    state: BrainUiState,
    onSelectFilter: (BrainFilter) -> Unit,
    onSelectLinkFilter: (LinkFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenLink: (Link) -> Unit,
    onEditLink: (Long) -> Unit,
    onToggleLinkStatus: (Link) -> Unit,
    onToggleTaskComplete: (TaskItem) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onQuickAdd: () -> Unit,
    onSelectRemindersSubTab: (RemindersSubTab) -> Unit = {},
    onSelectWatchStatus: (WatchStatus?) -> Unit = {},
    onSelectWatchKind: (WatchKind?) -> Unit = {},
    onMarkReminderDone: (id: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    onSkipReminder: (id: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    onEditReminder: (Long) -> Unit = {},
    onEditDate: (Long) -> Unit = {},
    onOpenList: (Long) -> Unit = {},
    onChangeWatchStatus: (WatchItemEntity, WatchStatus) -> Unit = { _, _ -> },
    onRateWatch: (Long, Int?) -> Unit = { _, _ -> },
    onEditWatch: (WatchItemEntity) -> Unit = {},
    onMarkDebtPaid: (Long) -> Unit = {},
    onReopenDebt: (Long) -> Unit = {},
    onSettleDebts: suspend (String) -> List<Long> = { emptyList() },
    onReopenDebts: (List<Long>) -> Unit = {},
    onEditDebt: (DebtEntity) -> Unit = {},
    swipe: SwipeActions? = null,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)

    // Mostra o snackbar de 5 s com "Desfazer".
    fun announce(@StringRes message: Int) {
        val actions = swipe ?: return
        undoAnnouncer.announce(message, actions.undo)
    }

    val hidden = state.hiddenKeys
    val pendingTasks = state.pendingTasks.filter { taskKey(it.id) !in hidden }
    val completedTasks = state.completedTasks.filter { taskKey(it.id) !in hidden }
    val reminders = state.reminders.filter { reminderKey(it.id) !in hidden }
    val feed = state.feed
        .map { (day, items) -> day to items.filter { brainItemKey(it) !in hidden } }
        .filter { (_, items) -> items.isNotEmpty() }
    val (debtSummary, debtGroups) = withoutHiddenDebts(state.debtSummary, state.debtGroups, hidden)
    // Estado de expandir/diálogo das listas: fica aqui (e não dentro das linhas preguiçosas)
    // para sobreviver à rotação e a rolar a linha para fora da tela.
    var completedExpanded by rememberSaveable { mutableStateOf(false) }
    var paidDebtsExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedDebtKey by rememberSaveable { mutableStateOf<String?>(null) }
    var ratingTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val settleDebts = rememberDebtSettler(onSettleDebts, onReopenDebts, snackbarHostState)
    val clearSearchCd = stringResource(R.string.brain_search_clear_cd)
    val isSearching = state.query.isNotBlank()
    // Filtros do menu "Mais" ficam além da borda direita: ao selecioná-los, a faixa rola até o fim
    // para o chip selecionado aparecer inteiro (e de novo se a largura ou a fonte mudarem).
    val filterScroll = rememberScrollState()
    LaunchedEffect(state.filter, filterScroll.maxValue) {
        if (state.filter in BrainFilter.overflow) filterScroll.animateScrollTo(filterScroll.maxValue)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            ScreenTitle(
                modifier = Modifier.padding(horizontal = Space.screen),
                text = stringResource(R.string.brain_title),
            )

            Spacer(modifier = Modifier.height(12.dp))

            BrainSearchField(
                modifier = Modifier.padding(horizontal = Space.screen),
                query = state.query,
                onQueryChange = onQueryChange,
                contentDescription = stringResource(R.string.brain_search_cd),
                clearContentDescription = clearSearchCd,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // A faixa rola de borda a borda; a margem fica dentro da rolagem para não cortar o primeiro e o último chip.
            Row(
                modifier = Modifier
                    .testTag("brain_filter_row")
                    .fillMaxWidth()
                    .horizontalScroll(filterScroll)
                    .selectableGroup()
                    .padding(horizontal = Space.screen),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                BrainFilter.fixed.forEach { filter ->
                    FilterPill(
                        label = filter.label,
                        selected = !isSearching && state.filter == filter,
                        onClick = { onSelectFilter(filter) },
                    )
                }
                MoreFilterPill(
                    current = state.filter.takeIf { it in BrainFilter.overflow },
                    selected = !isSearching && state.filter in BrainFilter.overflow,
                    onSelect = onSelectFilter,
                )
            }

            if (!isSearching && state.filter == BrainFilter.LINKS) {
                Spacer(modifier = Modifier.height(Space.s))
                LinkStatusSubfilter(
                    modifier = Modifier.padding(horizontal = Space.screen),
                    selected = state.linkFilter,
                    onSelect = onSelectLinkFilter,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (!isSearching && state.filter == BrainFilter.TASKS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                ) {
                    tasksItems(
                            pending = pendingTasks,
                            completed = completedTasks,
                            completedExpanded = completedExpanded,
                            onToggleCompletedExpanded = { completedExpanded = !completedExpanded },
                            onToggleComplete = onToggleTaskComplete,
                            onEdit = onEditTask,
                            onSwipeComplete = swipe?.let { s ->
                                { task ->
                                    s.completeTask(task.id)
                                    announce(R.string.swipe_task_completed_message)
                                }
                            },
                            onSwipeDelete = swipe?.let { s ->
                                { task ->
                                    s.deleteTask(task.id)
                                    announce(R.string.swipe_task_deleted_message)
                                }
                            },
                    )
                }
            } else if (!isSearching && state.filter == BrainFilter.REMINDERS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                ) {
                    remindersItems(
                            today = state.today,
                            reminders = reminders,
                            dates = state.dates,
                            subTab = state.remindersSubTab,
                            onSelectSubTab = onSelectRemindersSubTab,
                            onMarkDone = onMarkReminderDone,
                            onSkip = onSkipReminder,
                            onEditReminder = onEditReminder,
                            onEditDate = onEditDate,
                            onSwipeDone = swipe?.let { s ->
                                { id, dueEpochDay ->
                                    s.doneReminder(id, dueEpochDay)
                                    announce(R.string.swipe_reminder_done_message)
                                }
                            },
                            onSwipeDelete = swipe?.let { s ->
                                { id ->
                                    s.deleteReminder(id)
                                    announce(R.string.swipe_reminder_deleted_message)
                                }
                            },
                    )
                }
            } else if (!isSearching && state.filter == BrainFilter.LISTS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                ) {
                    listsItems(
                        lists = state.lists,
                        onOpenList = onOpenList,
                    )
                }
            } else if (!isSearching && state.filter == BrainFilter.WATCH) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                ) {
                    watchItems(
                        items = state.watchItems,
                        selectedStatus = state.watchStatusFilter,
                        selectedKind = state.watchKindFilter,
                        onSelectStatus = onSelectWatchStatus,
                        onSelectKind = onSelectWatchKind,
                        onChangeStatus = onChangeWatchStatus,
                        onRequestRating = { ratingTargetId = it },
                        onEdit = onEditWatch,
                    )
                }
            } else if (!isSearching && state.filter == BrainFilter.DEBTS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                ) {
                    debtsItems(
                            summary = debtSummary,
                            groups = debtGroups,
                            paidDebts = state.paidDebts,
                            paidExpanded = paidDebtsExpanded,
                            onTogglePaidExpanded = { paidDebtsExpanded = !paidDebtsExpanded },
                            expandedKey = expandedDebtKey,
                            onToggleGroup = { key -> expandedDebtKey = if (expandedDebtKey == key) null else key },
                            onMarkPaid = onMarkDebtPaid,
                            onReopen = onReopenDebt,
                            onEdit = onEditDebt,
                            onSettleGroup = settleDebts,
                            onSwipePaid = swipe?.let { s ->
                                { id ->
                                    s.payDebt(id)
                                    announce(R.string.swipe_debt_paid_message)
                                }
                            },
                            onSwipeDelete = swipe?.let { s ->
                                { id ->
                                    s.deleteDebt(id)
                                    announce(R.string.swipe_debt_deleted_message)
                                }
                            },
                    )
                }
            } else if (feed.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = Space.screen),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = if (isSearching) OrganizerIcons.Search else OrganizerIcons.Note,
                        message = stringResource(
                            if (isSearching) R.string.brain_search_empty else R.string.brain_feed_empty,
                        ),
                    )
                }
            } else {
                // Tudo, Notas, Links e a busca dividem esta lista: a chave faz cada um começar no topo,
                // sem apagar a posição de rolagem quando a tela é restaurada com o mesmo filtro.
                key(state.filter, isSearching) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 84.dp),
                    ) {
                        feed.forEach { (day, items) ->
                            item(key = "hdr_${day.toEpochDay()}") {
                                Text(
                                    text = formatBrainDayHeader(day, state.today),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(top = Space.l, bottom = Space.xs)
                                        .semantics { heading() },
                                )
                            }
                            itemsIndexed(
                                items = items,
                                key = { _, item -> brainItemKey(item) },
                            ) { idx, item ->
                                BrainItemRow(
                                    item = item,
                                    onOpenNote = onOpenNote,
                                    onOpenLink = onOpenLink,
                                    onEditLink = onEditLink,
                                    onToggleLinkStatus = onToggleLinkStatus,
                                    onEditTask = onEditTask,
                                    showLinkStatusAction = !isSearching && state.filter == BrainFilter.LINKS,
                                )
                                if (idx < items.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        WatchRatingDialog(
            targetId = ratingTargetId,
            onRate = onRateWatch,
            onDismiss = { ratingTargetId = null },
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = Space.l, end = Space.l, bottom = 84.dp),
        )

        QuickAddFab(
            onClick = onQuickAdd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = Space.l),
        )
    }
}

/** Ações dos gestos de deslizar; cada uma entra na fila de Desfazer do ViewModel. */
class SwipeActions(
    val completeTask: (Long) -> Unit,
    val deleteTask: (Long) -> Unit,
    val doneReminder: (id: Long, dueEpochDay: Long) -> Unit,
    val deleteReminder: (Long) -> Unit,
    val payDebt: (Long) -> Unit,
    val deleteDebt: (Long) -> Unit,
    val undo: () -> Unit,
)

/**
 * Tira dos acertos os itens que aguardam o Desfazer e refaz os saldos, para os cartões e as pessoas
 * já refletirem o gesto. Pessoas que ficam sem itens saem da lista.
 */
internal fun withoutHiddenDebts(
    summary: DebtSummary,
    groups: List<PersonDebts>,
    hidden: Set<String>,
): Pair<DebtSummary, List<PersonDebts>> {
    if (hidden.isEmpty()) return summary to groups
    if (groups.none { group -> group.items.any { debtKey(it.id) in hidden } }) return summary to groups
    val visible = groups.mapNotNull { group ->
        val items = group.items.filter { debtKey(it.id) !in hidden }
        if (items.isEmpty()) {
            null
        } else {
            group.copy(
                items = items,
                netCents = items.sumOf { if (it.direction == DebtDirection.OWED_TO_ME) it.amountCents else -it.amountCents },
            )
        }
    }
    // Como no repositório, os totais somam o saldo líquido de cada pessoa, não os itens soltos.
    val toReceive = visible.filter { it.netCents > 0 }.sumOf { it.netCents }
    val toPay = visible.filter { it.netCents < 0 }.sumOf { -it.netCents }
    // byPerson não é exibido em nenhuma tela; fica como veio.
    return summary.copy(toReceiveCents = toReceive, toPayCents = toPay) to visible
}

@Composable
private fun LinkStatusSubfilter(
    selected: LinkFilter,
    onSelect: (LinkFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        SegmentedControl(
            options = LinkFilter.entries,
            selected = selected,
            label = { it.label },
            onSelect = onSelect,
        )
    }
}

/** Campo de busca de no mínimo 48 dp: ícone de lupa à esquerda, fundo `surface` e raio `shapes.medium`. */
@Composable
private fun BrainSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    contentDescription: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surface)
            .border(1.dp, colors.outline, MaterialTheme.shapes.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = OrganizerIcons.Search,
            contentDescription = null,
            tint = colors.soft,
            modifier = Modifier
                .padding(horizontal = Space.m)
                .size(24.dp)
                .testTag("brain_search_icon"),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            modifier = Modifier
                .weight(1f)
                .semantics { this.contentDescription = contentDescription },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.brain_search_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.soft,
                        )
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            OrganizerIconButton(
                icon = OrganizerIcons.Close,
                contentDescription = clearContentDescription,
                onClick = { onQueryChange("") },
            )
        }
    }
}

/** Chip em pílula, com 48 dp de área de toque. */
@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
    stateDescription: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.organizerColors
    // A indicação de toque vai no Row recortado (a pílula), não na caixa retangular de 48 dp:
    // desenhada na caixa, ela aparecia como um retângulo cinza atrás do chip.
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = role,
                onClick = onClick,
            )
            .then(
                if (stateDescription != null) {
                    Modifier.semantics { this.stateDescription = stateDescription }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(MaterialTheme.shapes.large)
                .background(if (selected) colors.action else Color.Transparent)
                .border(1.5.dp, if (selected) colors.action else colors.outline, MaterialTheme.shapes.large)
                .indication(interactionSource, ripple())
                .padding(horizontal = Space.m, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                ),
                color = if (selected) colors.onAction else colors.ink,
            )
            trailing?.invoke()
        }
    }
}

/** Chip "Mais": abre um menu com os filtros que não cabem na linha. */
@Composable
private fun MoreFilterPill(
    current: BrainFilter?,
    selected: Boolean,
    onSelect: (BrainFilter) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val moreLabel = stringResource(R.string.brain_filter_more)
    Box {
        FilterPill(
            label = current?.label ?: moreLabel,
            selected = selected,
            onClick = { expanded = true },
            // Abre um menu, não escolhe uma opção do grupo: anuncia o filtro ativo ou "Mais filtros".
            role = Role.DropdownList,
            stateDescription = current?.label ?: stringResource(R.string.brain_filter_more_state),
            trailing = {
                Icon(
                    imageVector = OrganizerIcons.ExpandMore,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.organizerColors.onAction else MaterialTheme.organizerColors.soft,
                    modifier = Modifier.size(16.dp),
                )
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BrainFilter.overflow.forEach { filter ->
                DropdownMenuItem(
                    text = { Text(filter.label) },
                    onClick = {
                        expanded = false
                        onSelect(filter)
                    },
                )
            }
        }
    }
}

@Composable
private fun formatBrainDayHeader(day: LocalDate, today: LocalDate): String = when (day) {
    LocalDate.MIN -> stringResource(R.string.tasks_section_pending)
    LIST_SEARCH_DAY -> stringResource(R.string.brain_search_lists_header)
    today -> stringResource(R.string.today_title)
    today.minusDays(1) -> stringResource(R.string.brain_day_yesterday)
    else -> formatLongDate(day)
}

private fun brainItemKey(item: BrainItem): String = when (item) {
    is BrainItem.NoteItem -> "note_${item.note.id}"
    is BrainItem.LinkItem -> "link_${item.link.id}"
    is BrainItem.TaskDone -> "task_${item.task.id}"
    is BrainItem.ReminderItem -> "rem_${item.id}"
    is BrainItem.DateItem -> "date_${item.id}"
    is BrainItem.ListItem -> "list_${item.id}"
    is BrainItem.WatchItem -> "watch_${item.item.id}"
    is BrainItem.DebtItem -> "debt_${item.debt.id}"
}
