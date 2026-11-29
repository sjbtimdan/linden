package org.sjbtimdan.linden.ui

import org.sjbtimdan.linden.model.Currency

/**
 * Suggests a default currency for a fresh install from the device's locale tag
 * (`en-US`, `zh-Hans-CN`, `in-ID`, …). The region wins over the language, so a
 * Japanese device set to Switzerland starts in CHF. Unsupported regions fall
 * back to a language hint for the unambiguous ones, then to CHF — the app's
 * historical default. The suggestion is only a pre-selection; the wizard's
 * currency chips stay authoritative.
 */
internal fun suggestedCurrency(localeTag: String): Currency {
    val parts = localeTag.split('-')
    val language = parts.firstOrNull()?.lowercase().orEmpty()
    val region = if (parts.size > 1) parts.last().uppercase() else ""
    return when (region) {
        "US" -> Currency.USD
        "GB" -> Currency.GBP
        "CH" -> Currency.CHF
        "CN" -> Currency.CNY
        "HK" -> Currency.HKD
        "SG" -> Currency.SGD
        "JP" -> Currency.JPY
        "IN" -> Currency.INR
        "ID" -> Currency.IDR
        in EUROZONE_REGIONS -> Currency.EUR
        else -> currencyForLanguage(language)
    }
}

private val EUROZONE_REGIONS = setOf(
    "AT", "BE", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE",
    "IT", "LV", "LT", "LU", "MT", "NL", "PT", "SK", "SI", "ES",
)

private fun currencyForLanguage(language: String): Currency = when (language) {
    "ja" -> Currency.JPY
    "zh" -> Currency.CNY
    "id", "in" -> Currency.IDR
    "hi" -> Currency.INR
    else -> Currency.CHF
}
