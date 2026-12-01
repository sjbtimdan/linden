package org.sjbtimdan.linden.domain.money

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.FxRate

class CurrencyConversionTest : StringSpec({
    val chfUsdRate = listOf(FxRate(Currency.CHF, Currency.USD, 0.8, "2026-08-13"))

    "sumInDefaultMinor totals same-currency groups without rates" {
        sumInDefaultMinor(
            listOf(Currency.CHF to 450L, Currency.CHF to -1_200L),
            Currency.CHF,
            emptyList(),
        ) shouldBe -750L
    }

    "sumInDefaultMinor converts foreign groups via the stored rate" {
        sumInDefaultMinor(
            listOf(Currency.CHF to 1_000L, Currency.USD to 800L),
            Currency.CHF,
            chfUsdRate,
        ) shouldBe 2_000L
    }

    "sumInDefaultMinor is null when a foreign group has no rate" {
        sumInDefaultMinor(
            listOf(Currency.CHF to 100L, Currency.EUR to 200L),
            Currency.CHF,
            chfUsdRate,
        ) shouldBe null
    }

    "sumInDefaultMinor of no groups is zero" {
        sumInDefaultMinor(emptyList(), Currency.CHF, emptyList()) shouldBe 0L
    }

    "sumInDefaultMinor delegates its map overload to the list form" {
        sumInDefaultMinor(
            mapOf(Currency.CHF to 1_000L, Currency.USD to 800L),
            Currency.CHF,
            chfUsdRate,
        ) shouldBe 2_000L
        sumInDefaultMinor(emptyMap(), Currency.CHF, emptyList()) shouldBe 0L
    }

    "ratesByQuote scales each rate to integer micro-units" {
        ratesByQuote(
            listOf(
                FxRate(Currency.CHF, Currency.EUR, 1.0669, "2026-08-13"),
                FxRate(Currency.CHF, Currency.USD, 0.8, "2026-08-13"),
            ),
            Currency.CHF,
        ) shouldBe mapOf(Currency.EUR to 1_066_900L, Currency.USD to 800_000L)
    }

    "toDefaultMinor divides exactly and rounds half up" {
        val rates = ratesByQuote(listOf(FxRate(Currency.CHF, Currency.EUR, 1.1, "2026-08-13")), Currency.CHF)
        toDefaultMinor(5_000, Currency.EUR, Currency.CHF, rates) shouldBe 4_545
    }

    "toDefaultMinor rounds a negative amount towards positive infinity" {
        val rates = ratesByQuote(listOf(FxRate(Currency.CHF, Currency.EUR, 1.1, "2026-08-13")), Currency.CHF)
        toDefaultMinor(-5_000, Currency.EUR, Currency.CHF, rates) shouldBe -4_545
    }

    "toDefaultMinor passes same-currency amounts through without a rate" {
        toDefaultMinor(450, Currency.CHF, Currency.CHF, emptyMap()) shouldBe 450
    }

    "toDefaultMinor is null for a currency without a rate" {
        toDefaultMinor(100, Currency.USD, Currency.CHF, emptyMap()) shouldBe null
    }
})
