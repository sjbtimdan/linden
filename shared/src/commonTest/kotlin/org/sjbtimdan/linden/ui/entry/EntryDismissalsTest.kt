package org.sjbtimdan.linden.ui.entry

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.predictions.RecurrenceCadence
import org.sjbtimdan.linden.predictions.UpcomingRecurring
import org.sjbtimdan.linden.time.TEST_NOW

class EntryDismissalsTest : StringSpec({
    val account = Account(1, "Cash", Currency.CHF)
    val groceries = Category(1, "Groceries", CategoryType.Expense)
    val rent = UpcomingRecurring(
        entry = ExpenseEntry(
            7,
            groceries,
            "Rent",
            account,
            120_000,
            createdAt = TEST_NOW,
            createdZone = TimeZone.UTC,
        ),
        cadence = RecurrenceCadence.Monthly,
        nextDue = TEST_NOW,
    )

    "dismiss hides the bill through the suppression hook and offers undo" {
        val suppressed = mutableListOf<String>()
        val dismissals = EntryDismissals(onDismissed = suppressed::add, onRestored = {})

        dismissals.dismiss(rent)

        suppressed shouldBe listOf("Rent")
        dismissals.lastDismissed.value shouldBe "Rent"
    }

    "undo restores the bill and clears the offer" {
        val restored = mutableListOf<String>()
        val dismissals = EntryDismissals(onDismissed = {}, onRestored = restored::add)
        dismissals.dismiss(rent)

        dismissals.undo()

        restored shouldBe listOf("Rent")
        dismissals.lastDismissed.value shouldBe null
    }

    "clear drops the offer without restoring the bill" {
        val restored = mutableListOf<String>()
        val dismissals = EntryDismissals(onDismissed = {}, onRestored = restored::add)
        dismissals.dismiss(rent)

        dismissals.clear()

        restored shouldBe emptyList()
        dismissals.lastDismissed.value shouldBe null
    }

    "undo without a dismissal does nothing" {
        val restored = mutableListOf<String>()
        val dismissals = EntryDismissals(onDismissed = {}, onRestored = restored::add)

        dismissals.undo()

        restored shouldBe emptyList()
    }
})
