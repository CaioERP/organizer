package com.personalorganizer.feature.today

import androidx.compose.runtime.saveable.rememberSaveable
import com.personalorganizer.ui.common.ScreenTitle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.DueReminder
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayCount
import com.personalorganizer.data.repo.OnThisDayKind
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.domain.reminders.DateCountdown
import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.feature.brain.BrainItemRow
import com.personalorganizer.feature.brain.QuickAddFab
import com.personalorganizer.feature.brain.QuickCaptureSheet
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.openUrlExternally
import com.personalorganizer.feature.brain.tasks.TaskEditorSheet
import com.personalorganizer.feature.brain.watch.WatchEditorSheet
import com.personalorganizer.feature.checkin.questions.MoodFace
import com.personalorganizer.feature.training.ActiveWorkoutCard
import com.personalorganizer.feature.update.UpdateAvailableBanner
import com.personalorganizer.feature.update.UpdateSheet
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.common.StreakCountText
import com.personalorganizer.ui.common.alignCheckboxToMargin
import com.personalorganizer.ui.common.rememberUndoAnnouncer
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.isDarkTheme
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.overdueBadgeBackground
import com.personalorganizer.ui.theme.overdueBadgeText
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt
import com.personalorganizer.domain.insights.WeekSummary
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

@Composable
fun TodayScreen(
    container: AppContainer,
    onOpenCheckIn: (LocalDate) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenDay: (LocalDate) -> Unit = {},
    onNewNote: () -> Unit = {},
    onNewLink: () -> Unit = {},
    onOpenNote: (Long) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    onNewReminder: () -> Unit = {},
    onNewDate: () -> Unit = {},
    onOpenList: (Long) -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenWorkoutSession: (Long) -> Unit = {},
) {
    val vm: TodayViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TodayViewModel(
                    logicalDay = container.logicalDay,
                    checkIns = container.checkIns,
                    streaks = container.streaks,
                    onThisDay = container.onThisDay,
                    notes = container.notes,
                    links = container.links,
                    tasks = container.tasks,
                    brainReminders = container.brainReminders,
                    lists = container.lists,
                    watchItems = container.watchItems,
                    debts = container.debts,
                    reminderChanges = container.reminderChanges,
                    dayOverview = container.dayOverview,
                    sessions = container.sessions,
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
    val settings by container.settings.settings.collectAsState(initial = null)
    val availableUpdate by container.updates.available.collectAsState()
    var showUpdateSheet by rememberSaveable { mutableStateOf(false) }
    // Depois da morte do processo a atualização ainda não foi checada: sem ela a folha não pode ficar armada,
    // senão abriria sozinha quando a checagem terminar.
    LaunchedEffect(availableUpdate == null) {
        if (availableUpdate == null) showUpdateSheet = false
    }
    val allTags by container.tags.observeAll().collectAsState(initial = emptyList())
    val openDebts by container.debts.observeOpen().collectAsState(initial = emptyList())
    var showQuickCapture by rememberSaveable { mutableStateOf(false) }
    var showTaskSheet by rememberSaveable { mutableStateOf(false) }
    var showListDialog by rememberSaveable { mutableStateOf(false) }
    var showWatchSheet by rememberSaveable { mutableStateOf(false) }
    var showDebtSheet by rememberSaveable { mutableStateOf(false) }

    TodayContent(
        state = state,
        availableUpdateVersion = availableUpdate?.version,
        onSeeUpdateNotes = { showUpdateSheet = true },
        onOpenCheckIn = onOpenCheckIn,
        onOpenCategories = onOpenCategories,
        userName = settings?.userName,
        onOpenDay = onOpenDay,
        onSetPaused = vm::setPaused,
        onQuickAdd = { showQuickCapture = true },
        onOpenNote = onOpenNote,
        onOpenLink = { link -> openUrlExternally(container.appContext, link.url) },
        onEditLink = onEditLink,
        onMarkReminderDone = { id, due -> vm.markReminderDoneWithUndo(id, due, undoWindow()) },
        onUndoReminder = { vm.undoPending() },
        onOpenProgress = onOpenProgress,
        onOpenSettings = onOpenSettings,
        nowMillis = container.logicalDay::nowMillis,
        onOpenWorkoutSession = onOpenWorkoutSession,
    )

    if (showQuickCapture) {
        QuickCaptureSheet(
            onDismiss = { showQuickCapture = false },
            onNewNote = onNewNote,
            onNewLink = onNewLink,
            onNewTask = { showTaskSheet = true },
            onNewReminder = onNewReminder,
            onNewDate = onNewDate,
            onNewList = { showListDialog = true },
            onNewWatch = { showWatchSheet = true },
            onNewDebt = { showDebtSheet = true },
        )
    }

    if (showTaskSheet) {
        TaskEditorSheet(
            editingTask = null,
            availableTags = allTags.map { it.name },
            onDismiss = { showTaskSheet = false },
            onSave = { id, title, note, important, tags ->
                showTaskSheet = false
                vm.saveTask(id, title, note, important, tags)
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
            editingItem = null,
            initialTags = emptyList(),
            availableTags = allTags.map { it.name },
            onDismiss = { showWatchSheet = false },
            onSave = { id, title, kind, note, tags ->
                showWatchSheet = false
                vm.saveWatchItem(id, title, kind, note, tags)
            },
        )
    }

    if (showDebtSheet) {
        DebtEditorSheet(
            editingDebt = null,
            knownPeople = openDebts.map { it.person },
            today = state.today,
            onDismiss = { showDebtSheet = false },
            onSave = { id, direction, person, cents, desc, day ->
                showDebtSheet = false
                vm.saveDebt(id, direction, person, cents, desc, day)
            },
        )
    }

    val targetUpdate = availableUpdate
    if (showUpdateSheet && targetUpdate != null) {
        UpdateSheet(
            release = targetUpdate,
            container = container,
            onDismiss = { showUpdateSheet = false },
        )
    }
}

@Composable
fun TodayContent(
    state: TodayUiState,
    onOpenCheckIn: (LocalDate) -> Unit,
    onOpenCategories: () -> Unit,
    onSetPaused: (Boolean) -> Unit,
    userName: String? = null,
    onOpenDay: (LocalDate) -> Unit = {},
    onQuickAdd: (() -> Unit)? = null,
    onOpenNote: (Long) -> Unit = {},
    onOpenLink: (Link) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    onMarkReminderDone: (id: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    availableUpdateVersion: String? = null,
    onSeeUpdateNotes: () -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onUndoReminder: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    nowMillis: () -> Long = System::currentTimeMillis,
    onOpenWorkoutSession: (Long) -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val undoAnnouncer = rememberUndoAnnouncer(snackbarHostState)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 88.dp),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatLongDate(state.today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ScreenTitle(
                    text = if (userName != null) {
                        stringResource(R.string.today_greeting, userName)
                    } else {
                        stringResource(R.string.today_title)
                    },
                    style = MaterialTheme.typography.displayMedium,
                )
            }
            // O ícone de 24 dp dentro do botão de 48 dp tem 12 dp de respiro; o offset alinha o desenho à margem de 20 dp.
            OrganizerIconButton(
                icon = OrganizerIcons.Settings,
                contentDescription = stringResource(R.string.tab_settings),
                onClick = onOpenSettings,
                modifier = Modifier.offset(x = 12.dp),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (availableUpdateVersion != null) {
            UpdateAvailableBanner(
                version = availableUpdateVersion,
                onSeeNotes = onSeeUpdateNotes,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        state.activeWorkout?.let { active ->
            ActiveWorkoutCard(
                workout = active,
                nowMillis = nowMillis,
                filledButton = false,
                onContinue = { onOpenWorkoutSession(active.id) },
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (state.day.categories.isEmpty()) {
            NoCategoriesCard(onChooseCategories = onOpenCategories)
        } else if (state.day.paused) {
            PausedCard(onUnpause = { onSetPaused(false) })
        } else if (state.day.completed) {
            CompletedCheckInCard(
                answeredCount = state.day.answeredCount,
                totalCount = state.day.categories.size,
                onEdit = { onOpenCheckIn(state.today) },
                onMarkPaused = { onSetPaused(true) },
            )
        } else {
            PendingCheckInCard(
                answeredCount = state.day.answeredCount,
                totalCount = state.day.categories.size,
                onStart = { onOpenCheckIn(state.today) },
                onMarkPaused = { onSetPaused(true) },
            )
        }

        if (state.missedDays.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Space.m))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                state.missedDays.forEach { missedDay ->
                    MissedDayCard(
                        day = missedDay,
                        onFill = { onOpenCheckIn(missedDay) },
                    )
                }
            }
        }

        if (state.dueReminders.isNotEmpty() || state.upcomingDates.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Space.xxl))
            ForTodaySection(
                dueReminders = state.dueReminders,
                upcomingDates = state.upcomingDates,
                onMarkReminderDone = { id, dueEpochDay ->
                    onMarkReminderDone(id, dueEpochDay)
                    undoAnnouncer.announce(R.string.swipe_reminder_done_message, onUndoReminder)
                },
            )
        }

        val week = state.week
        if (week != null) {
            Spacer(modifier = Modifier.height(Space.xxl))
            WeekSummarySection(week = week)
        }

        if (state.streaks.checkIn.current > 0) {
            Spacer(modifier = Modifier.height(Space.l))
            StreakRow(
                days = state.streaks.checkIn.current,
                dayKey = state.today.toEpochDay(),
                onClick = onOpenProgress,
            )
        }

        val memory = state.onThisDay
        if (memory != null) {
            Spacer(modifier = Modifier.height(Space.l))
            OnThisDayCard(
                onThisDay = memory,
                todayYear = state.today.year,
                onClick = { onOpenDay(memory.day) },
            )
        }

        if (state.savedToday.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Space.xxl))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                SectionTitle(text = stringResource(R.string.today_saved_today))
                Text(
                    text = state.savedToday.size.toString(),
                    style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.xs),
                )
            }
            state.savedToday.forEachIndexed { idx, item ->
                BrainItemRow(
                    item = item,
                    onOpenNote = onOpenNote,
                    onOpenLink = onOpenLink,
                    onEditLink = onEditLink,
                )
                if (idx < state.savedToday.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = Space.l, end = Space.l, bottom = 84.dp),
        )

        if (onQuickAdd != null) {
            QuickAddFab(
                onClick = onQuickAdd,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = Space.l),
            )
        }
    }
}

@Composable
private fun WeekSummarySection(week: WeekSummary) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.today_week_title))
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            val mood = week.moodAverage
            if (mood != null) {
                val labels = listOf(
                    R.string.days_legend_terrible,
                    R.string.days_legend_bad,
                    R.string.days_legend_normal,
                    R.string.days_legend_good,
                    R.string.days_legend_great,
                )
                val label = stringResource(labels[mood.roundToInt().coerceIn(1, 5) - 1])
                Text(
                    text = stringResource(R.string.today_week_mood, label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.days_summary_habits, week.habitsDone, week.habitsTotal),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val best = week.bestDay
            if (best != null) {
                Text(
                    text = stringResource(R.string.today_week_best_day, weekdayPtBr(best.dayOfWeek)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun ForTodaySection(
    dueReminders: List<DueReminder>,
    upcomingDates: List<UpcomingDate>,
    onMarkReminderDone: (id: Long, dueEpochDay: Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.today_for_today))
        dueReminders.forEach { rem ->
            // A linha inteira é o alvo de toque (checkbox com o texto), não só a caixinha.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .alignCheckboxToMargin()
                    .toggleable(
                        value = false,
                        role = Role.Checkbox,
                        onValueChange = { if (it) onMarkReminderDone(rem.id, rem.due.toEpochDay()) },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Sem onCheckedChange o Checkbox perde a área de 48 dp; o Box mantém o recuo de alignCheckboxToMargin.
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Checkbox(
                        checked = false,
                        onCheckedChange = null,
                        modifier = Modifier.testTag("reminder_checkbox"),
                    )
                }
                Text(
                    text = rem.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Space.s),
                )
                if (rem.overdueDays > 0) {
                    Text(
                        text = stringResource(R.string.reminder_overdue_days, rem.overdueDays),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.organizerColors.overdueBadgeText,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.organizerColors.overdueBadgeBackground)
                            .padding(horizontal = Space.s, vertical = Space.xs),
                    )
                }
            }
        }
        upcomingDates.forEach { date ->
            val countdownText = when (val c = ImportantDates.countdown(date.daysUntil)) {
                DateCountdown.Today -> stringResource(R.string.date_countdown_today)
                DateCountdown.Tomorrow -> stringResource(R.string.date_countdown_tomorrow)
                is DateCountdown.InDays -> pluralStringResource(R.plurals.date_countdown_in_days, c.days, c.days)
            }
            val parts = buildList {
                add("${date.title} $countdownText")
                date.age?.let { add(pluralStringResource(R.plurals.date_turns_years, it, it)) }
            }
            Text(
                text = parts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = if (date.daysUntil == 0) MaterialTheme.organizerColors.alert else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
private fun NoCategoriesCard(onChooseCategories: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Text(
                text = stringResource(R.string.today_no_categories),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onChooseCategories,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.today_choose_categories),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun PausedCard(onUnpause: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Text(
                text = stringResource(R.string.today_paused_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onUnpause,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text(
                    text = stringResource(R.string.today_unpause),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun PendingCheckInCard(
    answeredCount: Int,
    totalCount: Int,
    onStart: () -> Unit,
    onMarkPaused: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val menuCd = stringResource(R.string.today_menu_cd)
    val colors = MaterialTheme.organizerColors
    val dark = MaterialTheme.isDarkTheme
    // Único bloco cheio da tela. Claro: tinta de ação com texto claro. Escuro: surfaceHigh,
    // para não virar uma placa clara; o botão cheio carrega a cor de ação.
    val container = if (dark) colors.surfaceHigh else colors.action
    val content = if (dark) colors.ink else colors.onAction
    val barFill = if (dark) colors.action else colors.onAction
    val buttonContainer = if (dark) colors.action else colors.onAction
    val buttonContent = if (dark) colors.onAction else colors.action

    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_checkin_card"),
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.today_checkin_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = content,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    Text(
                        text = stringResource(R.string.step_of, answeredCount, totalCount),
                        style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
                        color = content.copy(alpha = 0.8f),
                    )
                    Box {
                        OrganizerIconButton(
                            icon = OrganizerIcons.More,
                            contentDescription = menuCd,
                            onClick = { menuExpanded = true },
                            tint = content.copy(alpha = 0.8f),
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.today_mark_pause)) },
                                onClick = {
                                    menuExpanded = false
                                    onMarkPaused()
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Space.s))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                repeat(totalCount) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(Space.xs + Space.xs / 2)
                            .clip(MaterialTheme.shapes.small)
                            .background(if (i < answeredCount) barFill else content.copy(alpha = 0.18f)),
                    )
                }
            }

            Spacer(modifier = Modifier.height(Space.l))

            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonContainer,
                    contentColor = buttonContent,
                ),
            ) {
                Text(
                    text = if (answeredCount > 0) {
                        stringResource(R.string.today_continue)
                    } else {
                        stringResource(R.string.today_fill_now)
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun CompletedCheckInCard(
    answeredCount: Int,
    totalCount: Int,
    onEdit: () -> Unit,
    onMarkPaused: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val menuCd = stringResource(R.string.today_menu_cd)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.today_checkin_done),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.step_of, answeredCount, totalCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box {
                        OrganizerIconButton(
                            icon = OrganizerIcons.More,
                            contentDescription = menuCd,
                            onClick = { menuExpanded = true },
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.today_mark_pause)) },
                                onClick = {
                                    menuExpanded = false
                                    onMarkPaused()
                                },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text(
                    text = stringResource(R.string.today_edit),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun MissedDayCard(
    day: LocalDate,
    onFill: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.l, vertical = Space.s),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.today_missed_day, formatWeekdayDate(day)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onFill) {
                Text(
                    text = stringResource(R.string.today_missed_fill),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Linha tocável de 56 dp com a sequência de check-in; leva a Progresso. */
@Composable
private fun StreakRow(
    days: Int,
    dayKey: Long,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("streak_row")
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.organizerColors.highlight),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OrganizerIcons.Flame,
                contentDescription = null,
                tint = contentColorOn(MaterialTheme.organizerColors.highlight),
                modifier = Modifier.size(20.dp),
            )
        }
        StreakCountText(
            days = days,
            dayKey = dayKey,
            style = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = OrganizerIcons.Next,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun OnThisDayCard(
    onThisDay: OnThisDay,
    todayYear: Int,
    onClick: () -> Unit,
) {
    val heading = when (onThisDay.kind) {
        OnThisDayKind.ONE_YEAR -> stringResource(R.string.today_on_this_day_one_year)
        OnThisDayKind.ONE_MONTH -> stringResource(R.string.today_on_this_day_one_month)
    }
    val countsLine = formatExtraCounts(onThisDay.extraCounts)

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(Space.l)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = formatLongDate(onThisDay.day, includeYear = onThisDay.day.year != todayYear),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onThisDay.moodLevel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        MoodFace(level = onThisDay.moodLevel, size = 24.dp)
                        val label = onThisDay.moodLabel
                        if (!label.isNullOrBlank()) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }

            if (!onThisDay.summary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = onThisDay.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            if (countsLine.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = countsLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun formatExtraCounts(counts: List<OnThisDayCount>): String =
    counts
        .filter { it.count > 0 }
        .joinToString(" · ") { item ->
            val label = if (item.count == 1) item.singular else item.plural
            "${item.count} $label"
        }
