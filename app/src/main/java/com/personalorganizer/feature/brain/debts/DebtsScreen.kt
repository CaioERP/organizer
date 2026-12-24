package com.personalorganizer.feature.brain.debts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.numericText
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.data.repo.PersonDebts
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.common.SwipeRow
import com.personalorganizer.ui.icons.OrganizerIcons
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.common.EmptyState
import com.personalorganizer.ui.common.rememberUndoWindow
import com.personalorganizer.ui.common.expandableHeaderSemantics
import androidx.compose.foundation.layout.wrapContentHeight
import com.personalorganizer.ui.theme.Space

/**
 * Devolve o gesto de "Quitar tudo" de uma pessoa: quita, mostra o aviso com "Desfazer" pelo prazo
 * de [rememberUndoWindow] e reabre se o usuário tocar. O escopo é de quem chama (não da linha), para que o prazo do
 * "Desfazer" não se perca quando a linha sai da tela ao rolar.
 */
@Composable
fun rememberDebtSettler(
    onSettleAll: suspend (personKey: String) -> List<Long>,
    onReopenAll: (List<Long>) -> Unit,
    snackbarHostState: SnackbarHostState,
): (PersonDebts) -> Unit {
    val scope = rememberCoroutineScope()
    val resources = LocalContext.current.resources
    val currentSettleAll by rememberUpdatedState(onSettleAll)
    val currentReopenAll by rememberUpdatedState(onReopenAll)
    val undoWindow = rememberUndoWindow()
    return remember(scope, resources, snackbarHostState, undoWindow) {
        { group: PersonDebts ->
            scope.launch {
                val ids = currentSettleAll(group.personKey)
                if (ids.isEmpty()) return@launch
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = withTimeoutOrNull(undoWindow()) {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.debt_settled_message, group.person),
                        actionLabel = resources.getString(R.string.debt_undo),
                        duration = SnackbarDuration.Indefinite,
                    )
                }
                // Só fechamos nós mesmos no tempo esgotado: depois de um descarte, o snackbar atual é de outro gesto.
                if (result == null) snackbarHostState.currentSnackbarData?.dismiss()
                if (result == SnackbarResult.ActionPerformed) currentReopenAll(ids)
            }
            Unit
        }
    }
}

/**
 * Resumo, dívidas por pessoa e quitadas como itens preguiçosos (cada linha com chave própria).
 * Os estados de expandir (`paidExpanded`, `expandedKey`) pertencem a quem chama.
 */
fun LazyListScope.debtsItems(
    summary: DebtSummary,
    groups: List<PersonDebts>,
    paidDebts: List<DebtEntity>,
    paidExpanded: Boolean,
    onTogglePaidExpanded: () -> Unit,
    expandedKey: String?,
    onToggleGroup: (personKey: String) -> Unit,
    onMarkPaid: (Long) -> Unit,
    onReopen: (Long) -> Unit,
    onEdit: (DebtEntity) -> Unit,
    onSettleGroup: (PersonDebts) -> Unit,
    onSwipePaid: ((Long) -> Unit)? = null,
    onSwipeDelete: ((Long) -> Unit)? = null,
) {
    item(key = "debts_summary", contentType = "summary") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            SummaryCard(
                label = stringResource(R.string.debts_to_receive),
                amount = formatMoney(summary.toReceiveCents),
                accent = MaterialTheme.organizerColors.positive,
                modifier = Modifier.weight(1f),
            )
            SummaryCard(
                label = stringResource(R.string.debts_to_pay),
                amount = formatMoney(summary.toPayCents),
                accent = MaterialTheme.organizerColors.alert,
                modifier = Modifier.weight(1f),
            )
        }
    }

    item(key = "debts_open_title", contentType = "section_title") {
        Column {
            Spacer(modifier = Modifier.height(Space.m))
            SectionTitle(stringResource(R.string.debts_section_open))
        }
    }

    if (groups.isEmpty()) {
        item(key = "debts_empty", contentType = "empty") {
            EmptyState(
                icon = OrganizerIcons.Debt,
                message = stringResource(R.string.debts_empty),
            )
        }
    } else {
        groups.forEachIndexed { idx, group ->
            val expanded = expandedKey == group.personKey
            item(key = "debt_group_${group.personKey}", contentType = "debt_group") {
                PersonGroupHeader(
                    group = group,
                    expanded = expanded,
                    onToggle = { onToggleGroup(group.personKey) },
                )
            }
            if (expanded) {
                items(
                    items = group.items,
                    key = { debt -> "debt_${debt.id}" },
                    contentType = { "debt" },
                ) { debt ->
                    Box(modifier = Modifier.padding(start = Space.xxxl)) {
                        if (onSwipePaid == null && onSwipeDelete == null) {
                            OpenDebtRow(debt, onEdit, onMarkPaid)
                        } else {
                            SwipeRow(
                                onSwipeRight = onSwipePaid?.let { paid -> { paid(debt.id) } },
                                onSwipeLeft = onSwipeDelete?.let { delete -> { delete(debt.id) } },
                                rightLabel = stringResource(R.string.swipe_debt_pay),
                                leftLabel = stringResource(R.string.swipe_debt_delete),
                            ) { OpenDebtRow(debt, onEdit, onMarkPaid) }
                        }
                    }
                }
                item(key = "debt_settle_${group.personKey}", contentType = "debt_settle") {
                    TextButton(
                        onClick = { onSettleGroup(group) },
                        modifier = Modifier
                            .padding(start = Space.xxxl)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.debt_settle_all, group.person),
                            color = MaterialTheme.organizerColors.action,
                        )
                    }
                }
            }
            if (idx < groups.lastIndex) {
                item(key = "debt_divider_${group.personKey}", contentType = "divider") {
                    HorizontalDivider(color = MaterialTheme.organizerColors.line)
                }
            }
        }
    }

    if (paidDebts.isNotEmpty()) {
        item(key = "debts_paid_header", contentType = "paid_header") {
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.debts_section_paid, paidDebts.size),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onTogglePaidExpanded)
                        .expandableHeaderSemantics(paidExpanded)
                        .heightIn(min = 48.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(vertical = Space.s),
                )
            }
        }
        if (paidExpanded) {
            itemsIndexed(
                items = paidDebts,
                key = { _, debt -> "paid_${debt.id}" },
                contentType = { _, _ -> "paid_debt" },
            ) { idx, debt ->
                Column {
                    DebtRow(
                        debt = debt,
                        actionLabel = stringResource(R.string.debt_reopen),
                        onAction = { onReopen(debt.id) },
                        onClick = { onEdit(debt) },
                    )
                    if (idx < paidDebts.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}


@Composable
private fun PersonGroupHeader(
    group: PersonDebts,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    ListItemRow(
        icon = OrganizerIcons.Debt,
        title = group.person,
        modifier = Modifier.expandableHeaderSemantics(expanded),
        onClick = onToggle,
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                when {
                    group.netCents > 0 -> Text(
                        text = numericText("te deve ", formatMoney(group.netCents)),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.positive,
                    )
                    group.netCents < 0 -> Text(
                        text = numericText("você deve ", formatMoney(-group.netCents)),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.alert,
                    )
                    else -> Text(
                        text = stringResource(R.string.debts_balance_zero),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.soft,
                    )
                }
                Text(
                    text = pluralStringResource(R.plurals.debts_items_count, group.items.size, group.items.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.soft,
                )
            }
            Icon(
                imageVector = if (expanded) OrganizerIcons.ExpandMore else OrganizerIcons.ChevronRight,
                contentDescription = null,
                tint = colors.soft,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

@Composable
private fun OpenDebtRow(
    debt: DebtEntity,
    onEdit: (DebtEntity) -> Unit,
    onMarkPaid: (Long) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onEdit(debt) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = debt.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.debts_no_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val amount = formatMoney(debt.amountCents)
            Text(
                text = if (debt.direction == DebtDirection.OWED_TO_ME) {
                    numericText("te deve ", amount)
                } else {
                    numericText("você deve ", amount)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.soft,
            )
        }
        OrganizerIconButton(
            icon = OrganizerIcons.Check,
            contentDescription = stringResource(R.string.debt_mark_paid),
            onClick = { onMarkPaid(debt.id) },
        )
    }
}

@Composable
private fun SummaryCard(
    label: String,
    amount: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                color = accent,
            )
        }
    }
}

@Composable
private fun DebtRow(
    debt: DebtEntity,
    actionLabel: String,
    onAction: () -> Unit,
    onClick: () -> Unit,
) {
    val label = if (debt.direction == DebtDirection.OWED_TO_ME) {
        numericText("${debt.person} te deve ", formatMoney(debt.amountCents))
    } else {
        numericText("Você deve ", formatMoney(debt.amountCents), " para ${debt.person}")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!debt.description.isNullOrBlank()) {
                Text(
                    text = debt.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}
