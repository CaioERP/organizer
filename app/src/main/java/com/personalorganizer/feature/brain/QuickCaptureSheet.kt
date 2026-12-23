package com.personalorganizer.feature.brain

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.core.text.domainOf
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickCaptureSheet(
    onDismiss: () -> Unit,
    onNewNote: () -> Unit,
    onNewLink: () -> Unit,
    onNewTask: () -> Unit,
    onNewReminder: () -> Unit = {},
    onNewDate: () -> Unit = {},
    onNewList: () -> Unit = {},
    onNewWatch: () -> Unit = {},
    onNewDebt: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.quick_capture_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            QuickCaptureOption(
                badge = "N",
                badgeBg = MaterialTheme.organizerColors.selectedBg,
                badgeFg = MaterialTheme.organizerColors.noteBadgeText,
                title = stringResource(R.string.quick_capture_note),
                subtitle = stringResource(R.string.quick_capture_note_desc),
                onClick = {
                    onDismiss()
                    onNewNote()
                },
            )
            QuickCaptureOption(
                badge = "L",
                badgeBg = MaterialTheme.organizerColors.waterBg,
                badgeFg = MaterialTheme.organizerColors.water,
                title = stringResource(R.string.quick_capture_link),
                subtitle = stringResource(R.string.quick_capture_link_desc),
                onClick = {
                    onDismiss()
                    onNewLink()
                },
            )
            QuickCaptureOption(
                badge = "✓",
                badgeBg = MaterialTheme.organizerColors.moveBg,
                badgeFg = MaterialTheme.organizerColors.positive,
                title = stringResource(R.string.quick_capture_task),
                subtitle = stringResource(R.string.quick_capture_task_desc),
                onClick = {
                    onDismiss()
                    onNewTask()
                },
            )
            QuickCaptureOption(
                badge = "⏰",
                badgeBg = MaterialTheme.organizerColors.selectedBg,
                badgeFg = MaterialTheme.organizerColors.alert,
                title = stringResource(R.string.quick_capture_reminder),
                subtitle = stringResource(R.string.quick_capture_reminder_desc),
                onClick = {
                    onDismiss()
                    onNewReminder()
                },
            )
            QuickCaptureOption(
                badge = "★",
                badgeBg = MaterialTheme.organizerColors.selectedBg,
                badgeFg = MaterialTheme.organizerColors.noteBadgeText,
                title = stringResource(R.string.quick_capture_date),
                subtitle = stringResource(R.string.quick_capture_date_desc),
                onClick = {
                    onDismiss()
                    onNewDate()
                },
            )
            QuickCaptureOption(
                badge = "☰",
                badgeBg = MaterialTheme.organizerColors.waterBg,
                badgeFg = MaterialTheme.organizerColors.water,
                title = stringResource(R.string.quick_capture_list),
                subtitle = stringResource(R.string.quick_capture_list_desc),
                onClick = {
                    onDismiss()
                    onNewList()
                },
            )
            QuickCaptureOption(
                badge = "▶",
                badgeBg = MaterialTheme.organizerColors.moveBg,
                badgeFg = MaterialTheme.organizerColors.positive,
                title = stringResource(R.string.quick_capture_watch),
                subtitle = stringResource(R.string.quick_capture_watch_desc),
                onClick = {
                    onDismiss()
                    onNewWatch()
                },
            )
            QuickCaptureOption(
                badge = "R$",
                badgeBg = MaterialTheme.organizerColors.selectedBg,
                badgeFg = MaterialTheme.organizerColors.alert,
                title = stringResource(R.string.quick_capture_debt),
                subtitle = stringResource(R.string.quick_capture_debt_desc),
                onClick = {
                    onDismiss()
                    onNewDebt()
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QuickCaptureOption(
    badge: String,
    badgeBg: Color,
    badgeFg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ItemBadge(text = badge, background = badgeBg, foreground = badgeFg)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun QuickAddFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cd = stringResource(R.string.quick_capture_fab_cd)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 6.dp,
        modifier = modifier
            .size(54.dp)
            .clip(MaterialTheme.shapes.medium)
            .semantics { contentDescription = cd }
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "+",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
fun ItemBadge(
    text: String,
    background: Color,
    foreground: Color,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(MaterialTheme.shapes.small)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = foreground,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun BrainItemRow(
    item: BrainItem,
    onOpenNote: (Long) -> Unit,
    onOpenLink: (Link) -> Unit,
    onEditLink: ((Long) -> Unit)? = null,
    onToggleLinkStatus: ((Link) -> Unit)? = null,
    onEditTask: ((TaskItem) -> Unit)? = null,
    showLinkStatusAction: Boolean = false,
) {
    when (item) {
        is BrainItem.NoteItem -> NoteRowContent(
            note = item.note,
            onClick = { onOpenNote(item.note.id) },
        )
        is BrainItem.LinkItem -> LinkRowContent(
            link = item.link,
            onClick = { onOpenLink(item.link) },
            onLongClick = onEditLink?.let { cb -> { cb(item.link.id) } },
            onToggleStatus = if (showLinkStatusAction) {
                onToggleLinkStatus?.let { cb -> { cb(item.link) } }
            } else {
                null
            },
        )
        is BrainItem.TaskDone -> TaskDoneRowContent(
            task = item.task,
            onClick = onEditTask?.let { cb -> { cb(item.task) } },
        )
        is BrainItem.ReminderItem -> GenericBrainRow(
            badge = "⏰",
            badgeBg = MaterialTheme.organizerColors.selectedBg,
            badgeFg = MaterialTheme.organizerColors.alert,
            title = item.title,
            subtitle = item.subtitle,
        )
        is BrainItem.DateItem -> GenericBrainRow(
            badge = "★",
            badgeBg = MaterialTheme.organizerColors.selectedBg,
            badgeFg = MaterialTheme.organizerColors.noteBadgeText,
            title = item.title,
            subtitle = item.subtitle,
        )
        is BrainItem.ListItem -> GenericBrainRow(
            badge = "☰",
            badgeBg = MaterialTheme.organizerColors.waterBg,
            badgeFg = MaterialTheme.organizerColors.water,
            title = item.name,
            subtitle = item.subtitle,
        )
        is BrainItem.WatchItem -> GenericBrainRow(
            badge = "▶",
            badgeBg = MaterialTheme.organizerColors.moveBg,
            badgeFg = MaterialTheme.organizerColors.positive,
            title = item.item.title,
            subtitle = listOfNotNull(item.item.kind.label, item.item.status.label).joinToString(" · "),
        )
        is BrainItem.DebtItem -> {
            val d = item.debt
            val label = if (d.direction == DebtDirection.OWED_TO_ME) {
                "${d.person} te deve ${formatMoney(d.amountCents)}"
            } else {
                "Você deve ${formatMoney(d.amountCents)} para ${d.person}"
            }
            GenericBrainRow(
                badge = "R$",
                badgeBg = MaterialTheme.organizerColors.selectedBg,
                badgeFg = MaterialTheme.organizerColors.alert,
                title = label,
                subtitle = d.description,
            )
        }
    }
}

@Composable
private fun GenericBrainRow(
    badge: String,
    badgeBg: Color,
    badgeFg: Color,
    title: String,
    subtitle: String?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        ItemBadge(text = badge, background = badgeBg, foreground = badgeFg)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteRowContent(
    note: Note,
    onClick: () -> Unit,
) {
    val displayTitle = note.title?.takeIf { it.isNotBlank() }
        ?: note.body.lineSequence().firstOrNull { it.isNotBlank() }
        ?: formatPhotoCount(note.photos.size)
    val subtitle = when {
        !note.title.isNullOrBlank() && note.body.isNotBlank() -> note.body.replace('\n', ' ').trim()
        note.photos.isNotEmpty() && note.body.isNotBlank() -> formatPhotoCount(note.photos.size)
        !note.title.isNullOrBlank() && note.photos.isNotEmpty() -> formatPhotoCount(note.photos.size)
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        ItemBadge(text = "N", background = MaterialTheme.organizerColors.selectedBg, foreground = MaterialTheme.organizerColors.noteBadgeText)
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
            if (note.tags.isNotEmpty()) {
                TagsInlineRow(tags = note.tags)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun LinkRowContent(
    link: Link,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onToggleStatus: (() -> Unit)?,
) {
    val domain = domainOf(link.url)
    val displayTitle = link.title?.takeIf { it.isNotBlank() } ?: domain
    val subtitle = link.description.takeIf { it.isNotBlank() }
        ?: if (!link.title.isNullOrBlank()) domain else null

    val rowMod = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowMod)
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
                TagsInlineRow(tags = link.tags)
            }
        }
        if (onToggleStatus != null) {
            val isRead = link.status == LinkStatus.READ
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isRead) MaterialTheme.organizerColors.moveBg else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onToggleStatus),
            ) {
                Text(
                    text = stringResource(if (isRead) R.string.link_status_read_action else R.string.link_mark_read_action),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isRead) MaterialTheme.organizerColors.positive else MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = Space.s, vertical = Space.s),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDoneRowContent(
    task: TaskItem,
    onClick: (() -> Unit)?,
) {
    val isCompleted = task.completedDay != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        ItemBadge(
            text = if (isCompleted) "✓" else "○",
            background = if (isCompleted) MaterialTheme.organizerColors.moveBg else MaterialTheme.colorScheme.surfaceVariant,
            foreground = if (isCompleted) MaterialTheme.organizerColors.positive else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!task.note.isNullOrBlank()) {
                Text(
                    text = task.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (task.tags.isNotEmpty()) {
                TagsInlineRow(tags = task.tags)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsInlineRow(tags: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 5.dp),
    ) {
        tags.forEach { tag ->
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

private fun formatPhotoCount(count: Int): String = when (count) {
    0 -> "Nota"
    1 -> "1 foto"
    else -> "$count fotos"
}

fun openUrlExternally(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Throwable) {
    }
}
