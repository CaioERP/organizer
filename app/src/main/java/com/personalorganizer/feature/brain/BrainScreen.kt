package com.personalorganizer.feature.brain

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.style.TextAlign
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
import com.personalorganizer.feature.brain.debts.DebtsScreen
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.lists.ListsOverview
import com.personalorganizer.feature.brain.reminders.RemindersList
import com.personalorganizer.feature.brain.reminders.RemindersSubTab
import com.personalorganizer.feature.brain.tasks.TaskEditorSheet
import com.personalorganizer.feature.brain.tasks.TasksList
import com.personalorganizer.feature.brain.watch.WatchEditorSheet
import com.personalorganizer.feature.brain.watch.WatchList
import com.personalorganizer.feature.today.formatLongDate
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space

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
                ) as T
            }
        },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshToday()
    }
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showQuickCapture by remember { mutableStateOf(false) }
    var showTaskSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var showListDialog by remember { mutableStateOf(false) }
    var showWatchSheet by remember { mutableStateOf(false) }
    var editingWatch by remember { mutableStateOf<WatchItemEntity?>(null) }
    var editingWatchTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var showDebtSheet by remember { mutableStateOf(false) }
    var editingDebt by remember { mutableStateOf<DebtEntity?>(null) }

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
            editingTask = task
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
            scope.launch {
                editingWatchTags = container.watchItems.tagsFor(item.id)
                editingWatch = item
                showWatchSheet = true
            }
        },
        onMarkDebtPaid = vm::markDebtPaid,
        onReopenDebt = vm::reopenDebt,
        onEditDebt = { debt ->
            editingDebt = debt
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
                editingTask = null
                showTaskSheet = true
            },
            onNewReminder = onNewReminder,
            onNewDate = onNewDate,
            onNewList = { showListDialog = true },
            onNewWatch = {
                editingWatch = null
                editingWatchTags = emptyList()
                showWatchSheet = true
            },
            onNewDebt = {
                editingDebt = null
                showDebtSheet = true
            },
        )
    }

    if (showTaskSheet) {
        TaskEditorSheet(
            editingTask = editingTask,
            availableTags = state.availableTags,
            onDismiss = {
                showTaskSheet = false
                editingTask = null
            },
            onSave = { id, title, note, important, tags ->
                vm.saveTask(id, title, note, important, tags)
                showTaskSheet = false
                editingTask = null
            },
            onDelete = { id ->
                vm.deleteTask(id)
                showTaskSheet = false
                editingTask = null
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

    if (showWatchSheet) {
        WatchEditorSheet(
            editingItem = editingWatch,
            initialTags = editingWatchTags,
            availableTags = state.availableTags,
            onDismiss = {
                showWatchSheet = false
                editingWatch = null
            },
            onSave = { id, title, kind, note, tags ->
                vm.saveWatchItem(id, title, kind, note, tags)
                showWatchSheet = false
                editingWatch = null
            },
            onDelete = { id ->
                vm.deleteWatchItem(id)
                showWatchSheet = false
                editingWatch = null
            },
        )
    }

    if (showDebtSheet) {
        DebtEditorSheet(
            editingDebt = editingDebt,
            knownPeople = (state.openDebts + state.paidDebts).map { it.person },
            today = state.today,
            onDismiss = {
                showDebtSheet = false
                editingDebt = null
            },
            onSave = { id, direction, person, cents, desc, day ->
                vm.saveDebt(id, direction, person, cents, desc, day)
                showDebtSheet = false
                editingDebt = null
            },
            onDelete = { id ->
                vm.deleteDebt(id)
                showDebtSheet = false
                editingDebt = null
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
    onMarkReminderDone: (Long) -> Unit = {},
    onSkipReminder: (Long) -> Unit = {},
    onEditReminder: (Long) -> Unit = {},
    onEditDate: (Long) -> Unit = {},
    onOpenList: (Long) -> Unit = {},
    onChangeWatchStatus: (WatchItemEntity, WatchStatus) -> Unit = { _, _ -> },
    onRateWatch: (Long, Int?) -> Unit = { _, _ -> },
    onEditWatch: (WatchItemEntity) -> Unit = {},
    onMarkDebtPaid: (Long) -> Unit = {},
    onReopenDebt: (Long) -> Unit = {},
    onEditDebt: (DebtEntity) -> Unit = {},
) {
    val clearSearchCd = stringResource(R.string.brain_search_clear_cd)
    val isSearching = state.query.isNotBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.brain_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.brain_search_placeholder)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                trailingIcon = if (isSearching) {
                    {
                        Text(
                            text = "✕",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .semantics { contentDescription = clearSearchCd }
                                .clickable { onQueryChange("") }
                                .padding(8.dp),
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BrainFilter.entries.forEach { filter ->
                    val selected = !isSearching && state.filter == filter
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = BorderStroke(
                            1.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.large)
                            .clickable { onSelectFilter(filter) },
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s),
                        )
                    }
                }
            }

            if (!isSearching && state.filter == BrainFilter.LINKS) {
                Spacer(modifier = Modifier.height(10.dp))
                LinkStatusSubfilter(
                    selected = state.linkFilter,
                    onSelect = onSelectLinkFilter,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (!isSearching && state.filter == BrainFilter.TASKS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item {
                        TasksList(
                            pending = state.pendingTasks,
                            completed = state.completedTasks,
                            onToggleComplete = onToggleTaskComplete,
                            onEdit = onEditTask,
                        )
                    }
                }
            } else if (!isSearching && state.filter == BrainFilter.REMINDERS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item {
                        RemindersList(
                            today = state.today,
                            reminders = state.reminders,
                            dates = state.dates,
                            subTab = state.remindersSubTab,
                            onSelectSubTab = onSelectRemindersSubTab,
                            onMarkDone = onMarkReminderDone,
                            onSkip = onSkipReminder,
                            onEditReminder = onEditReminder,
                            onEditDate = onEditDate,
                        )
                    }
                }
            } else if (!isSearching && state.filter == BrainFilter.LISTS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item {
                        ListsOverview(
                            lists = state.lists,
                            onOpenList = onOpenList,
                        )
                    }
                }
            } else if (!isSearching && state.filter == BrainFilter.WATCH) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item {
                        WatchList(
                            items = state.watchItems,
                            selectedStatus = state.watchStatusFilter,
                            selectedKind = state.watchKindFilter,
                            onSelectStatus = onSelectWatchStatus,
                            onSelectKind = onSelectWatchKind,
                            onChangeStatus = onChangeWatchStatus,
                            onRate = onRateWatch,
                            onEdit = onEditWatch,
                        )
                    }
                }
            } else if (!isSearching && state.filter == BrainFilter.DEBTS) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item {
                        DebtsScreen(
                            summary = state.debtSummary,
                            openDebts = state.openDebts,
                            paidDebts = state.paidDebts,
                            onMarkPaid = onMarkDebtPaid,
                            onReopen = onReopenDebt,
                            onEdit = onEditDebt,
                        )
                    }
                }
            } else if (state.feed.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            if (isSearching) R.string.brain_search_empty else R.string.brain_feed_empty,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    state.feed.forEach { (day, items) ->
                        item(key = "hdr_${day.toEpochDay()}") {
                            Text(
                                text = formatBrainDayHeader(day, state.today),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = Space.l, bottom = Space.xs),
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
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
        }

        QuickAddFab(
            onClick = onQuickAdd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = Space.l),
        )
    }
}

@Composable
private fun LinkStatusSubfilter(
    selected: LinkFilter,
    onSelect: (LinkFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
    ) {
        LinkFilter.entries.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (isSelected) MaterialTheme.colorScheme.background else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(vertical = Space.s),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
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
