package org.sjbtimdan.linden.ui.entry

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.model.TransferEntry
import org.sjbtimdan.linden.time.FakeClock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val main = Account(1, "Main", Currency.CHF)
private val savingsEur = Account(2, "Savings", Currency.EUR)
private val savingsChf = Account(3, "Savings", Currency.CHF)
private val accounts = listOf(main, savingsEur, savingsChf)
private val groceries = Category(1, "Groceries", CategoryType.Expense)
private val salary = Category(2, "Salary", CategoryType.Income)
private val categories = listOf(groceries, salary)
private val createdAt = Instant.fromEpochMilliseconds(1_000)
private val createdZone = TimeZone.UTC

private fun draft(
    type: EntryType = EntryType.Expense,
    amountText: String = "10.00",
    categoryId: Long? = groceries.id,
    accountId: Long? = main.id,
    toAccountId: Long? = null,
    toAmountText: String = "",
    description: String = "",
    editing: Entry? = null,
    classificationOverride: CategoryClassification? = null,
): EntryDraft = EntryDraft(
    editing = editing,
    type = type,
    amountText = amountText,
    categoryId = categoryId,
    accountId = accountId,
    toAccountId = toAccountId,
    toAmountText = toAmountText,
    description = description,
    createdAt = createdAt,
    createdZone = createdZone,
    classificationOverride = classificationOverride,
)

class EntryDraftTest : StringSpec({

    "expense and income drafts are valid with amount, account, and category" {
        draft().isValid(accounts) shouldBe true
        draft(type = EntryType.Income, categoryId = salary.id).isValid(accounts) shouldBe true
    }

    "missing or non-positive amounts are invalid" {
        draft(amountText = "").isValid(accounts) shouldBe false
        draft(amountText = "abc").isValid(accounts) shouldBe false
        draft(amountText = "0").isValid(accounts) shouldBe false
        draft(amountText = "-5").isValid(accounts) shouldBe false
    }

    "expense and income drafts require an account and a category" {
        draft(accountId = null).isValid(accounts) shouldBe false
        draft(categoryId = null).isValid(accounts) shouldBe false
        draft(type = EntryType.Income, categoryId = null).isValid(accounts) shouldBe false
    }

    "expense and income drafts require the referenced account to exist" {
        draft(accountId = 99).isValid(accounts) shouldBe false
        draft(accountId = 99).firstMissingRequirement(accounts) shouldBe MissingRequirement.ACCOUNT
        draft(type = EntryType.Income, categoryId = salary.id, accountId = 99)
            .isValid(accounts) shouldBe false
        draft(type = EntryType.Income, categoryId = salary.id, accountId = 99)
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.ACCOUNT
    }

    "same-currency transfers are valid without a received amount" {
        draft(
            type = EntryType.Transfer,
            toAccountId = savingsChf.id,
            toAmountText = "",
        ).isValid(accounts) shouldBe true
    }

    "cross-currency transfers require a positive received amount" {
        val base = draft(type = EntryType.Transfer, toAccountId = savingsEur.id)
        base.copy(toAmountText = "").isValid(accounts) shouldBe false
        base.copy(toAmountText = "0").isValid(accounts) shouldBe false
        base.copy(toAmountText = "9.50").isValid(accounts) shouldBe true
    }

    "a transfer to the same account is invalid" {
        draft(type = EntryType.Transfer, toAccountId = main.id, toAmountText = "9.50")
            .isValid(accounts) shouldBe false
    }

    "transfers require both accounts to exist" {
        draft(type = EntryType.Transfer, toAccountId = null).isValid(accounts) shouldBe false
        draft(type = EntryType.Transfer, toAccountId = 99).isValid(accounts) shouldBe false
        draft(type = EntryType.Transfer, accountId = 99, toAccountId = savingsChf.id)
            .isValid(accounts) shouldBe false
    }

    "firstMissingRequirement names the first missing field of an expense in form order" {
        draft(amountText = "").firstMissingRequirement(accounts) shouldBe MissingRequirement.AMOUNT
        // Category sits above Account in the form, so it is named first.
        draft(accountId = null, categoryId = null).firstMissingRequirement(accounts) shouldBe
            MissingRequirement.CATEGORY
        draft(accountId = null).firstMissingRequirement(accounts) shouldBe MissingRequirement.ACCOUNT
        draft(categoryId = null).firstMissingRequirement(accounts) shouldBe MissingRequirement.CATEGORY
        // An account hidden or deleted while the draft referenced it blocks saving.
        draft(accountId = 99).firstMissingRequirement(accounts) shouldBe MissingRequirement.ACCOUNT
        draft().firstMissingRequirement(accounts).shouldBeNull()
    }

    "firstMissingRequirement names the missing fields of a transfer in order" {
        draft(type = EntryType.Transfer, amountText = "")
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.AMOUNT
        draft(type = EntryType.Transfer, accountId = null)
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.SOURCE_ACCOUNT
        draft(type = EntryType.Transfer, toAccountId = null)
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.DESTINATION_ACCOUNT
        draft(type = EntryType.Transfer, toAccountId = main.id, toAmountText = "9.50")
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.DIFFERENT_DESTINATION
        draft(type = EntryType.Transfer, toAccountId = savingsEur.id)
            .firstMissingRequirement(accounts) shouldBe MissingRequirement.RECEIVED_AMOUNT
        draft(type = EntryType.Transfer, toAccountId = savingsChf.id)
            .firstMissingRequirement(accounts).shouldBeNull()
    }

    "firstMissingRequirement and isValid agree" {
        val candidates = listOf(
            draft(),
            draft(amountText = "0"),
            draft(type = EntryType.Income, categoryId = null),
            draft(type = EntryType.Transfer, toAccountId = null),
            draft(type = EntryType.Transfer, toAccountId = savingsChf.id),
            draft(type = EntryType.Transfer, toAccountId = savingsEur.id, toAmountText = "9.50"),
            draft(type = EntryType.Transfer, toAccountId = savingsEur.id, toAmountText = ""),
            draft(type = EntryType.Transfer, accountId = 99, toAccountId = savingsChf.id),
            draft(accountId = 99),
            draft(type = EntryType.Income, categoryId = salary.id, accountId = 99),
        )
        candidates.forEach { candidate ->
            candidate.isValid(accounts) shouldBe (candidate.firstMissingRequirement(accounts) == null)
        }
    }

    "expense drafts convert to an expense entry" {
        val entry = draft(amountText = "4.50", description = "  Coffee  ").toEntry(accounts, categories)
        entry shouldBe ExpenseEntry(0, groceries, "Coffee", main, 450, createdAt = createdAt, createdZone = createdZone)
    }

    "income drafts convert to an income entry" {
        val entry = draft(type = EntryType.Income, categoryId = salary.id, description = "Bonus")
            .toEntry(accounts, categories)
        entry shouldBe IncomeEntry(0, salary, "Bonus", main, 1_000, createdAt = createdAt, createdZone = createdZone)
    }

    "editing drafts keep the edited entry's id" {
        val editing = ExpenseEntry(7, groceries, "Old", main, 100)
        val entry = draft(editing = editing).toEntry(accounts, categories)
        entry shouldBe ExpenseEntry(7, groceries, null, main, 1_000, createdAt = createdAt, createdZone = createdZone)
    }

    "blank descriptions convert to null" {
        val entry = draft(description = "   ").toEntry(accounts, categories)
        entry?.description.shouldBeNull()
    }

    "conversion fails when the account is missing" {
        draft(accountId = 99).toEntry(accounts, categories).shouldBeNull()
    }

    "conversion fails when the category is missing" {
        draft(categoryId = 99).toEntry(accounts, categories).shouldBeNull()
    }

    "same-currency transfers store a null received amount" {
        val entry = draft(type = EntryType.Transfer, categoryId = null, toAccountId = savingsChf.id)
            .toEntry(accounts, categories)
        entry shouldBe TransferEntry(
            0, null, null, main, 1_000,
            createdAt = createdAt, createdZone = createdZone,
            toAccount = savingsChf, toAmount = null,
        )
    }

    "cross-currency transfers store the received amount" {
        val entry = draft(
            type = EntryType.Transfer,
            categoryId = null,
            toAccountId = savingsEur.id,
            toAmountText = "9.50",
        ).toEntry(accounts, categories)
        entry shouldBe TransferEntry(
            0, null, null, main, 1_000,
            createdAt = createdAt, createdZone = createdZone,
            toAccount = savingsEur, toAmount = 950,
        )
    }

    "transfer drafts keep the draft's category when converting" {
        val entry = draft(
            type = EntryType.Transfer,
            categoryId = groceries.id,
            toAccountId = savingsChf.id,
        ).toEntry(accounts, categories)
        entry shouldBe TransferEntry(
            0, groceries, null, main, 1_000,
            createdAt = createdAt, createdZone = createdZone,
            toAccount = savingsChf, toAmount = null,
        )
    }

    "conversion fails when the transfer target is missing" {
        draft(type = EntryType.Transfer, toAccountId = 99).toEntry(accounts, categories).shouldBeNull()
    }

    "new drafts start empty" {
        val state = EntryDraft.forNew(clock = FakeClock())
        state.editing shouldBe null
        state.type shouldBe EntryType.Expense
        state.amountText shouldBe ""
        state.categoryId shouldBe null
        state.accountId shouldBe null
        state.toAccountId shouldBe null
        state.toAmountText shouldBe ""
        state.description shouldBe ""
    }

    "new drafts prefill category, account, and description from the previous same-type entry" {
        val previous = ExpenseEntry(7, groceries, "Coffee", main, 450)
        val state = EntryDraft.forNew(EntryType.Expense, previous, clock = FakeClock())
        state.categoryId shouldBe groceries.id
        state.accountId shouldBe main.id
        state.description shouldBe "Coffee"

        val income = IncomeEntry(8, salary, "Salary", main, 50_000)
        val incomeState = EntryDraft.forNew(EntryType.Income, income, clock = FakeClock())
        incomeState.categoryId shouldBe salary.id
        incomeState.accountId shouldBe main.id
        incomeState.description shouldBe "Salary"
    }

    "new transfer drafts prefill accounts but not the category" {
        val previous = TransferEntry(9, null, "Move money", main, 10_000, toAccount = savingsEur, toAmount = 9_500)
        val state = EntryDraft.forNew(EntryType.Transfer, previous, clock = FakeClock())
        state.categoryId shouldBe null
        state.accountId shouldBe main.id
        state.toAccountId shouldBe savingsEur.id
        state.description shouldBe "Move money"
    }

    "new drafts ignore a previous entry of a different type" {
        val previous = ExpenseEntry(7, groceries, "Coffee", main, 450)
        val state = EntryDraft.forNew(EntryType.Income, previous, clock = FakeClock())
        state.categoryId shouldBe null
        state.accountId shouldBe null
        state.description shouldBe ""
    }

    "editing an expense entry round-trips" {
        val entry = ExpenseEntry(7, groceries, "Coffee", main, 450, createdAt = createdAt, createdZone = createdZone)
        val state = EntryDraft.forEdit(entry)
        state.editing shouldBe entry
        state.type shouldBe EntryType.Expense
        state.amountText shouldBe formatAmount(450)
        state.categoryId shouldBe groceries.id
        state.accountId shouldBe main.id
        state.toAccountId shouldBe null
        state.toAmountText shouldBe ""
        state.description shouldBe "Coffee"
    }

    "editing an income entry round-trips" {
        val entry = IncomeEntry(8, salary, "Salary", main, 50_000)
        val state = EntryDraft.forEdit(entry)
        state.type shouldBe EntryType.Income
        state.amountText shouldBe formatAmount(50_000)
        state.categoryId shouldBe salary.id
        state.accountId shouldBe main.id
        state.description shouldBe "Salary"
    }

    "editing a zero-decimal entry pre-fills whole units and round-trips" {
        val tokyo = Account(4, "Tokyo", Currency.JPY)
        val entry = ExpenseEntry(
            10,
            groceries,
            "Ramen",
            tokyo,
            100_000,
            createdAt = createdAt,
            createdZone = createdZone,
        )
        val state = EntryDraft.forEdit(entry)
        state.amountText shouldBe formatAmount(100_000, Currency.JPY.decimalDigits)
        state.amount shouldBe 100_000
    }

    "editing a same-currency transfer shows the sent amount as received and keeps the category" {
        val entry = TransferEntry(9, groceries, null, main, 10_000, toAccount = savingsChf, toAmount = null)
        val state = EntryDraft.forEdit(entry)
        state.type shouldBe EntryType.Transfer
        state.amountText shouldBe formatAmount(10_000)
        state.toAccountId shouldBe savingsChf.id
        state.toAmountText shouldBe formatAmount(10_000)
        state.categoryId shouldBe groceries.id
    }

    "editing a cross-currency transfer shows the received amount" {
        val entry = TransferEntry(9, null, "Top up", main, 10_000, toAccount = savingsEur, toAmount = 9_500)
        val state = EntryDraft.forEdit(entry)
        state.toAccountId shouldBe savingsEur.id
        state.toAmountText shouldBe formatAmount(9_500)
    }

    "editing a transfer with a category round-trips through save" {
        val original = TransferEntry(9, groceries, "Top up", main, 10_000, toAccount = savingsEur, toAmount = 9_500)
        val saved = EntryDraft.forEdit(original).toEntry(accounts, categories)
        saved shouldBe original
    }

    "carryOverCommonFields keeps the common fields but not the type-specific ones" {
        val previous = draft(
            amountText = "12.50",
            description = "Lunch",
            categoryId = groceries.id,
            accountId = main.id,
        ).copy(sourceCaptureId = 7L)
        val fresh = draft(
            type = EntryType.Income,
            amountText = "999.00",
            categoryId = salary.id,
            accountId = savingsChf.id,
            description = "Prefill",
        ).copy(
            createdAt = createdAt + 60.seconds,
            createdZone = TimeZone.of("Europe/Zurich"),
            sourceCaptureId = 3L,
        )

        val carried = fresh.carryOverCommonFields(previous)

        carried.type shouldBe EntryType.Income
        carried.amountText shouldBe "12.50"
        carried.description shouldBe "Lunch"
        carried.createdAt shouldBe previous.createdAt
        carried.createdZone shouldBe previous.createdZone
        carried.categoryId shouldBe salary.id
        carried.accountId shouldBe savingsChf.id
        // The capture the form came from survives a type switch.
        carried.sourceCaptureId shouldBe 7L
    }

    "withType keeps the edited entry and drops a category the new type cannot use" {
        val editing = ExpenseEntry(7, groceries, "Coffee", main, 450, createdAt = createdAt, createdZone = createdZone)

        val flipped = EntryDraft.forEdit(editing).withType(EntryType.Income, categories)

        flipped.editing shouldBe editing
        flipped.type shouldBe EntryType.Income
        flipped.amountText shouldBe formatAmount(450)
        flipped.accountId shouldBe main.id
        flipped.description shouldBe "Coffee"
        flipped.categoryId.shouldBeNull()
    }

    "withType keeps a category both entry types can use" {
        val both = Category(3, "General", CategoryType.Both)
        val state = draft(categoryId = both.id, accountId = main.id)

        val flipped = state.withType(EntryType.Income, listOf(groceries, salary, both))

        flipped.categoryId shouldBe both.id
    }

    "withType keeps the transfer destination only for transfers" {
        val transfer = TransferEntry(9, null, "Move", main, 10_000, toAccount = savingsEur, toAmount = 9_500)

        val flipped = EntryDraft.forEdit(transfer).withType(EntryType.Expense, categories)
        flipped.editing shouldBe transfer
        flipped.type shouldBe EntryType.Expense
        flipped.toAccountId.shouldBeNull()

        val pending = draft(type = EntryType.Expense, toAccountId = savingsEur.id)
            .withType(EntryType.Transfer, categories)
        pending.toAccountId shouldBe savingsEur.id
    }

    "asNewEntry drops the edited entry and re-dates the copy" {
        val editing = IncomeEntry(8, salary, "Coupon", main, 50_000, createdAt = createdAt, createdZone = createdZone)
        val duplicate = EntryDraft.forEdit(editing).asNewEntry(
            now = createdAt + 60.seconds,
            zone = TimeZone.of("Europe/Zurich"),
        )

        duplicate.editing.shouldBeNull()
        duplicate.type shouldBe EntryType.Income
        duplicate.amountText shouldBe formatAmount(50_000)
        duplicate.categoryId shouldBe salary.id
        duplicate.accountId shouldBe main.id
        duplicate.description shouldBe "Coupon"
        duplicate.createdAt shouldBe createdAt + 60.seconds
        duplicate.createdZone shouldBe TimeZone.of("Europe/Zurich")
        duplicate.toEntry(accounts, categories) shouldBe IncomeEntry(
            0,
            salary,
            "Coupon",
            main,
            50_000,
            createdAt = createdAt + 60.seconds,
            createdZone = TimeZone.of("Europe/Zurich"),
        )
    }

    "repeatEntry keeps an entered amount and takes the entry's other fields" {
        val entry = ExpenseEntry(
            7,
            groceries,
            "Coffee",
            main,
            450,
            createdAt = createdAt + 60.seconds,
            createdZone = TimeZone.of("Europe/Zurich"),
        )
        val current = draft(
            amountText = "9.99",
            categoryId = null,
            accountId = savingsChf.id,
            description = "Typed",
        )

        val repeated = current.repeatEntry(entry)

        repeated.amountText shouldBe "9.99"
        repeated.toAmountText shouldBe ""
        repeated.type shouldBe EntryType.Expense
        repeated.categoryId shouldBe groceries.id
        repeated.accountId shouldBe main.id
        repeated.description shouldBe "Coffee"
        repeated.editing.shouldBeNull()
        repeated.createdAt shouldBe createdAt
        repeated.createdZone shouldBe createdZone
    }

    "repeatEntry fills the amount when none has been entered" {
        val entry = ExpenseEntry(
            7,
            groceries,
            "Coffee",
            main,
            450,
            createdAt = createdAt + 60.seconds,
            createdZone = TimeZone.of("Europe/Zurich"),
        )
        val current = draft(amountText = "", accountId = savingsChf.id, description = "Typed")

        val repeated = current.repeatEntry(entry)

        repeated.amountText shouldBe formatAmount(450)
        repeated.categoryId shouldBe groceries.id
        repeated.accountId shouldBe main.id
        repeated.description shouldBe "Coffee"
        repeated.createdAt shouldBe createdAt
        repeated.createdZone shouldBe createdZone
    }

    "repeatEntry keeps the entered transfer amounts as a pair" {
        val transfer = TransferEntry(9, null, "Top up", main, 10_000, toAccount = savingsEur, toAmount = 9_500)
        val current = draft(
            type = EntryType.Transfer,
            amountText = "20.00",
            categoryId = null,
            accountId = savingsEur.id,
            toAccountId = main.id,
            toAmountText = "",
        )

        val repeated = current.repeatEntry(transfer)

        // The entry's received 95.00 does not match the entered sent 20.00,
        // so neither amount is taken from it.
        repeated.amountText shouldBe "20.00"
        repeated.toAmountText shouldBe ""
        repeated.accountId shouldBe main.id
        repeated.toAccountId shouldBe savingsEur.id
        repeated.description shouldBe "Top up"
    }

    "categoriesForType offers expense and income categories where they fit" {
        val both = Category(3, "General", CategoryType.Both)
        val all = listOf(groceries, salary, both)

        categoriesForType(all, EntryType.Expense) shouldBe listOf(groceries, both)
        categoriesForType(all, EntryType.Income) shouldBe listOf(salary, both)
        categoriesForType(all, EntryType.Transfer).shouldBeEmpty()
    }

    "effectiveClassification falls back to the category default" {
        val need = Category(5, "Rent", CategoryType.Expense, defaultClassification = CategoryClassification.Need)
        val all = listOf(groceries, need)

        draft().effectiveClassification(all) shouldBe CategoryClassification.Want
        draft(categoryId = need.id).effectiveClassification(all) shouldBe CategoryClassification.Need
        draft(
            categoryId = need.id,
            classificationOverride = CategoryClassification.Want,
        ).effectiveClassification(all) shouldBe CategoryClassification.Want
        draft(categoryId = null).effectiveClassification(all).shouldBeNull()
    }

    "toggling the classification flips need and want and clears on the category default" {
        val need = Category(5, "Rent", CategoryType.Expense, defaultClassification = CategoryClassification.Need)
        val all = listOf(groceries, need)

        // Want default: flip to Need, then back onto the default clears it.
        draft().toggledClassificationOverride(all) shouldBe CategoryClassification.Need
        draft(
            classificationOverride = CategoryClassification.Need,
        ).toggledClassificationOverride(all).shouldBeNull()

        // Need default: flip to Want, then back onto the default clears it.
        draft(categoryId = need.id).toggledClassificationOverride(all) shouldBe CategoryClassification.Want
        draft(
            categoryId = need.id,
            classificationOverride = CategoryClassification.Want,
        ).toggledClassificationOverride(all).shouldBeNull()
    }

    "an overriding expense stores the override and a matching one does not" {
        val overridden = draft(
            amountText = "4.50",
            classificationOverride = CategoryClassification.Need,
        ).toEntry(accounts, categories) as ExpenseEntry
        overridden.classificationOverride shouldBe CategoryClassification.Need

        val matching = draft(
            amountText = "4.50",
            classificationOverride = CategoryClassification.Want,
        ).toEntry(accounts, categories) as ExpenseEntry
        matching.classificationOverride.shouldBeNull()
    }

    "income drafts never carry a classification override" {
        val entry = draft(
            type = EntryType.Income,
            categoryId = salary.id,
            classificationOverride = CategoryClassification.Need,
        ).toEntry(accounts, categories) as IncomeEntry
        entry.classificationOverride.shouldBeNull()
    }

    "editing an entry with an override round-trips" {
        val entry = ExpenseEntry(
            7,
            groceries,
            "Coffee",
            main,
            450,
            createdAt = createdAt,
            createdZone = createdZone,
            classificationOverride = CategoryClassification.Need,
        )
        val state = EntryDraft.forEdit(entry)
        state.classificationOverride shouldBe CategoryClassification.Need
        state.toEntry(accounts, categories) shouldBe entry
    }

    "withType drops the override when switching away from expenses" {
        draft(classificationOverride = CategoryClassification.Need)
            .withType(EntryType.Income, categories)
            .classificationOverride.shouldBeNull()

        draft(classificationOverride = CategoryClassification.Need)
            .withType(EntryType.Expense, categories)
            .classificationOverride shouldBe CategoryClassification.Need
    }
})
