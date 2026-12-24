package org.sjbtimdan.linden.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.classification_want
import org.sjbtimdan.linden.resources.insights_average
import org.sjbtimdan.linden.resources.insights_expenses
import org.sjbtimdan.linden.resources.insights_income
import org.sjbtimdan.linden.resources.insights_net
import org.sjbtimdan.linden.resources.insights_next_period
import org.sjbtimdan.linden.resources.insights_no_entries
import org.sjbtimdan.linden.resources.insights_previous_period
import org.sjbtimdan.linden.resources.insights_vs_previous
import org.sjbtimdan.linden.resources.settings_nav_insights
import org.sjbtimdan.linden.ui.LocalBottomBarContentPadding
import org.sjbtimdan.linden.ui.ScreenHeader
import org.sjbtimdan.linden.ui.entry.HIDDEN_AMOUNT
import org.sjbtimdan.linden.ui.entry.dateLanguage
import org.sjbtimdan.linden.ui.entry.formatAmountCompact
import org.sjbtimdan.linden.ui.entry.platformLocaleTag
import org.sjbtimdan.linden.ui.ledger.formatSpending
import org.sjbtimdan.linden.ui.ledger.formatTotal
import org.sjbtimdan.linden.ui.screenContainer
import org.sjbtimdan.linden.ui.theme.lindenColors

/**
 * Expense and income chart over a rolling 12-month window. The arrows page
 * the window by twelve months (forward up to the current month); tapping a
 * bar inspects that month, whose totals and change against its predecessor
 * show in the header. The chart language follows the app language like every
 * date in Linden.
 */
@Composable
fun InsightsScreen(viewModel: InsightsViewModel, onNavigateBack: () -> Unit) {
    val months by viewModel.months.collectAsState()
    val hasEntries by viewModel.hasEntries.collectAsState()
    val canStepForward by viewModel.canStepForward.collectAsState()
    val defaultCurrency by viewModel.defaultCurrency.collectAsState()
    val hideTotal by viewModel.hideTotal.collectAsState()
    val selectedIndex by viewModel.selectedIndex.collectAsState()
    val breakdown by viewModel.breakdown.collectAsState()
    val language = dateLanguage(platformLocaleTag())
    val colors = lindenColors()

    // -1 (or a stale index after paging or data shrank) selects the window's
    // last month; paging resets the selection to the new window's end.
    val effectiveIndex = if (selectedIndex == -1 || selectedIndex >= months.size) {
        months.lastIndex.coerceAtLeast(0)
    } else {
        selectedIndex
    }

    val selectedMonth = months.getOrNull(effectiveIndex)
    val previousMonth = months.getOrNull(effectiveIndex - 1)
    val delta = selectedMonth?.let { deltaToPrevious(it, previousMonth) }
    val average = averageMonthlyExpense(months)
    val previousMonthLabel = previousMonth?.let { language.monthYearText(it.monthNumber, it.year) }
    val breakdownForMonth = breakdown
    // A horizontal drag pages the window like the arrows: the finger moving
    // right steps back to older months, moving left steps forward again.
    val swipeThresholdPx = with(LocalDensity.current) { PAGE_SWIPE_DISTANCE.toPx() }

    LazyColumn(
        modifier = Modifier.screenContainer(),
        contentPadding = PaddingValues(bottom = LocalBottomBarContentPadding.current),
    ) {
        item(key = "insights-header", contentType = "header") {
            ScreenHeader(
                title = stringResource(Res.string.settings_nav_insights),
                onBack = onNavigateBack,
            )
        }

        if (months.isNotEmpty() && !hasEntries) {
            item(key = "insights-empty", contentType = "empty") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(48.dp))
                    Text(
                        text = stringResource(Res.string.insights_no_entries),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (selectedMonth != null && hasEntries) {
            item(key = "insights-month", contentType = "month") {
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = viewModel::stepBack,
                            modifier = Modifier.testTag("insightsPrevious"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(
                                    Res.string.insights_previous_period,
                                ),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = language.monthYearText(
                                    selectedMonth.monthNumber,
                                    selectedMonth.year,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!hideTotal && delta != null && previousMonth != null) {
                                Text(
                                    text = stringResource(
                                        Res.string.insights_vs_previous,
                                        language.monthYearText(
                                            previousMonth.monthNumber,
                                            previousMonth.year,
                                        ),
                                        formatTotal(delta, defaultCurrency),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!hideTotal && average != null) {
                                Text(
                                    text = stringResource(
                                        Res.string.insights_average,
                                        formatAmountCompact(average, defaultCurrency),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = viewModel::stepForward,
                            enabled = canStepForward,
                            modifier = Modifier.testTag("insightsNext"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = stringResource(
                                    Res.string.insights_next_period,
                                ),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    AmountRow(
                        label = stringResource(Res.string.insights_income),
                        dotColor = colors.income,
                        amountColor = colors.income,
                        valueMinor = selectedMonth.incomeMinor,
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                    )
                    AmountRow(
                        label = stringResource(Res.string.insights_expenses),
                        dotColor = colors.expense,
                        amountColor = colors.expense,
                        valueMinor = selectedMonth.expenseMinor,
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                    )
                    val essentialMinor = selectedMonth.essentialMinor
                    if (essentialMinor != null && (selectedMonth.expenseMinor ?: 0L) > 0L) {
                        EssentialRow(
                            label = stringResource(Res.string.classification_need),
                            valueMinor = essentialMinor,
                            currency = defaultCurrency,
                            hideTotal = hideTotal,
                        )
                    }
                    NetRow(
                        label = stringResource(Res.string.insights_net),
                        incomeMinor = selectedMonth.incomeMinor,
                        expenseMinor = selectedMonth.expenseMinor,
                        currency = defaultCurrency,
                        hideTotal = hideTotal,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            item(key = "insights-chart", contentType = "chart") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(swipeThresholdPx) {
                            var dragTotal = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragTotal = 0f },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragTotal += dragAmount
                                },
                                onDragEnd = {
                                    when (pageSwipeDirection(dragTotal, swipeThresholdPx)) {
                                        -1 -> viewModel.stepBack()
                                        1 -> viewModel.stepForward()
                                    }
                                },
                            )
                        },
                ) {
                    MonthlyTrendChart(
                        bars = monthlyTrendBars(months, language),
                        seriesColors = listOf(colors.income, colors.expense),
                        selectedIndex = effectiveIndex,
                        onSelect = viewModel::selectMonth,
                    )
                }
            }

            item(key = "insights-split-legend", contentType = "legend") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SplitLegendSwatch(colors.expense, stringResource(Res.string.classification_need))
                    SplitLegendSwatch(
                        colors.expense.copy(alpha = 0.3f),
                        stringResource(Res.string.classification_want),
                    )
                }
            }

            // The category rows would leak amounts (and budgets) under the
            // hide-totals mask, so they only render when totals are visible.
            if (!hideTotal && breakdownForMonth != null && !breakdownForMonth.isEmpty) {
                categoryBreakdownItems(
                    breakdown = breakdownForMonth,
                    currency = defaultCurrency,
                    previousMonthLabel = previousMonthLabel,
                )
            }
            item(key = "insights-bottom-spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/** Horizontal drag distance that counts as a page swipe. */
internal val PAGE_SWIPE_DISTANCE = 96.dp

/**
 * Window paging of a horizontal drag once it passed the swipe threshold:
 * -1 pages back to older months (drag to the right), 1 pages forward (drag
 * to the left), 0 when the drag ended short of [thresholdPx].
 */
internal fun pageSwipeDirection(dragTotalPx: Float, thresholdPx: Float): Int = when {
    dragTotalPx >= thresholdPx -> -1
    dragTotalPx <= -thresholdPx -> 1
    else -> 0
}

/** One legend row: a color dot, the series name and its amount for the month. */
@Composable
private fun AmountRow(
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

/**
 * The essential portion of the month's expenses, indented under the Expenses
 * row so it reads as a sub-part rather than a separate series.
 */
@Composable
private fun EssentialRow(label: String, valueMinor: Long?, currency: Currency, hideTotal: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = when {
                hideTotal -> HIDDEN_AMOUNT
                valueMinor == null -> "–"
                else -> formatSpending(valueMinor, currency)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
    }
}

/**
 * The month's net (income minus expenses), signed, without a series dot.
 * Hidden entirely while either side is unknown (missing FX rate).
 */
@Composable
private fun NetRow(label: String, incomeMinor: Long?, expenseMinor: Long?, currency: Currency, hideTotal: Boolean) {
    val income = incomeMinor ?: return
    val expense = expenseMinor ?: return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Aligns the label with the dotted series rows above it.
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = if (hideTotal) HIDDEN_AMOUNT else formatTotal(income - expense, currency),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

/** One legend swatch for the essential/wants split inside the expense bars. */
@Composable
private fun SplitLegendSwatch(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
