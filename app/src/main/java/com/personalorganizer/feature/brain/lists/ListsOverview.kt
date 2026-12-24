package com.personalorganizer.feature.brain.lists

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space

/** Cartões das listas, um item preguiçoso por lista; o espaço entre eles é o mesmo de antes. */
fun LazyListScope.listsItems(
    lists: List<Pair<ListEntity, Pair<Int, Int>>>,
    onOpenList: (Long) -> Unit,
) {
    if (lists.isEmpty()) {
        item(key = "lists_empty", contentType = "empty") {
            EmptyState(
                icon = OrganizerIcons.List,
                message = stringResource(R.string.lists_empty),
            )
        }
        return
    }

    itemsIndexed(
        items = lists,
        key = { _, (list, _) -> "list_${list.id}" },
        contentType = { _, _ -> "list" },
    ) { index, (list, counts) ->
        val (checked, total) = counts
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (index == 0) 0.dp else Space.s)
                .clip(MaterialTheme.shapes.medium)
                .clickable { onOpenList(list.id) },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Space.l, vertical = Space.l),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (!list.emoji.isNullOrBlank()) {
                        Text(text = list.emoji, fontSize = 20.sp)
                    }
                    Text(
                        text = list.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = stringResource(R.string.list_count_progress, checked, total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ListEditorDialog(
    initial: ListEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, emoji: String?, pinned: Boolean) -> Unit,
) {
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var emoji by rememberSaveable(initial?.id) { mutableStateOf(initial?.emoji.orEmpty()) }
    var pinned by rememberSaveable(initial?.id) { mutableStateOf(initial?.pinned ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial != null) R.string.list_edit_title else R.string.list_new_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text(stringResource(R.string.list_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = it.take(4) },
                    placeholder = { Text(stringResource(R.string.list_emoji_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pinned = !pinned },
                ) {
                    Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                    Text(
                        text = stringResource(R.string.list_pinned_label),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, emoji.takeIf { it.isNotBlank() }, pinned) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.reminder_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
