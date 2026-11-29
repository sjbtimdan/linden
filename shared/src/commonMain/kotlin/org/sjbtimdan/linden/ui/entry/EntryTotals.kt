package org.sjbtimdan.linden.ui.entry

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.domain.accounts.accountBalancesAtEnd
import org.sjbtimdan.linden.domain.accounts.accountTotalMinor
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.model.TransferEntry
import org.sjbtimdan.linden.time.AppClock
import org.sjbtimdan.linden.ui.insights.PaceForecast
import org.sjbtimdan.linden.util.FlowPolicy
import org.sjbtimdan.linden.util.stateFlow
import org.sjbtimdan.linden.ui.insights.paceForecast as computePaceForecast

/**
 * Read-only totals and forecasts for the entry screen: the balance across the
 * visible accounts, the current month's pace, the pace after the in-progress
 * draft is saved, and the rates warning. Kept out of [EntryPointViewModel] so the
 * flow composition and its currency conversion can be read without the draft's
 * mutation surface.
 */
internal class EntryTotals(
    allEntries: StateFlow<List<Entry>>,
    visibleAccounts: StateFlow<List<Account>>,
    draft: StateFlow<EntryDraft?>,
    defaultCurrency: StateFlow<Currency>,
    rates: StateFlow<List<FxRate>>,
    ratesSeen: Flow<Boolean>,
    private val clock: AppClock,
    private val zone: TimeZone,
    scope: CoroutineScope,
    private val policy: FlowPolicy,
) {
    /**
     * Total across all visible accounts in the default currency: initial balances plus
     * the net of all entries dated on or before today (future entries never count).
     * Hidden accounts never count. Null while a foreign currency has no stored rate.
     */
    val totalMinor: StateFlow<Long?> = combine(
        allEntries,
        visibleAccounts,
        defaultCurrency,
        rates,
    ) { entries, accounts, currency, rates ->
        accountTotalMinor(
            accountBalancesAtEnd(entries, clock.todayIn(zone), accounts, zone),
            currency,
            rates,
        )
    }.flowOn(policy.computationDispatcher)
        .stateFlow(scope, null, policy.started)

    /** Current-month expense pace in the default currency; null until enough history. */
    val paceForecast: StateFlow<PaceForecast?> = combine(
        allEntries,
        defaultCurrency,
        rates,
    ) { entries, currency, rates ->
        computePaceForecast(entries, clock.todayIn(zone), currency, rates, zone)
    }.flowOn(policy.computationDispatcher)
        .stateFlow(scope, null, policy.started)

    /** Pace after the draft expense is saved; null unless it is a new expense with an account. */
    val paceAfterThis: StateFlow<PaceAfterThis?> = combine(
        paceForecast,
        draft,
        visibleAccounts,
        defaultCurrency,
        rates,
    ) { forecast, state, accounts, currency, rates ->
        paceAfterThisFor(forecast, state, accounts, currency, rates)
    }.stateFlow(scope, null, policy.started)

    /** True once at least one entry exists; the hero card stays hidden until then. */
    val hasEntries: StateFlow<Boolean> = allEntries.map { it.isNotEmpty() }.stateFlow(scope, false, policy.started)

    /**
     * Whether the Entry tab may show the rates warning: the user either has entries
     * spanning 2+ currencies (so FX rates matter) or has opened the Rates screen.
     */
    val showRatesWarning: StateFlow<Boolean> = combine(
        allEntries.map { entries -> entries.flatMap { it.currencies() }.distinct().size > 1 },
        ratesSeen,
    ) { multiCurrency, ratesSeen -> multiCurrency || ratesSeen }.stateFlow(scope, false, policy.started)
}

/** Currencies an entry touches; transfers involve both accounts. */
private fun Entry.currencies(): List<Currency> = when (this) {
    is TransferEntry -> listOf(account.currency, toAccount.currency)
    else -> listOf(account.currency)
}
