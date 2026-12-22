package org.sjbtimdan.linden.ui.spendingtype

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.domain.ledger.CategoryClassificationRow
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.classification_want
import org.sjbtimdan.linden.resources.spending_type_by_category
import org.sjbtimdan.linden.resources.spending_type_empty
import org.sjbtimdan.linden.resources.spending_type_overridden
import org.sjbtimdan.linden.resources.spending_type_title
import org.sjbtimdan.linden.ui.LocalBottomBarContentPadding
import org.sjbtimdan.linden.ui.ScreenHeader
import org.sjbtimdan.linden.ui.categories.displayName
import org.sjbtimdan.linden.ui.entry.HIDDEN_AMOUNT
import org.sjbtimdan.linden.ui.entry.formatAmountCompact
import org.sjbtimdan.linden.ui.ledger.PeriodNavigator
import org.sjbtimdan.linden.ui.screenContainer
import org.sjbtimdan.linden.ui.theme.lindenColors

/**
 * The period's NEED/WANT spending split, with each category's contribution
 * listed below so an entry-level override shows on the side it actually
 * counts towards. The period navigates like the ledger's; totals never
 * include entries dated after today.
 */
@Composable
fun SpendingTypeScreen(viewModel: SpendingTypeViewModel, onNavigateBack: () -> Unit) {
    val data by viewModel.data.collectAsState()
    val hasEntries by viewModel.hasEntries.collectAsState()
    val hideTotal by viewModel.hideTotal.collectAsState()
    val defaultCurrency by viewModel.defaultCurrency.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val today = viewModel.today()
    val colors = lindenColors()

    LazyColumn(
        modifier = Modifier.screenContainer(),
        contentPadding = PaddingValues(bottom = LocalBottomBarContentPadding.current),
    ) {
        item(key = "spending-header", contentType = "header") {
            ScreenHeader(
                title = stringResource(Res.string.spending_type_title),
                onBack = onNavigateBack,
            )
        }

        if (!hasEntries) {
            item(key = "spending-empty", contentType = "empty") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(48.dp))
                    Text(
                        text = stringResource(Res.string.spending_type_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            item(key = "spending-navigator", contentType = "navigator") {
                Spacer(modifier = Modifier.height(8.dp))
                PeriodNavigator(
                    period = selection.period,
                    anchor = selection.anchor,
                    today = today,
                    onPeriodChange = viewModel::setPeriod,
                    onPrevious = viewModel::goToPreviousPeriod,
                    onNext = viewModel::goToNextPeriod,
                    onToday = viewModel::goToToday,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            item(key = "spending-split", contentType = "split") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    SplitAmountRow(
                        label = stringResource(Res.string.classification_need),
                        dotColor = colors.income,
                        amountColor = colors.income,
                        valueMinor = data.split.needMinor,
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                    )
                    SplitAmountRow(
                        label = stringResource(Res.string.classification_want),
                        dotColor = colors.transfer,
                        amountColor = colors.transfer,
                        valueMinor = data.split.wantMinor,
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                    )
                }
            }

            if (data.rows.isNotEmpty()) {
                item(key = "spending-categories-header", contentType = "sectionHeader") {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(Res.string.spending_type_by_category),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(
                    count = data.rows.size,
                    key = { data.rows[it].category.id },
                    contentType = { "category" },
                ) { index ->
                    CategoryClassificationRowItem(
                        row = data.rows[index],
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                        needColor = colors.income,
                        wantColor = colors.transfer,
                    )
                }
            }

            item(key = "spending-bottom-spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/** One legend row: a color dot, the side's name and its amount for the period. */
@Composable
private fun SplitAmountRow(
    label: String,
    dotColor: Color,
    amountColor: Color,
    valueMinor: Long?,
    currency: Currency,
    hideTotal: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(color = dotColor, shape = CircleShape),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = when {
                hideTotal -> HIDDEN_AMOUNT
                valueMinor == null -> "–"
                else -> formatAmountCompact(valueMinor, currency)
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = amountColor,
            textAlign = TextAlign.End,
        )
    }
}

/** A category's NEED and WANT amounts, with an override note when entries were re-classified. */
@Composable
private fun CategoryClassificationRowItem(
    row: CategoryClassificationRow,
    currency: Currency,
    hideTotal: Boolean,
    needColor: Color,
    wantColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = row.category.name, style = MaterialTheme.typography.bodyLarge)
            if (row.category.split.isMixed) {
                Text(
                    text = row.category.split.displayName(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!hideTotal && row.overrideCount > 0) {
                Text(
                    text = stringResource(Res.string.spending_type_overridden, row.overrideCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = amountText(row.needMinor, currency, hideTotal),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = needColor,
            )
            Text(
                text = amountText(row.wantMinor, currency, hideTotal),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = wantColor,
            )
        }
    }
}

@Composable
private fun amountText(valueMinor: Long?, currency: Currency, hideTotal: Boolean): String = when {
    hideTotal -> HIDDEN_AMOUNT
    valueMinor == null -> "–"
    else -> formatAmountCompact(valueMinor, currency)
}
