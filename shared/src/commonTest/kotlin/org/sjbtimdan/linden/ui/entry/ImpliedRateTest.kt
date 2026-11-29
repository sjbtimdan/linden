package org.sjbtimdan.linden.ui.entry

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Currency

class ImpliedRateTest : StringSpec({
    "reads source to destination when the received amount is larger" {
        impliedRate(10_000, 10_736, Currency.CHF, Currency.EUR) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "1.0736")
    }

    "flips the direction when the received amount is smaller" {
        impliedRate(10_736, 10_000, Currency.EUR, Currency.CHF) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "1.0736")
    }

    "keeps a rate of exactly one directional" {
        impliedRate(100, 100, Currency.CHF, Currency.EUR) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "1")
    }

    "trims trailing fraction zeros" {
        impliedRate(10_000, 15_000, Currency.CHF, Currency.EUR) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "1.5")
    }

    "rounds the fourth fraction digit half-up" {
        impliedRate(3, 5, Currency.CHF, Currency.EUR) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "1.6667")
    }

    "rounds a carry across the whole part" {
        impliedRate(200_000, 1_999_990, Currency.CHF, Currency.EUR) shouldBe
            ImpliedRate(Currency.CHF, Currency.EUR, "10")
    }

    "handles large zero-decimal rates" {
        impliedRate(100, 1_900_000, Currency.CHF, Currency.IDR) shouldBe
            ImpliedRate(Currency.CHF, Currency.IDR, "19000")
    }

    "has no rate without two positive amounts" {
        impliedRate(null, 100, Currency.CHF, Currency.EUR).shouldBeNull()
        impliedRate(100, null, Currency.CHF, Currency.EUR).shouldBeNull()
        impliedRate(0, 100, Currency.CHF, Currency.EUR).shouldBeNull()
        impliedRate(100, 0, Currency.CHF, Currency.EUR).shouldBeNull()
        impliedRate(-100, 100, Currency.CHF, Currency.EUR).shouldBeNull()
    }

    "has no rate when both accounts share a currency" {
        impliedRate(100, 100, Currency.CHF, Currency.CHF).shouldBeNull()
    }
})
