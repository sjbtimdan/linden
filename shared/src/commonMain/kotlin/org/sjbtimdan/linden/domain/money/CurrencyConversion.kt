package org.sjbtimdan.linden.domain.money

import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.FxRate
import kotlin.math.roundToLong

/**
 * Rates are quoted with up to six decimal places, so each is scaled by 10^6 and
 * kept as an integer. Money stays in integer minor units end-to-end: conversion
 * is exact integer division with rounding, never floating point.
 */
private const val RATE_SCALE = 1_000_000L

/**
 * Rates that convert from [base] to each quote currency, indexed by quote
 * currency and scaled by RATE_SCALE. A rate from [base] maps the quote's value
 * into the base currency.
 */
internal fun ratesByQuote(rates: List<FxRate>, base: Currency): Map<Currency, Long> =
    rates.filter { it.baseCurrency == base }
        .associate { it.quoteCurrency to (it.rate * RATE_SCALE).roundToLong() }

/**
 * Converts [amount] from [from] into [defaultCurrency] minor units using
 * [ratesByQuote]. The amount is scaled by RATE_SCALE and divided by the scaled
 * rate, rounding to the nearest minor unit (half towards positive infinity,
 * matching [kotlin.math.roundToLong]). Same-currency amounts pass through
 * unchanged; null when the source currency has no stored rate.
 */
internal fun toDefaultMinor(
    amount: Long,
    from: Currency,
    defaultCurrency: Currency,
    ratesByQuote: Map<Currency, Long>,
): Long? {
    if (from == defaultCurrency) return amount
    val scaledRate = ratesByQuote[from] ?: return null
    return divideRoundHalfUp(amount * RATE_SCALE, scaledRate)
}

/**
 * Rounds [numerator] / [denominator] to the nearest integer, breaking ties
 * towards positive infinity (the same tie-breaking as [kotlin.math.roundToLong]).
 * [denominator] must be positive.
 */
private fun divideRoundHalfUp(numerator: Long, denominator: Long): Long {
    val quotient = numerator / denominator
    val remainder = numerator % denominator
    return when {
        remainder >= 0 && remainder * 2 >= denominator -> quotient + 1
        remainder < 0 && -remainder * 2 > denominator -> quotient - 1
        else -> quotient
    }
}

/**
 * Sums [groups] (amounts in their source currencies) converted to [defaultCurrency]
 * minor units. Every group is converted separately, so its rounding happens once.
 * Returns null when a source currency has no stored rate against the default
 * currency, since the total would be incomplete.
 */
internal fun sumInDefaultMinor(
    groups: Collection<Pair<Currency, Long>>,
    defaultCurrency: Currency,
    rates: List<FxRate>,
): Long? {
    val ratesByQuote = ratesByQuote(rates, defaultCurrency)
    var total = 0L
    for ((from, amount) in groups) {
        val converted = toDefaultMinor(amount, from, defaultCurrency, ratesByQuote)
            ?: return null
        total += converted
    }
    return total
}

/** [sumInDefaultMinor] over currency-keyed sums, converting each currency once. */
internal fun sumInDefaultMinor(sums: Map<Currency, Long>, defaultCurrency: Currency, rates: List<FxRate>): Long? =
    sumInDefaultMinor(sums.toList(), defaultCurrency, rates)
