package com.personalorganizer.feature.brain.tasks

import com.personalorganizer.ui.icons.OrganizerIcons
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.ui.common.SwipeRow
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.ui.theme.Motion
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space

@Composable
fun TasksList(
    pending: List<TaskItem>,
    completed: List<TaskItem>,
    onToggleComplete: (TaskItem) -> Unit,
    onEdit: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
    onSwipeComplete: ((TaskItem) -> Unit)? = null,
    onSwipeDelete: ((TaskItem) -> Unit)? = null,
) {
    var completedExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (pending.isEmpty() && completed.isEmpty()) {
            Text(
                text = stringResource(R.string.tasks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tasks_section_pending),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = pending.size.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (pending.isEmpty()) {
            Text(
                text = stringResource(R.string.tasks_none_pending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            pending.forEachIndexed { index, task ->
                SwipeableTaskRow(
                    task = task,
                    onToggle = { onToggleComplete(task) },
                    onClick = { onEdit(task) },
                    onSwipeComplete = onSwipeComplete,
                    onSwipeDelete = onSwipeDelete,
                )
                if (index < pending.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }

        if (completed.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { completedExpanded = !completedExpanded }
                    .padding(vertical = Space.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.tasks_section_completed)} (${completed.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = if (completedExpanded) OrganizerIcons.ExpandMore else OrganizerIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (completedExpanded) {
                completed.forEachIndexed { index, task ->
                    SwipeableTaskRow(
                        task = task,
                        onToggle = { onToggleComplete(task) },
                        onClick = { onEdit(task) },
                        onSwipeComplete = null,
                        onSwipeDelete = onSwipeDelete,
                    )
                    if (index < completed.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

/** Linha de tarefa que também se resolve deslizando: direita conclui, esquerda apaga. */
@Composable
private fun SwipeableTaskRow(
    task: TaskItem,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onSwipeComplete: ((TaskItem) -> Unit)?,
    onSwipeDelete: ((TaskItem) -> Unit)?,
) {
    // key: ao sair uma linha, o estado do gesto não pode passar para a vizinha.
    key(task.id) {
        if (onSwipeComplete == null && onSwipeDelete == null) {
            TaskRow(task = task, onToggle = onToggle, onClick = onClick)
        } else {
            SwipeRow(
                onSwipeRight = onSwipeComplete?.let { complete -> { complete(task) } },
                onSwipeLeft = onSwipeDelete?.let { delete -> { delete(task) } },
                rightLabel = stringResource(R.string.swipe_task_complete),
                leftLabel = stringResource(R.string.swipe_task_delete),
            ) {
                TaskRow(task = task, onToggle = onToggle, onClick = onClick)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskRow(
    task: TaskItem,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val done = task.completedDay != null
    val confirmHaptic = rememberConfirmHaptic()
    val titleColor by animateColorAsState(
        targetValue = if (done) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        animationSpec = Motion.tween(Motion.MEDIUM),
        label = "taskTitleColor",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(
            checked = done,
            onCheckedChange = { checked ->
                if (checked) confirmHaptic()
                onToggle()
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = Space.s),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (task.important) {
                    Icon(
                        imageVector = OrganizerIcons.Star,
                        contentDescription = stringResource(R.string.task_important_label),
                        tint = MaterialTheme.organizerColors.alert,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (!task.note.isNullOrBlank()) {
                Text(
                    text = task.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (task.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    task.tags.forEach { tag ->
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
