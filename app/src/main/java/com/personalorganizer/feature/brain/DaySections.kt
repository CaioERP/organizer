package com.personalorganizer.feature.brain

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.core.text.domainOf
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.db.ReminderLogEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.theme.organizerColors
import java.io.File
import java.time.LocalDate
import com.personalorganizer.ui.theme.Space

@Composable
fun BrainDaySections(
    day: LocalDate,
    container: AppContainer,
    onOpenNote: (Long) -> Unit,
    onOpenLink: (Link) -> Unit,
    onOpenPhoto: (String) -> Unit = {},
    onAddNote: (LocalDate) -> Unit = {},
    onAddLink: (LocalDate) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    onAddReminder: (LocalDate) -> Unit = {},
) {
    val notes by remember(day) { container.notes.observeByDay(day) }.collectAsState(initial = emptyList())
    val links by remember(day) { container.links.observeByDay(day) }.collectAsState(initial = emptyList())
    val completedTasks by remember(day) { container.tasks.observeCompletedOn(day) }.collectAsState(initial = emptyList())
    val reminderLogs by remember(day) { container.brainReminders.observeLogsOn(day) }.collectAsState(initial = emptyList())
    val finishedWatch by remember(day) { container.watchItems.observeFinishedOn(day) }.collectAsState(initial = emptyList())
    val debtsOnDay by remember(day) { container.debts.observeOn(day) }.collectAsState(initial = emptyList())
    val allDates by remember(day) { container.brainReminders.observeDatesOn(day) }.collectAsState(initial = emptyList())
    val datesOnDay = remember(allDates, day) { allDates.filter { it.daysUntil == 0 } }
    var today by remember { mutableStateOf(container.logicalDay.today()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        today = container.logicalDay.today()
    }
    val isFuture = day.isAfter(today)
    val scheduledReminders by remember(day, isFuture) {
        if (isFuture) container.brainReminders.observeDueOn(day) else flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    BrainDaySectionsContent(
        day = day,
        notes = notes,
        links = links,
        completedTasks = completedTasks,
        photoFile = { fileName -> container.photoStore.file(fileName) },
        onOpenNote = onOpenNote,
        onOpenLink = onOpenLink,
        onOpenPhoto = onOpenPhoto,
        onAddNote = onAddNote,
        onAddLink = onAddLink,
        onEditLink = onEditLink,
        reminderLogs = reminderLogs,
        scheduledReminders = scheduledReminders,
        datesOnDay = datesOnDay,
        finishedWatch = finishedWatch,
        debtsOnDay = debtsOnDay,
        onAddReminder = onAddReminder,
    )
}

@Composable
fun BrainDaySectionsContent(
    day: LocalDate,
    notes: List<Note>,
    links: List<Link>,
    completedTasks: List<TaskItem>,
    photoFile: (String) -> File,
    onOpenNote: (Long) -> Unit,
    onOpenLink: (Link) -> Unit,
    onOpenPhoto: (String) -> Unit = {},
    onAddNote: (LocalDate) -> Unit = {},
    onAddLink: (LocalDate) -> Unit = {},
    onEditLink: (Long) -> Unit = {},
    reminderLogs: List<Pair<ReminderLogEntity, String>> = emptyList(),
    scheduledReminders: List<ReminderEntity> = emptyList(),
    datesOnDay: List<UpcomingDate> = emptyList(),
    finishedWatch: List<WatchItemEntity> = emptyList(),
    debtsOnDay: List<DebtEntity> = emptyList(),
    onAddReminder: (LocalDate) -> Unit = {},
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (notes.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_notes),
                count = notes.size,
            )
            notes.forEachIndexed { idx, note ->
                DayNoteRow(
                    note = note,
                    photoFile = photoFile,
                    onOpenNote = { onOpenNote(note.id) },
                    onOpenPhoto = onOpenPhoto,
                )
                if (idx < notes.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (links.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_links),
                count = links.size,
            )
            links.forEachIndexed { idx, link ->
                DayLinkRow(
                    link = link,
                    onOpen = { onOpenLink(link) },
                    onLongClick = { onEditLink(link.id) },
                )
                if (idx < links.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (completedTasks.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_tasks_completed),
                count = completedTasks.size,
            )
            completedTasks.forEachIndexed { idx, task ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "✓ ${task.title}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (idx < completedTasks.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (reminderLogs.isNotEmpty() || scheduledReminders.isNotEmpty()) {
            val totalRem = reminderLogs.size + scheduledReminders.size
            DaySectionHeader(
                title = stringResource(R.string.day_section_reminders),
                count = totalRem,
            )
            reminderLogs.forEach { (log, title) ->
                val prefix = if (log.action == ReminderAction.DONE) "✓ " else "⏭ "
                Text(
                    text = "$prefix$title",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            scheduledReminders.forEach { rem ->
                Text(
                    text = "⏰ ${rem.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (datesOnDay.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_dates),
                count = datesOnDay.size,
            )
            datesOnDay.forEach { d ->
                val suffix = d.age?.let { " (${pluralStringResource(R.plurals.date_turns_years, it, it)})" }.orEmpty()
                Text(
                    text = "★ ${d.title}$suffix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (finishedWatch.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_finished),
                count = finishedWatch.size,
            )
            finishedWatch.forEach { w ->
                Text(
                    text = stringResource(R.string.day_section_finished_item, w.title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (debtsOnDay.isNotEmpty()) {
            DaySectionHeader(
                title = stringResource(R.string.day_section_debts),
                count = debtsOnDay.size,
            )
            debtsOnDay.forEach { debt ->
                val text = if (debt.paidEpochDay == day.toEpochDay()) {
                    if (debt.direction == DebtDirection.OWED_TO_ME) {
                        stringResource(
                            R.string.day_section_debt_paid_to_me,
                            debt.person,
                            formatMoney(debt.amountCents),
                        )
                    } else {
                        stringResource(
                            R.string.day_section_debt_paid_by_me,
                            formatMoney(debt.amountCents),
                            debt.person,
                        )
                    }
                } else {
                    val desc = debt.description?.let { " ($it)" }.orEmpty()
                    "${debt.person}: ${formatMoney(debt.amountCents)}$desc"
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = Space.s),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        OutlinedButton(
            onClick = { showAddDialog = true },
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            Text(
                text = stringResource(R.string.day_section_add_to_day),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.day_section_add_to_day)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                showAddDialog = false
                                onAddNote(day)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.m),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ItemBadge(text = "N", background = MaterialTheme.organizerColors.selectedBg, foreground = MaterialTheme.organizerColors.noteBadgeText)
                            Text(
                                text = stringResource(R.string.quick_capture_note),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                showAddDialog = false
                                onAddLink(day)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.m),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ItemBadge(text = "L", background = MaterialTheme.organizerColors.waterBg, foreground = MaterialTheme.organizerColors.water)
                            Text(
                                text = stringResource(R.string.quick_capture_link),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                showAddDialog = false
                                onAddReminder(day)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.m),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ItemBadge(text = "⏰", background = MaterialTheme.organizerColors.selectedBg, foreground = MaterialTheme.organizerColors.alert)
                            Text(
                                text = stringResource(R.string.quick_capture_reminder),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun DaySectionHeader(
    title: String,
    count: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayNoteRow(
    note: Note,
    photoFile: (String) -> File,
    onOpenNote: () -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val displayTitle = note.title?.takeIf { it.isNotBlank() }
        ?: note.body.lineSequence().firstOrNull { it.isNotBlank() }
        ?: if (note.photos.isNotEmpty()) {
            pluralStringResource(R.plurals.note_photo_count, note.photos.size, note.photos.size)
        } else {
            null
        }
    val bodySnippet = if (!note.title.isNullOrBlank() && note.body.isNotBlank()) {
        note.body.replace('\n', ' ').trim()
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenNote)
            .padding(vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.Top,
        ) {
            ItemBadge(text = "N", background = MaterialTheme.organizerColors.selectedBg, foreground = MaterialTheme.organizerColors.noteBadgeText)
            Column(modifier = Modifier.weight(1f)) {
                if (displayTitle != null) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!bodySnippet.isNullOrBlank()) {
                    Text(
                        text = bodySnippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (note.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 5.dp),
                    ) {
                        note.tags.forEach { tag ->
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = Space.s, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        if (note.photos.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                note.photos.forEach { photo ->
                    LocalPhotoThumbnail(
                        file = photoFile(photo.fileName),
                        size = 64.dp,
                        onClick = { onOpenPhoto(photo.fileName) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun DayLinkRow(
    link: Link,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
) {
    val domain = domainOf(link.url)
    val displayTitle = link.title?.takeIf { it.isNotBlank() } ?: domain
    val subtitle = link.description.takeIf { it.isNotBlank() }
        ?: if (!link.title.isNullOrBlank()) domain else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClick = onLongClick)
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        ItemBadge(text = "L", background = MaterialTheme.organizerColors.waterBg, foreground = MaterialTheme.organizerColors.water)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (link.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 5.dp),
                ) {
                    link.tags.forEach { tag ->
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = Space.s, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
