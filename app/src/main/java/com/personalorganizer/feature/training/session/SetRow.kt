package com.personalorganizer.feature.training.session

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

/**
 * Uma série numa linha. Sem [onOpen], [onToggle] e [onRemove] a linha é só leitura (detalhe do histórico).
 *
 * [label] é o que se vê ("1", "Aquec. 1"); [spokenLabel], o que o TalkBack diz ("Série 1").
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SetRow(
    label: String,
    spokenLabel: String,
    type: ExerciseType,
    values: SetValues,
    confirmed: Boolean,
    record: RecordKind?,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    error: String? = null,
) {
    val colors = MaterialTheme.organizerColors
    val description = setDescription(spokenLabel, type, values, confirmed, record)
    val removeLabel = stringResource(R.string.session_remove_set)
    val editLabel = stringResource(R.string.session_edit)
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                val click = if (onOpen == null) {
                    Modifier
                } else {
                    Modifier.combinedClickable(
                        onClickLabel = editLabel,
                        onLongClickLabel = removeLabel.takeIf { onRemove != null },
                        onLongClick = onRemove?.let { { menuOpen = true } },
                        onClick = onOpen,
                    )
                }
                // Com a fonte grande, os valores descem inteiros para a linha de baixo do rótulo.
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(click)
                        .semantics(mergeDescendants = true) {
                            contentDescription = description
                            if (onRemove != null) {
                                customActions = listOf(
                                    CustomAccessibilityAction(removeLabel) {
                                        onRemove()
                                        true
                                    },
                                )
                            }
                        }
                        .heightIn(min = 56.dp)
                        .padding(
                            start = Space.l,
                            end = if (onToggle == null) Space.l else 0.dp,
                            top = Space.xs,
                            bottom = Space.xs,
                        ),
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.soft,
                        modifier = Modifier.widthIn(min = 56.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Text(
                            text = setText(type, values),
                            style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                            color = if (confirmed) colors.ink else colors.soft,
                        )
                        if (record != null) RecordBadge()
                    }
                }
                if (onRemove != null) {
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(removeLabel) },
                            onClick = {
                                menuOpen = false
                                onRemove()
                            },
                        )
                    }
                }
            }
            if (onToggle != null) {
                // O alvo é a área toda de 56 dp, não só a caixa.
                Box(
                    modifier = Modifier
                        .padding(end = Space.s)
                        .size(56.dp)
                        .toggleable(
                            value = confirmed,
                            interactionSource = null,
                            indication = ripple(bounded = false, radius = 24.dp),
                            role = Role.Checkbox,
                            onValueChange = onToggle,
                        )
                        .semantics { contentDescription = spokenLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Checkbox(
                        checked = confirmed,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = colors.action,
                            checkmarkColor = colors.onAction,
                            uncheckedColor = colors.outline,
                        ),
                    )
                }
            }
        }
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier.padding(horizontal = Space.l, vertical = Space.xs),
            )
        }
    }
}

/** Selo "Recorde": `highlight` só como preenchimento. */
@Composable
internal fun RecordBadge(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.organizerColors
    val content = contentColorOn(colors.highlight)
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(colors.highlight)
            .padding(horizontal = Space.s, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Icon(OrganizerIcons.Star, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        Text(
            text = stringResource(R.string.session_record_badge),
            style = MaterialTheme.typography.labelMedium,
            color = content,
        )
    }
}
