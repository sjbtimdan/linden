package org.sjbtimdan.linden.ui.ledger

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Currency

class TotalFormatTest : StringSpec({
    "formatTotal prefixes a minus sign and appends the symbol" {
        val formatted = formatTotal(-1_230, Currency.CHF)
        formatted.startsWith("− ") shouldBe true
        formatted.endsWith(" CHF") shouldBe true
    }

    "formatTotal prefixes a plus sign for positive totals" {
        val formatted = formatTotal(1_230, Currency.CHF)
        formatted.startsWith("+ ") shouldBe true
        formatted.endsWith(" CHF") shouldBe true
    }

    "formatTotal has no sign for zero" {
        val formatted = formatTotal(0, Currency.CHF)
        formatted.startsWith("+ ") shouldBe false
        formatted.startsWith("− ") shouldBe false
        formatted.endsWith(" CHF") shouldBe true
    }
})
