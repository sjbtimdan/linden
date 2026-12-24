package org.sjbtimdan.linden.ui.ledger

import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.ui.entry.formatAmountCompact
import kotlin.math.abs

/** Formats [minor] as a signed amount with currency symbol, e.g. "− 12.30 CHF". */
fun formatTotal(minor: Long, currency: Currency): String {
    val sign = when {
        minor < 0 -> "− "
        minor > 0 -> "+ "
        else -> ""
    }
    return "$sign${formatAmountCompact(abs(minor), currency.decimalDigits)} ${currency.symbol}"
}

/** Formats a spending amount as a negative signed total, e.g. "− 12.30 CHF". */
fun formatSpending(minor: Long, currency: Currency): String = formatTotal(-abs(minor), currency)
