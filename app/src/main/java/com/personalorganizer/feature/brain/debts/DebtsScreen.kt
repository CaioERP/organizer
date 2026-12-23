package com.personalorganizer.feature.brain.debts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.core.text.formatMoney
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.numericText
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.repo.DebtSummary
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space

@Composable
fun DebtsScreen(
    summary: DebtSummary,
    openDebts: List<DebtEntity>,
    paidDebts: List<DebtEntity>,
    onMarkPaid: (Long) -> Unit,
    onReopen: (Long) -> Unit,
    onEdit: (DebtEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var paidExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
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

        if (summary.byPerson.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            summary.byPerson.forEach { balance ->
                val text = if (balance.netCents > 0) {
                    numericText("${balance.person} te deve ", formatMoney(balance.netCents))
                } else {
                    numericText("Você deve ", formatMoney(-balance.netCents), " para ${balance.person}")
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.debts_section_open),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        if (openDebts.isEmpty()) {
            Text(
                text = stringResource(R.string.debts_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            openDebts.forEachIndexed { idx, debt ->
                DebtRow(
                    debt = debt,
                    actionLabel = stringResource(R.string.debt_mark_paid),
                    onAction = { onMarkPaid(debt.id) },
                    onClick = { onEdit(debt) },
                )
                if (idx < openDebts.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }

        if (paidDebts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.debts_section_paid, paidDebts.size),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { paidExpanded = !paidExpanded }
                    .padding(vertical = Space.s),
            )
            if (paidExpanded) {
                paidDebts.forEachIndexed { idx, debt ->
                    DebtRow(
                        debt = debt,
                        actionLabel = stringResource(R.string.debt_reopen),
                        onAction = { onReopen(debt.id) },
                        onClick = { onEdit(debt) },
                    )
                    if (idx < paidDebts.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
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
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
