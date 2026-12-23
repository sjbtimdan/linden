package org.sjbtimdan.linden.ui.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.ledger_budget_progress
import org.sjbtimdan.linden.resources.ledger_entry_count
import org.sjbtimdan.linden.resources.ledger_uncategorized
import org.sjbtimdan.linden.resources.ledger_without_wants
import org.sjbtimdan.linden.ui.LocalBottomBarContentPadding
import org.sjbtimdan.linden.ui.entry.HIDDEN_AMOUNT
import org.sjbtimdan.linden.ui.entry.formatAmount
import org.sjbtimdan.linden.ui.rememberEntranceComplete
import org.sjbtimdan.linden.ui.staggeredEntrance
import org.sjbtimdan.linden.ui.theme.accentColor
import org.sjbtimdan.linden.ui.theme.lindenCard

/**
 * Category totals at the end of the selected period, or the empty state.
 * [emptyAction] turns the empty state into a guided one: a button pointing at
 * the next step for a brand-new user. [hideAmounts] masks
 * each total and drops the budget progress while "Hide Totals" is on, so the
 * spending amounts behind the mask never leak.
 */
@Composable
fun CategoryTotalsList(
    categories: List<CategoryWithTotal>,
    totalWithoutWants: Long? = null,
    currency: Currency,
    modifier: Modifier,
    hideAmounts: Boolean = false,
    emptyMessage: String,
    emptyAction: EmptyStateAction? = null,
    onCategoryClick: (CategoryWithTotal) -> Unit,
) {
    val essentialLabel = stringResource(Res.string.classification_need)
    val withoutWantsLabel = stringResource(Res.string.ledger_without_wants)

    if (categories.isEmpty()) {
        EmptyState(
            message = emptyMessage,
            modifier = modifier,
            action = emptyAction,
        )
    } else {
        val entranceComplete = rememberEntranceComplete(categories.size)
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(bottom = LocalBottomBarContentPadding.current),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(
                categories,
                key = { _, item -> item.category?.id ?: 0L },
                contentType = { _, _ -> "category" },
            ) { index, item ->
                val categoryName = item.category?.name
                    ?: stringResource(Res.string.ledger_uncategorized)
                val accent = item.category?.let { accentColor(it.name) }
                    ?: MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntrance(index, !entranceComplete)
                        .lindenCard()
                        .clickable(role = Role.Button) { onCategoryClick(item) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val icon = item.category?.icon?.imageVector()
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Text(
                                    text = categoryName.firstOrNull()?.uppercase() ?: "?",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = accent,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = categoryName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                // The quantity selects the plural category; the same value
                                // must be passed again as the %1$d format argument.
                                text = pluralStringResource(Res.plurals.ledger_entry_count, item.count, item.count),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // Needs/wants applies to spending only: an expense category
                            // shows the essential (minimal) amount, but only when a
                            // wants component exists — an all-essential total is already
                            // the minimum, so repeating it would be redundant.
                            val need = item.needMinor
                            val want = item.wantMinor
                            if (!hideAmounts && item.category?.type == CategoryType.Expense && need != null &&
                                want != null && want > 0
                            ) {
                                Text(
                                    text = "$essentialLabel ${formatAmount(need, currency.decimalDigits)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = if (hideAmounts) HIDDEN_AMOUNT else formatTotal(item.total, currency),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    if (!hideAmounts) {
                        item.budget?.let { budget ->
                            Spacer(modifier = Modifier.height(6.dp))
                            BudgetProgressBar(
                                spent = item.total,
                                limit = budget,
                                decimalDigits = currency.decimalDigits,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // The period's spend/surplus with every want cut, shown only while a
            // wants component exists (otherwise it equals the header total).
            if (!hideAmounts && totalWithoutWants != null) {
                item(key = "withoutWants", contentType = "footer") {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = withoutWantsLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatTotal(totalWithoutWants, currency),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BudgetProgressBar(spent: Long, limit: Long, decimalDigits: Int = 2, modifier: Modifier = Modifier) {
    val absoluteSpent = if (spent < 0) -spent else spent
    val fraction = if (limit <= 0) 0f else (absoluteSpent.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
    val overBudget = limit > 0 && absoluteSpent > limit
    val color = when {
        overBudget -> MaterialTheme.colorScheme.error
        fraction >= 0.8f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Column(modifier = modifier) {
        LinearProgressIndicator(
            progress = { fraction },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                Res.string.ledger_budget_progress,
                formatAmount(absoluteSpent, decimalDigits),
                formatAmount(limit, decimalDigits),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
