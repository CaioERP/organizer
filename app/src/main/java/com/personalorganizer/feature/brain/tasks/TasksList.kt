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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.personalorganizer.ui.common.expandableHeaderSemantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.personalorganizer.ui.common.rememberConfirmHaptic
import com.personalorganizer.ui.theme.Motion
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.theme.Space

/**
 * Emite a lista de tarefas como itens preguiçosos: um item por linha, com chave própria por seção
 * (a mesma tarefa nunca aparece nas duas, mas a chave não depende disso).
 * O estado de expandir "Concluídas" pertence a quem chama, para sobreviver à rotação.
 */
fun LazyListScope.tasksItems(
    pending: List<TaskItem>,
    completed: List<TaskItem>,
    completedExpanded: Boolean,
    onToggleCompletedExpanded: () -> Unit,
    onToggleComplete: (TaskItem) -> Unit,
    onEdit: (TaskItem) -> Unit,
    onSwipeComplete: ((TaskItem) -> Unit)? = null,
    onSwipeDelete: ((TaskItem) -> Unit)? = null,
) {
    if (pending.isEmpty() && completed.isEmpty()) {
        item(key = "tasks_empty", contentType = "empty") {
            EmptyState(
                icon = OrganizerIcons.Task,
                message = stringResource(R.string.tasks_empty),
            )
        }
        return
    }

    item(key = "pending_header", contentType = "header") {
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
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = pending.size.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (pending.isEmpty()) {
        item(key = "pending_none", contentType = "empty_section") {
            Text(
                text = stringResource(R.string.tasks_none_pending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    } else {
        itemsIndexed(
            items = pending,
            key = { _, task -> "pending_${task.id}" },
            contentType = { _, _ -> "task" },
        ) { index, task ->
            Column {
                SwipeableTaskRow(
                    task = task,
                    onToggle = { onToggleComplete(task) },
                    onClick = { onEdit(task) },
                    onSwipeComplete = onSwipeComplete,
                    onSwipeDelete = onSwipeDelete,
                )
                if (index < pending.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    if (completed.isNotEmpty()) {
        item(key = "completed_header", contentType = "completed_header") {
            Column {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClick = onToggleCompletedExpanded)
                        .expandableHeaderSemantics(completedExpanded)
                        .heightIn(min = 48.dp)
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
            }
        }

        if (completedExpanded) {
            itemsIndexed(
                items = completed,
                key = { _, task -> "done_${task.id}" },
                contentType = { _, _ -> "task" },
            ) { index, task ->
                Column {
                    SwipeableTaskRow(
                        task = task,
                        onToggle = { onToggleComplete(task) },
                        onClick = { onEdit(task) },
                        onSwipeComplete = null,
                        onSwipeDelete = onSwipeDelete,
                    )
                    if (index < completed.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
