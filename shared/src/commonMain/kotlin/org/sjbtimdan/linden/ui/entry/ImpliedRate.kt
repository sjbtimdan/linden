package org.sjbtimdan.linden.ui.entry

import org.sjbtimdan.linden.model.Currency

/** A transfer's implied rate, rendered as "1 [base] = [value] [quote]". */
internal data class ImpliedRate(
    val base: Currency,
    val quote: Currency,
    val value: String,
)

private const val RATE_FRACTION_DIGITS = 4

/**
 * The rate implied by sending [sentMinor] of [from] and receiving [receivedMinor]
 * of [to], or null unless both amounts are positive and the currencies differ.
 * The direction always keeps the shown number at or above 1: 100.00 CHF for
 * 107.36 EUR reads "1 CHF = 1.0736 EUR", and the reverse transfer reads the
 * same. Display-only: [ImpliedRate.value] is exact integer long division with
 * trailing zeros trimmed, never floating point.
 */
internal fun impliedRate(sentMinor: Long?, receivedMinor: Long?, from: Currency, to: Currency): ImpliedRate? {
    if (sentMinor == null || receivedMinor == null) return null
    if (sentMinor <= 0 || receivedMinor <= 0) return null
    if (from == to) return null
    return if (receivedMinor >= sentMinor) {
        ImpliedRate(from, to, rateText(receivedMinor, sentMinor))
    } else {
        ImpliedRate(to, from, rateText(sentMinor, receivedMinor))
    }
}

/**
 * [numerator]/[denominator] (numerator is never smaller) as a decimal with at
 * most [RATE_FRACTION_DIGITS] fraction digits, rounded half-up.
 */
private fun rateText(numerator: Long, denominator: Long): String {
    var whole = numerator / denominator
    var remainder = numerator % denominator
    val digits = StringBuilder(RATE_FRACTION_DIGITS)
    repeat(RATE_FRACTION_DIGITS) {
        remainder *= 10
        digits.append(remainder / denominator)
        remainder %= denominator
    }
    // Round half-up on the first dropped digit: 2 * remainder >= denominator,
    // written as a subtraction so the comparison cannot overflow.
    if (remainder >= denominator - remainder) {
        var index = digits.length - 1
        while (index >= 0) {
            if (digits[index] == '9') {
                digits[index] = '0'
                index--
            } else {
                digits[index] = digits[index] + 1
                break
            }
        }
        if (index < 0) whole++
    }
    val fraction = digits.toString().trimEnd('0')
    return if (fraction.isEmpty()) whole.toString() else "$whole.$fraction"
}
