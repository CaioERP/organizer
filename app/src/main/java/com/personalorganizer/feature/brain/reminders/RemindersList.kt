package com.personalorganizer.feature.brain.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.SegmentedControl
import com.personalorganizer.ui.common.SwipeRow
import com.personalorganizer.ui.common.alignCheckboxToMargin
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.domain.reminders.DateCountdown
import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.ui.theme.numericText
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.overdueBadgeBackground
import com.personalorganizer.ui.theme.overdueBadgeText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.theme.Space

enum class RemindersSubTab { REMINDERS, DATES }

private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM", Locale.forLanguageTag("pt-BR"))

/** Lembretes e datas importantes como itens preguiçosos, com chave por tipo de linha. */
fun LazyListScope.remindersItems(
    today: LocalDate,
    reminders: List<ReminderEntity>,
    dates: List<UpcomingDate>,
    subTab: RemindersSubTab,
    onSelectSubTab: (RemindersSubTab) -> Unit,
    onMarkDone: (id: Long, dueEpochDay: Long) -> Unit,
    onSkip: (id: Long, dueEpochDay: Long) -> Unit,
    onEditReminder: (Long) -> Unit,
    onEditDate: (Long) -> Unit,
    onSwipeDone: ((id: Long, dueEpochDay: Long) -> Unit)? = null,
    onSwipeDelete: ((Long) -> Unit)? = null,
) {
    item(key = "reminders_subtabs", contentType = "subtabs") {
        val remindersLabel = stringResource(R.string.reminders_subtab_reminders)
        val datesLabel = stringResource(R.string.reminders_subtab_dates)
        SegmentedControl(
            options = RemindersSubTab.entries,
            selected = subTab,
            label = { if (it == RemindersSubTab.REMINDERS) remindersLabel else datesLabel },
            onSelect = onSelectSubTab,
            modifier = Modifier.padding(vertical = Space.s),
        )
    }

    when (subTab) {
        RemindersSubTab.REMINDERS -> {
            val active = reminders.filter { it.nextDueEpochDay != null }
                .sortedWith(
                    compareBy<ReminderEntity> { it.nextDueEpochDay ?: Long.MAX_VALUE }
                        .thenBy { it.minuteOfDay ?: Int.MAX_VALUE },
                )
            if (active.isEmpty()) {
                item(key = "reminders_empty", contentType = "empty") {
                    EmptyState(
                        icon = OrganizerIcons.Reminder,
                        message = stringResource(R.string.reminders_empty),
                    )
                }
            } else {
                itemsIndexed(
                    items = active,
                    key = { _, reminder -> "reminder_${reminder.id}" },
                    contentType = { _, _ -> "reminder" },
                ) { idx, reminder ->
                    Column {
                        // A ocorrência que está na tela: é ela que Feito/Pular/deslizar valem.
                        val dueEpochDay = checkNotNull(reminder.nextDueEpochDay)
                        val row = @Composable {
                            ReminderRow(
                                today = today,
                                reminder = reminder,
                                onMarkDone = { onMarkDone(reminder.id, dueEpochDay) },
                                onSkip = { onSkip(reminder.id, dueEpochDay) },
                                onClick = { onEditReminder(reminder.id) },
                            )
                        }
                        if (onSwipeDone == null && onSwipeDelete == null) {
                            row()
                        } else {
                            SwipeRow(
                                onSwipeRight = onSwipeDone?.let { done -> { done(reminder.id, dueEpochDay) } },
                                onSwipeLeft = onSwipeDelete?.let { delete -> { delete(reminder.id) } },
                                rightLabel = stringResource(R.string.swipe_reminder_done),
                                leftLabel = stringResource(R.string.swipe_reminder_delete),
                            ) { row() }
                        }
                        if (idx < active.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
        RemindersSubTab.DATES -> {
            if (dates.isEmpty()) {
                item(key = "dates_empty", contentType = "empty") {
                    EmptyState(
                        icon = OrganizerIcons.Date,
                        message = stringResource(R.string.dates_empty),
                    )
                }
            } else {
                itemsIndexed(
                    items = dates,
                    key = { _, date -> "date_${date.id}" },
                    contentType = { _, _ -> "date" },
                ) { idx, date ->
                    Column {
                        ImportantDateRow(
                            date = date,
                            onClick = { onEditDate(date.id) },
                        )
                        if (idx < dates.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(
    today: LocalDate,
    reminder: ReminderEntity,
    onMarkDone: () -> Unit,
    onSkip: () -> Unit,
    onClick: () -> Unit,
) {
    val dueEpoch = reminder.nextDueEpochDay ?: return
    val dueDate = LocalDate.ofEpochDay(dueEpoch)
    val overdueDays = ChronoUnit.DAYS.between(dueDate, today).toInt().coerceAtLeast(0)
    var menuExpanded by remember { mutableStateOf(false) }
    val confirmHaptic = rememberConfirmHaptic()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(
            checked = false,
            onCheckedChange = {
                if (it) {
                    confirmHaptic()
                    onMarkDone()
                }
            },
            modifier = Modifier.alignCheckboxToMargin(),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Text(
                    text = reminder.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (overdueDays > 0) {
                    Text(
                        text = stringResource(R.string.reminder_overdue_days, overdueDays),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.organizerColors.overdueBadgeText,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.organizerColors.overdueBadgeBackground)
                            .padding(horizontal = Space.s, vertical = 2.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text(
                    text = numericText("", formatReminderWhen(dueDate, reminder.minuteOfDay, today)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.organizerColors.soft,
                )
                if (reminder.repeat != Repeat.ONCE) {
                    Icon(
                        imageVector = OrganizerIcons.Reminder,
                        contentDescription = repeatLabel(reminder.repeat),
                        tint = MaterialTheme.organizerColors.soft,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (!reminder.note.isNullOrBlank()) {
                Text(
                    text = reminder.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            OrganizerIconButton(
                icon = OrganizerIcons.More,
                contentDescription = stringResource(R.string.action_more),
                onClick = { menuExpanded = true },
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reminder_skip_once)) },
                    onClick = {
                        menuExpanded = false
                        onSkip()
                    },
                )
            }
        }
    }
}

@Composable
private fun ImportantDateRow(
    date: UpcomingDate,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = date.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            val countdownText = when (val c = ImportantDates.countdown(date.daysUntil)) {
                DateCountdown.Today -> stringResource(R.string.date_countdown_today)
                DateCountdown.Tomorrow -> stringResource(R.string.date_countdown_tomorrow)
                is DateCountdown.InDays -> pluralStringResource(R.plurals.date_countdown_in_days, c.days, c.days)
            }
            val subtitleParts = buildList {
                add(date.occurrence.format(SHORT_DATE_FMT))
                add(countdownText)
                date.age?.let { add(pluralStringResource(R.plurals.date_turns_years, it, it)) }
            }
            Text(
                text = subtitleParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = if (date.daysUntil == 0) MaterialTheme.organizerColors.alert else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun repeatLabel(repeat: Repeat): String = when (repeat) {
    Repeat.ONCE -> stringResource(R.string.reminder_repeat_once)
    Repeat.DAILY -> stringResource(R.string.reminder_repeat_daily)
    Repeat.WEEKLY -> stringResource(R.string.reminder_repeat_weekly)
    Repeat.MONTHLY -> stringResource(R.string.reminder_repeat_monthly)
    Repeat.YEARLY -> stringResource(R.string.reminder_repeat_yearly)
}
