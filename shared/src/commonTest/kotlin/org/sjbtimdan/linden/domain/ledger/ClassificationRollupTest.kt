package org.sjbtimdan.linden.domain.ledger

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.model.TransferEntry

private val main = Account(1, "Main", Currency.CHF)
private val groceries = Category(
    1,
    "Groceries",
    CategoryType.Expense,
    defaultClassification = CategoryClassification.Need,
)
private val funCategory = Category(2, "Fun", CategoryType.Expense, defaultClassification = CategoryClassification.Want)
private val salary = Category(3, "Salary", CategoryType.Income)
private val savings = Account(2, "Savings", Currency.CHF)

private fun expense(category: Category, amount: Long, override: CategoryClassification? = null) =
    ExpenseEntry(0, category, null, main, amount, classificationOverride = override)

private fun income(category: Category, amount: Long) = IncomeEntry(0, category, null, main, amount)

class ClassificationRollupTest : StringSpec({

    "effectiveClassification prefers the entry override over the category default" {
        effectiveClassification(expense(funCategory, 100)) shouldBe CategoryClassification.Want
        effectiveClassification(expense(funCategory, 100, CategoryClassification.Need)) shouldBe
            CategoryClassification.Need
        effectiveClassification(expense(groceries, 100, CategoryClassification.Want)) shouldBe
            CategoryClassification.Want
    }

    "the split sums expenses by their effective classification in minor units" {
        val split = classificationSplit(
            listOf(
                expense(groceries, 450), // Need
                expense(groceries, 50), // Need
                expense(funCategory, 300), // Want
                expense(funCategory, 100, CategoryClassification.Need), // overridden to Need
            ),
            Currency.CHF,
            emptyList(),
        )

        split.needMinor shouldBe 600L
        split.wantMinor shouldBe 300L
        split.totalMinor shouldBe 900L
    }

    "income and transfers never contribute to the split" {
        val split = classificationSplit(
            listOf(
                expense(groceries, 450),
                income(salary, 5_000),
                TransferEntry(0, null, null, main, 1_000, toAccount = savings, toAmount = null),
            ),
            Currency.CHF,
            emptyList(),
        )

        split.needMinor shouldBe 450L
        split.wantMinor shouldBe 0L
    }

    "an empty period totals zero on both sides" {
        val split = classificationSplit(emptyList(), Currency.CHF, emptyList())

        split.needMinor shouldBe 0L
        split.wantMinor shouldBe 0L
        split.totalMinor shouldBe 0L
    }

    "a currency without a stored rate makes its side incomplete" {
        val eur = Account(3, "EUR account", Currency.EUR)
        val entry = ExpenseEntry(0, groceries, null, eur, 100)

        val split = classificationSplit(listOf(entry), Currency.CHF, emptyList())

        split.needMinor shouldBe null
        split.wantMinor shouldBe 0L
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

        split.needMinor shouldBe 200L
        split.wantMinor shouldBe 200L
    }

    "category rows split each category and count entries and overrides" {
        val rows = categoryClassificationRows(
            listOf(
                expense(groceries, 450), // Need default, no override
                expense(funCategory, 300), // Want default, no override
                expense(funCategory, 100, CategoryClassification.Need), // overridden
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
        groceryRow.needMinor shouldBe 450L
        groceryRow.wantMinor shouldBe 0L
        groceryRow.entryCount shouldBe 1
        groceryRow.overrideCount shouldBe 0
    }

    "an override matching the category default is not counted as an override" {
        val rows = categoryClassificationRows(
            listOf(expense(groceries, 450, CategoryClassification.Need)),
            Currency.CHF,
            emptyList(),
        )

        rows.single().overrideCount shouldBe 0
    }

    "categories without expenses never appear" {
        categoryClassificationRows(listOf(income(salary, 5_000)), Currency.CHF, emptyList()).shouldBeEmpty()
    }
})
