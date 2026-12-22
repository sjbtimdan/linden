package org.sjbtimdan.linden.ui.spendingtype

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.HideEntryTotalSetting
import org.sjbtimdan.linden.data.RatesFlowProvider
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.domain.ledger.CategoryClassificationRow
import org.sjbtimdan.linden.domain.ledger.ClassificationSplit
import org.sjbtimdan.linden.domain.ledger.categoryClassificationRows
import org.sjbtimdan.linden.domain.ledger.classificationSplit
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.dayIn
import org.sjbtimdan.linden.time.AppClock
import org.sjbtimdan.linden.ui.AppViewModel
import org.sjbtimdan.linden.ui.ledger.LedgerPeriod
import org.sjbtimdan.linden.ui.ledger.PeriodSelection
import org.sjbtimdan.linden.ui.ledger.nextAnchor
import org.sjbtimdan.linden.ui.ledger.previousAnchor
import org.sjbtimdan.linden.ui.ledger.windowEnd
import org.sjbtimdan.linden.ui.ledger.windowStart
import org.sjbtimdan.linden.util.FlowPolicy

/** The period's NEED/WANT split plus each category's contribution to it. */
@Immutable
data class SpendingTypeData(
    val split: ClassificationSplit,
    val rows: List<CategoryClassificationRow>,
)

/**
 * NEED/WANT split of the selected period. Entries dated after today never
 * count, matching the ledger's "nothing in the future" rule; the period and
 * its anchor navigate like the ledger's, with "All" spanning everything up to
 * today.
 */
class SpendingTypeViewModel(
    entryDao: EntryDao,
    settingsDao: SettingsDao,
    private val ratesProvider: RatesFlowProvider,
    allEntries: StateFlow<List<Entry>>,
    initialHideEntryTotal: Boolean = false,
    private val clock: AppClock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
) : AppViewModel(logger, flowPolicy) {
    /** The currency totals are displayed in, from the settings. */
    val defaultCurrency: StateFlow<Currency> = ratesProvider.defaultCurrency

    /** Whether totals are masked by the "Hide totals" setting. */
    val hideTotal: StateFlow<Boolean> =
        HideEntryTotalSetting(settingsDao, initialHideEntryTotal, viewModelScope, appLogger).state

    /** Whether any entry exists at all — drives the screen's no-data hint. */
    val hasEntries: StateFlow<Boolean> = entryDao.entryExists().stateFlow(false)

    private val _selection = MutableStateFlow(PeriodSelection(LedgerPeriod.Month, currentMonthStart(today())))
    val selection: StateFlow<PeriodSelection> = _selection.asStateFlow()

    /** The selected period's split and per-category rows, recomputed reactively. */
    val data: StateFlow<SpendingTypeData> = combine(
        allEntries,
        ratesProvider.defaultCurrency,
        ratesProvider.rates,
        _selection,
    ) { entries, currency, rates, selection ->
        val today = today()
        val start = selection.period.windowStart(selection.anchor)
        val end = selection.period.windowEnd(selection.anchor)?.let { minOf(it, today) } ?: today
        val inPeriod = entries.filter { entry ->
            val day = entry.dayIn(zone)
            (start == null || day >= start) && day <= end
        }
        SpendingTypeData(
            split = classificationSplit(inPeriod, currency, rates),
            rows = categoryClassificationRows(inPeriod, currency, rates),
        )
    }.flowOn(computationDispatcher)
        .stateFlow(SpendingTypeData(ClassificationSplit(needMinor = 0L, wantMinor = 0L), emptyList()))

    fun setPeriod(period: LedgerPeriod) = _selection.update { it.copy(period = period) }

    fun goToPreviousPeriod() = _selection.update { it.copy(anchor = it.period.previousAnchor(it.anchor)) }

    fun goToNextPeriod() = _selection.update { it.copy(anchor = it.period.nextAnchor(it.anchor)) }

    /** Re-anchors the shown period to the one containing today, keeping its granularity. */
    fun goToToday() = _selection.update { it.copy(anchor = today()) }

    /** Today in [zone], re-read on every call. */
    fun today(): LocalDate = clock.todayIn(zone)
}

private fun currentMonthStart(date: LocalDate): LocalDate = LocalDate(date.year, date.month.number, 1)
