package org.sjbtimdan.linden.ui

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.data.AccountSeed
import org.sjbtimdan.linden.model.Currency

class FirstRunAccountsTest : StringSpec({

    "the two presets start unnamed in currency and with an empty balance" {
        defaultAccountDrafts("Current Account", "Savings Account") shouldBe listOf(
            AccountDraft("Current Account", null, ""),
            AccountDraft("Savings Account", null, ""),
        )
    }

    "drafts without an explicit currency use the wizard's default currency" {
        listOf(AccountDraft("Cash", null, "")).toAccountSeeds(Currency.EUR) shouldBe
            listOf(AccountSeed("Cash", Currency.EUR, 0))
    }

    "each draft can override the currency and the opening balance" {
        val drafts = listOf(
            AccountDraft("Everyday", Currency.JPY, "12,500"),
            AccountDraft("Savings", Currency.USD, "2.50"),
        )

        drafts.toAccountSeeds(Currency.CHF) shouldBe listOf(
            AccountSeed("Everyday", Currency.JPY, 1_250_000),
            AccountSeed("Savings", Currency.USD, 250),
        )
    }

    "a blank or invalid opening balance seeds a zero balance" {
        val drafts = listOf(
            AccountDraft("Cash", null, ""),
            AccountDraft("Wallet", null, "not an amount"),
        )

        drafts.toAccountSeeds(Currency.CHF).map { it.initialBalance } shouldBe listOf(0L, 0L)
    }

    "a zero-decimal currency drops a fractional opening balance" {
        listOf(AccountDraft("Cash", Currency.IDR, "1000.50"))
            .toAccountSeeds(Currency.IDR)
            .first()
            .initialBalance shouldBe 0
    }

    "validation requires a name and a balance the currency can parse" {
        listOf(AccountDraft("Cash", null, "")).isValidForSetup(Currency.CHF) shouldBe true
        listOf(AccountDraft("Cash", Currency.JPY, "1,000")).isValidForSetup(Currency.CHF) shouldBe true
        listOf(AccountDraft("Cash", Currency.JPY, "1000.50")).isValidForSetup(Currency.CHF) shouldBe false
        listOf(AccountDraft(" ", null, "")).isValidForSetup(Currency.CHF) shouldBe false
        emptyList<AccountDraft>().isValidForSetup(Currency.CHF) shouldBe false
    }

    "the saver encoding round-trips names, explicit currencies and half-typed balances" {
        val drafts = listOf(
            AccountDraft("Everyday", Currency.JPY, "1,25"),
            AccountDraft("Savings", null, ""),
        )

        drafts.flatten().toAccountDrafts() shouldBe drafts
    }
})
