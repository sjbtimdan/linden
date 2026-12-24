package org.sjbtimdan.linden.ui.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.domain.ledger.EssentialBreakdown
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.classification_want
import org.sjbtimdan.linden.resources.common_ok
import org.sjbtimdan.linden.resources.essential_breakdown_note
import org.sjbtimdan.linden.resources.essential_breakdown_surplus
import org.sjbtimdan.linden.resources.essential_breakdown_title
import org.sjbtimdan.linden.resources.essential_breakdown_total_expenses
import org.sjbtimdan.linden.resources.insights_income
import org.sjbtimdan.linden.resources.insights_net
import org.sjbtimdan.linden.ui.entry.formatAmountCompact
import org.sjbtimdan.linden.ui.theme.DialogShape

/** Explains the signed essential-based total with the full essential/wants breakdown. */
@Composable
fun EssentialBreakdownDialog(breakdown: StateFlow<EssentialBreakdown>, currency: Currency, onDismiss: () -> Unit) {
    val state by breakdown.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = { Text(stringResource(Res.string.essential_breakdown_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(Res.string.essential_breakdown_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                BreakdownAmountRow(
                    label = stringResource(Res.string.classification_need),
                    value = state.essentialMinor?.let { formatSpending(it, currency) } ?: "–",
                )
                BreakdownAmountRow(
                    label = stringResource(Res.string.classification_want),
                    value = state.wantMinor?.let { formatSpending(it, currency) } ?: "–",
                )
                BreakdownAmountRow(
                    label = stringResource(Res.string.essential_breakdown_total_expenses),
                    value = state.expenseMinor?.let { formatSpending(it, currency) } ?: "–",
                )
                BreakdownAmountRow(
                    label = stringResource(Res.string.insights_income),
                    value = unsignedAmount(state.incomeMinor, currency),
                )
                BreakdownAmountRow(
                    label = stringResource(Res.string.insights_net),
                    value = state.netMinor?.let { formatTotal(it, currency) } ?: "–",
                )
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                BreakdownAmountRow(
                    label = stringResource(Res.string.essential_breakdown_surplus),
                    value = state.essentialsOnlySurplusMinor?.let { formatTotal(it, currency) } ?: "–",
                    emphasized = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_ok))
            }
        },
    )
}

@Composable
private fun BreakdownAmountRow(label: String, value: String, emphasized: Boolean = false) {
    val weight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = weight,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = weight,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

private fun unsignedAmount(value: Long?, currency: Currency): String =
    value?.let { "${formatAmountCompact(it, currency.decimalDigits)} ${currency.symbol}" } ?: "–"
