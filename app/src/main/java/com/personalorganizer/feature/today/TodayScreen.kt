package com.personalorganizer.feature.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import com.personalorganizer.data.repo.HabitStreak
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayCount
import com.personalorganizer.data.repo.OnThisDayKind
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.domain.reminders.DateCountdown
import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.feature.brain.BrainItemRow
import com.personalorganizer.feature.brain.QuickAddFab
import com.personalorganizer.feature.brain.QuickCaptureSheet
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.openUrlExternally
import com.personalorganizer.feature.brain.tasks.TaskEditorSheet
import com.personalorganizer.feature.brain.watch.WatchEditorSheet
import com.personalorganizer.feature.checkin.questions.MoodFace
import com.personalorganizer.feature.update.UpdateAvailableBanner
import com.personalorganizer.feature.update.UpdateSheet
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

private val ptBr: Locale = Locale.forLanguageTag("pt-BR")

@Composable
fun TodayScreen(
    container: AppContainer,
    onOpenCheckIn: (LocalDate) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenDay: (LocalDate) -> Unit = {},
    onNewNote: () -> Unit = {},
    onNewLink: () -> Unit = {},
    onOpenNote: (Long) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    onNewReminder: () -> Unit = {},
    onNewDate: () -> Unit = {},
    onOpenList: (Long) -> Unit = {},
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
                    reminderScheduler = container.reminders,
                ) as T
            }
        },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshToday()
    }
    val state by vm.state.collectAsState()
    val availableUpdate by container.updates.available.collectAsState()
    var showUpdateSheet by remember { mutableStateOf(false) }
    val allTags by container.tags.observeAll().collectAsState(initial = emptyList())
    val openDebts by container.debts.observeOpen().collectAsState(initial = emptyList())
    var showQuickCapture by remember { mutableStateOf(false) }
    var showTaskSheet by remember { mutableStateOf(false) }
    var showListDialog by remember { mutableStateOf(false) }
    var showWatchSheet by remember { mutableStateOf(false) }
    var showDebtSheet by remember { mutableStateOf(false) }

    TodayContent(
        state = state,
        availableUpdateVersion = availableUpdate?.version,
        onSeeUpdateNotes = { showUpdateSheet = true },
        onOpenCheckIn = onOpenCheckIn,
        onOpenCategories = onOpenCategories,
        onOpenSettings = onOpenSettings,
        onOpenDay = onOpenDay,
        onSetPaused = vm::setPaused,
        onQuickAdd = { showQuickCapture = true },
        onOpenNote = onOpenNote,
        onOpenLink = { link -> openUrlExternally(container.appContext, link.url) },
        onEditLink = onEditLink,
        onMarkReminderDone = vm::markReminderDone,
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
    onOpenSettings: () -> Unit = {},
    onOpenDay: (LocalDate) -> Unit = {},
    onQuickAdd: (() -> Unit)? = null,
    onOpenNote: (Long) -> Unit = {},
    onOpenLink: (Link) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    onMarkReminderDone: (Long) -> Unit = {},
    availableUpdateVersion: String? = null,
    onSeeUpdateNotes: () -> Unit = {},
) {
    val settingsCd = stringResource(R.string.today_settings_cd)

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
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 84.dp),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatLongDate(state.today),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "⚙",
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .semantics { contentDescription = settingsCd }
                    .clickable(onClick = onOpenSettings)
                    .padding(6.dp),
            )
        }

        Text(
            text = stringResource(R.string.today_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (availableUpdateVersion != null) {
            UpdateAvailableBanner(
                version = availableUpdateVersion,
                onSeeNotes = onSeeUpdateNotes,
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
            Spacer(modifier = Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.missedDays.forEach { missedDay ->
                    MissedDayCard(
                        day = missedDay,
                        onFill = { onOpenCheckIn(missedDay) },
                    )
                }
            }
        }

        if (state.dueReminders.isNotEmpty() || state.upcomingDates.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            ForTodaySection(
                dueReminders = state.dueReminders,
                upcomingDates = state.upcomingDates,
                onMarkReminderDone = onMarkReminderDone,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        StreakChipsRow(
            checkInCurrent = state.streaks.checkIn.current,
            habits = state.streaks.habits,
        )

        val memory = state.onThisDay
        if (memory != null) {
            Spacer(modifier = Modifier.height(14.dp))
            OnThisDayCard(
                onThisDay = memory,
                todayYear = state.today.year,
                onClick = { onOpenDay(memory.day) },
            )
        }

        if (state.savedToday.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.today_saved_today),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = state.savedToday.size.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
        }

        if (onQuickAdd != null) {
            QuickAddFab(
                onClick = onQuickAdd,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 18.dp),
            )
        }
    }
}

@Composable
private fun ForTodaySection(
    dueReminders: List<DueReminder>,
    upcomingDates: List<UpcomingDate>,
    onMarkReminderDone: (Long) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.today_for_today),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            dueReminders.forEach { rem ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(
                        checked = false,
                        onCheckedChange = { if (it) onMarkReminderDone(rem.id) },
                    )
                    Text(
                        text = rem.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (rem.overdueDays > 0) {
                        Text(
                            text = stringResource(R.string.reminder_overdue_days, rem.overdueDays),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.organizerColors.flame,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.organizerColors.flame.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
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
                    style = MaterialTheme.typography.bodySmall,
                    color = if (date.daysUntil == 0) MaterialTheme.organizerColors.flame else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun NoCategoriesCard(onChooseCategories: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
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
                    .height(44.dp),
                shape = RoundedCornerShape(13.dp),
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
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
                    .height(44.dp),
                shape = RoundedCornerShape(13.dp),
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

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.today_checkin_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.step_of, answeredCount, totalCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                    )
                    Box {
                        Text(
                            text = "⋮",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                            modifier = Modifier
                                .semantics { contentDescription = menuCd }
                                .clickable { menuExpanded = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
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

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(totalCount) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (i < answeredCount) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                            ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onPrimary,
                    contentColor = MaterialTheme.colorScheme.primary,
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
        shape = RoundedCornerShape(22.dp),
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
                        Text(
                            text = "⋮",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .semantics { contentDescription = menuCd }
                                .clickable { menuExpanded = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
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
                    .height(42.dp),
                shape = RoundedCornerShape(13.dp),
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
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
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

@Composable
private fun StreakChipsRow(
    checkInCurrent: Int,
    habits: List<HabitStreak>,
) {
    val visibleHabits = habits
        .filter { it.streak.current > 0 || it.streak.unit == StreakUnit.WEEKS }
        .sortedByDescending { it.streak.current }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StreakChip(
            text = "🔥 $checkInCurrent ${stringResource(R.string.today_streak_checkin)}",
        )
        visibleHabits.forEach { item ->
            val label = if (
                item.streak.unit == StreakUnit.WEEKS &&
                item.streak.weekDone != null &&
                item.streak.weekTarget != null
            ) {
                "${item.category.emoji} ${
                    stringResource(R.string.today_streak_week, item.streak.weekDone, item.streak.weekTarget)
                }"
            } else {
                "${item.category.emoji} ${item.streak.current} ${item.category.name.lowercase(ptBr)}"
            }
            StreakChip(text = label)
        }
    }
}

@Composable
private fun StreakChip(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
