package com.personalorganizer.feature.brain.watch

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.icons.OrganizerIcons
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.theme.Space

/**
 * Filtros e itens de "Ver/Assistir" como itens preguiçosos. A nota que abre ao concluir um item
 * pertence a quem chama (ver [WatchRatingDialog]): `onRequestRating` pede para abri-la.
 */
fun LazyListScope.watchItems(
    items: List<WatchItemEntity>,
    selectedStatus: WatchStatus?,
    selectedKind: WatchKind?,
    onSelectStatus: (WatchStatus?) -> Unit,
    onSelectKind: (WatchKind?) -> Unit,
    onChangeStatus: (WatchItemEntity, WatchStatus) -> Unit,
    onRequestRating: (Long) -> Unit,
    onEdit: (WatchItemEntity) -> Unit,
) {
    item(key = "watch_filters", contentType = "filters") {
        var kindMenuExpanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(
                label = stringResource(R.string.watch_filter_all_status),
                selected = selectedStatus == null,
                onClick = { onSelectStatus(null) },
            )
            WatchStatus.entries.forEach { st ->
                StatusChip(
                    label = st.label,
                    selected = selectedStatus == st,
                    onClick = { onSelectStatus(st) },
                )
            }
            Box {
                OrganizerOutlinedButton(onClick = { kindMenuExpanded = true }) {
                    Text(selectedKind?.label ?: stringResource(R.string.watch_filter_all_kinds))
                }
                DropdownMenu(
                    expanded = kindMenuExpanded,
                    onDismissRequest = { kindMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.watch_filter_all_kinds)) },
                        onClick = {
                            kindMenuExpanded = false
                            onSelectKind(null)
                        },
                    )
                    WatchKind.entries.forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(kind.label) },
                            onClick = {
                                kindMenuExpanded = false
                                onSelectKind(kind)
                            },
                        )
                    }
                }
            }
        }
    }

    if (items.isEmpty()) {
        item(key = "watch_empty", contentType = "empty") {
            EmptyState(
                icon = OrganizerIcons.Watch,
                message = stringResource(R.string.watch_empty),
            )
        }
    } else {
        itemsIndexed(
            items = items,
            key = { _, item -> "watch_${item.id}" },
            contentType = { _, _ -> "watch" },
        ) { idx, item ->
            Column {
                WatchRow(
                    item = item,
                    onClick = { onEdit(item) },
                    onSelectStatus = { next ->
                        onChangeStatus(item, next)
                        if (next == WatchStatus.DONE && item.status != WatchStatus.DONE) {
                            onRequestRating(item.id)
                        }
                    },
                )
                if (idx < items.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

/** Pergunta a nota (1 a 5) do item concluído; `targetId == null` não mostra nada. */
@Composable
fun WatchRatingDialog(
    targetId: Long?,
    onRate: (Long, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (targetId != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.watch_rating_title)) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    (1..5).forEach { stars ->
                        TextButton(onClick = {
                            onRate(targetId, stars)
                            onDismiss()
                        }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Space.xs),
                            ) {
                                Text("$stars", style = MaterialTheme.typography.titleMedium)
                                Icon(
                                    imageVector = OrganizerIcons.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.watch_rating_skip))
                }
            },
        )
    }
}

@Composable
private fun StatusChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = BorderStroke(
            1.5.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            ),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s),
        )
    }
}

@Composable
private fun WatchRow(
    item: WatchItemEntity,
    onClick: () -> Unit,
    onSelectStatus: (WatchStatus) -> Unit,
) {
    var statusMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = kindGlyph(item.kind),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = item.kind.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                item.rating?.let { rating ->
                    Text(
                        text = " · $rating",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = OrganizerIcons.Star,
                        contentDescription = null,
                        tint = MaterialTheme.organizerColors.alert,
                        modifier = Modifier
                            .padding(start = Space.xs)
                            .size(12.dp),
                    )
                }
            }
        }
        Box {
            TextButton(onClick = { statusMenu = true }) {
                Text(item.status.label)
            }
            DropdownMenu(
                expanded = statusMenu,
                onDismissRequest = { statusMenu = false },
            ) {
                WatchStatus.entries.forEach { st ->
                    DropdownMenuItem(
                        text = { Text(st.label) },
                        onClick = {
                            statusMenu = false
                            onSelectStatus(st)
                        },
                    )
                }
            }
        }
    }
}

private fun kindGlyph(kind: WatchKind): String = when (kind) {
    WatchKind.MOVIE -> "🎬"
    WatchKind.SERIES -> "📺"
    WatchKind.BOOK -> "📖"
    WatchKind.PLACE -> "📍"
    WatchKind.OTHER -> "✦"
}
