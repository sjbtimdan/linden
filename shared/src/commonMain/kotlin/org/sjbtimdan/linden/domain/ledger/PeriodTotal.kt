package org.sjbtimdan.linden.domain.ledger

import org.sjbtimdan.linden.domain.accounts.entryDeltas
import org.sjbtimdan.linden.domain.money.ratesByQuote
import org.sjbtimdan.linden.domain.money.sumInDefaultMinor
import org.sjbtimdan.linden.domain.money.toDefaultMinor
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.FxRate

/**
 * Net total of [entries] (income minus expenses, transfers excluded) converted to
 * [defaultCurrency] minor units. Returns null when a foreign currency has no stored
 * rate against the default currency, since the total would be incomplete.
 */
fun periodTotalMinor(entries: List<Entry>, defaultCurrency: Currency, rates: List<FxRate>): Long? =
    entriesNetInDefaultMinor(entries.filter { it.type != EntryType.Transfer }, defaultCurrency, rates)

/**
 * Net change to a single [account] over [entries] in [defaultCurrency] minor units:
 * income adds and expenses subtract as usual, and transfers count in the direction
 * they move money — out of the account at the sent amount (negative) or into it at
 * the received amount (positive). This is what the total shows while an account
 * filter is active in the ledger, where a transfer is a real change to that
 * account's balance. Returns null when the account's currency has no stored rate
 * against [defaultCurrency], since the total would be incomplete.
 */
fun accountNetInDefaultMinor(
    account: Account,
    entries: List<Entry>,
    defaultCurrency: Currency,
    rates: List<FxRate>,
): Long? {
    val delta = entryDeltas(entries)[account.id] ?: return 0L
    return toDefaultMinor(delta, account.currency, defaultCurrency, ratesByQuote(rates, defaultCurrency))
}

/**
 * Net of [entries] (transfers already excluded) in [defaultCurrency] minor units.
 * Income and expense amounts are summed per currency and converted separately, so the
 * net is exactly the income total plus the expense total, whatever the rounding: the
 * period total, the category totals and the sum of income and expense totals all
 * reconcile. Returns null when a foreign currency has no stored rate against the
 * default currency, since the total would be incomplete.
 */
internal fun entriesNetInDefaultMinor(entries: List<Entry>, defaultCurrency: Currency, rates: List<FxRate>): Long? {
    val (income, expenses) = entries.partition { it.type == EntryType.Income }
    val incomeTotal = sumInDefaultMinor(sumByCurrency(income), defaultCurrency, rates) ?: return null
    val expenseTotal = sumInDefaultMinor(
        sumByCurrency(expenses).map { (currency, amount) -> currency to -amount },
        defaultCurrency,
        rates,
    ) ?: return null
    return incomeTotal + expenseTotal
}

/** [entries] grouped by their entry currency, each group's amounts summed in that currency. */
internal fun sumByCurrency(entries: List<Entry>): List<Pair<Currency, Long>> = entries
    .groupBy { it.account.currency }
    .map { (currency, group) -> currency to group.sumOf { it.amount } }
