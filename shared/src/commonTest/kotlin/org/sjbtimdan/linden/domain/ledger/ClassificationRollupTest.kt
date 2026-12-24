package org.sjbtimdan.linden.domain.ledger

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.model.TransferEntry

private val main = Account(1, "Main", Currency.CHF)
private val groceries = Category(1, "Groceries", CategoryType.Expense, split = CategorySplit.MostlyNeed)
private val funCategory = Category(2, "Fun", CategoryType.Expense, split = CategorySplit.AlwaysWant)
private val salary = Category(3, "Salary", CategoryType.Income)
private val savings = Account(2, "Savings", Currency.CHF)

private fun expense(category: Category, amount: Long, override: CategorySplit? = null) =
    ExpenseEntry(0, category, null, main, amount, classificationOverride = override)

private fun income(category: Category, amount: Long) = IncomeEntry(0, category, null, main, amount)

class ClassificationRollupTest : StringSpec({

    "the split divides an amount by the category's need percent, summing exactly" {
        CategorySplit.AlwaysWant.split(450) shouldBe (0L to 450L)
        CategorySplit.AlwaysNeed.split(450) shouldBe (450L to 0L)
        CategorySplit.FiftyFifty.split(450) shouldBe (225L to 225L)
        CategorySplit.MostlyNeed.split(450) shouldBe (338L to 112L)
        CategorySplit.MostlyWant.split(450) shouldBe (113L to 337L)
        // Odd amounts still sum to the original.
        val (n, w) = CategorySplit.FiftyFifty.split(1)
        n + w shouldBe 1L
    }

    "the split sums expenses by their category split in minor units" {
        val split = classificationSplit(
            listOf(
                expense(groceries, 400), // MostlyNeed: 300 need, 100 want
                expense(funCategory, 300), // AlwaysWant: 0 need, 300 want
            ),
            Currency.CHF,
            emptyList(),
        )

        split.needMinor shouldBe 300L
        split.wantMinor shouldBe 400L
        split.totalMinor shouldBe 700L
    }

    "an override sends the whole amount to that side" {
        val split = classificationSplit(
            listOf(
                expense(funCategory, 300, CategorySplit.AlwaysNeed),
                expense(groceries, 400, CategorySplit.AlwaysWant),
            ),
            Currency.CHF,
            emptyList(),
        )

        split.needMinor shouldBe 300L
        split.wantMinor shouldBe 400L
    }

    "income and transfers never contribute to the split" {
        val split = classificationSplit(
            listOf(
                expense(groceries, 400),
                income(salary, 5_000),
                TransferEntry(0, null, null, main, 1_000, toAccount = savings, toAmount = null),
            ),
            Currency.CHF,
            emptyList(),
        )

        split.needMinor shouldBe 300L
        split.wantMinor shouldBe 100L
    }

    "an empty period totals zero on both sides" {
        val split = classificationSplit(emptyList(), Currency.CHF, emptyList())

        split.needMinor shouldBe 0L
        split.wantMinor shouldBe 0L
        split.totalMinor shouldBe 0L
    }

    "a currency without a stored rate makes its side incomplete" {
        val eur = Account(3, "EUR account", Currency.EUR)
        val entry = ExpenseEntry(0, funCategory, null, eur, 100)

        val split = classificationSplit(listOf(entry), Currency.CHF, emptyList())

        split.needMinor shouldBe 0L
        split.wantMinor shouldBe null
        split.totalMinor shouldBe null
    }

    "a stored rate converts foreign spending once per classification" {
        val eur = Account(3, "EUR account", Currency.EUR)
        val rates = listOf(FxRate(Currency.CHF, Currency.EUR, 0.5, "2026-12-22"))
        val split = classificationSplit(
            listOf(
                ExpenseEntry(0, groceries, null, eur, 100),
                ExpenseEntry(0, funCategory, null, eur, 100),
            ),
            Currency.CHF,
            rates,
        )

        split.needMinor shouldBe 150L
        split.wantMinor shouldBe 250L
    }

    "category rows split each category and count entries and overrides" {
        val rows = categoryClassificationRows(
            listOf(
                expense(groceries, 400), // MostlyNeed, no override
                expense(funCategory, 300), // AlwaysWant, no override
                expense(funCategory, 100, CategorySplit.AlwaysNeed), // overridden
                income(salary, 5_000),
            ),
            Currency.CHF,
            emptyList(),
        )

        rows shouldHaveSize 2
        val funRow = rows.first { it.category.id == funCategory.id }
        funRow.needMinor shouldBe 100L
        funRow.wantMinor shouldBe 300L
        funRow.entryCount shouldBe 2
        funRow.overrideCount shouldBe 1
        val groceryRow = rows.first { it.category.id == groceries.id }
        groceryRow.needMinor shouldBe 300L
        groceryRow.wantMinor shouldBe 100L
        groceryRow.entryCount shouldBe 1
        groceryRow.overrideCount shouldBe 0
    }

    "categories without expenses never appear" {
        categoryClassificationRows(listOf(income(salary, 5_000)), Currency.CHF, emptyList()).shouldBeEmpty()
    }

    "the breakdown reconciles essentials, wants, income and the essentials-only surplus" {
        val breakdown = essentialBreakdown(
            listOf(
                expense(groceries, 400), // MostlyNeed: 300 need, 100 want
                expense(funCategory, 300), // AlwaysWant: 0 need, 300 want
                income(salary, 5_000),
                TransferEntry(0, null, null, main, 1_000, toAccount = savings, toAmount = null),
            ),
            Currency.CHF,
            emptyList(),
        )

        breakdown.essentialMinor shouldBe 300L
        breakdown.wantMinor shouldBe 400L
        breakdown.expenseMinor shouldBe 700L
        breakdown.incomeMinor shouldBe 5_000L
        breakdown.netMinor shouldBe 4_300L
        breakdown.essentialsOnlySurplusMinor shouldBe 4_700L
    }

    "a missing rate leaves the affected breakdown totals null" {
        val eur = Account(3, "EUR account", Currency.EUR)
        val breakdown = essentialBreakdown(
            listOf(ExpenseEntry(0, funCategory, null, eur, 100)),
            Currency.CHF,
            emptyList(),
        )

        breakdown.essentialMinor shouldBe 0L
        breakdown.wantMinor shouldBe null
        breakdown.expenseMinor shouldBe null
        breakdown.incomeMinor shouldBe 0L
        breakdown.netMinor shouldBe null
        breakdown.essentialsOnlySurplusMinor shouldBe 0L
    }
})
