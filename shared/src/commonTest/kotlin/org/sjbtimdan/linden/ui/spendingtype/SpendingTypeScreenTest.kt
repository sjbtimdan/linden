package org.sjbtimdan.linden.ui.spendingtype

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.withSpendingTypeViewModel
import kotlin.time.Instant

private suspend fun account(accountDao: AccountDao, name: String = "Main"): Account {
    accountDao.create(name, Currency.CHF)
    return accountDao.getAll().first().first { it.name == name }
}

private suspend fun category(
    categoryDao: CategoryDao,
    name: String,
    split: CategorySplit = CategorySplit.AlwaysWant,
): Category {
    categoryDao.create(name, CategoryType.Expense, null, split)
    return categoryDao.getAll().first().first { it.name == name }
}

private suspend fun expense(
    entryDao: EntryDao,
    category: Category,
    account: Account,
    amount: Long,
    at: String,
    override: CategoryClassification? = null,
) {
    entryDao.create(
        ExpenseEntry(
            id = 0,
            category = category,
            description = null,
            account = account,
            amount = amount,
            createdAt = Instant.parse(at),
            classificationOverride = override,
        ),
    )
}

@OptIn(ExperimentalTestApi::class)
class SpendingTypeScreenTest : StringSpec({

    "shows the period's need and want totals with category rows" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val main = account(accountDao)
            val rent = category(categoryDao, "Rent", CategorySplit.AlwaysNeed)
            val funCategory = category(categoryDao, "Fun")
            expense(entryDao, rent, main, 1_200, "2026-08-03T12:00:00Z")
            expense(entryDao, funCategory, main, 450, "2026-08-10T12:00:00Z")
            expense(entryDao, funCategory, main, 300, "2026-08-11T12:00:00Z", CategoryClassification.Need)

            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = {})
            }

            onNodeWithText("Spending split").assertIsDisplayed()
            onNodeWithText("Aug 2026").assertIsDisplayed()
            // Need: 1,200 + the overridden 300; Want: the remaining 450.
            // The split rows are unique; the Want amount also repeats in the
            // Fun category row (Rent's Want side is 0.00).
            onNodeWithText("15.00 CHF").assertIsDisplayed()
            onAllNodesWithText("4.50 CHF").assertCountEquals(2)
            onNodeWithText("By category").assertIsDisplayed()
            onNodeWithText("Rent").assertIsDisplayed()
            onNodeWithText("Fun").assertIsDisplayed()
            onNodeWithText("1 changed").assertIsDisplayed()
        }
    }

    "pages back and forward between periods" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val main = account(accountDao)
            val rent = category(categoryDao, "Rent", CategorySplit.AlwaysNeed)
            expense(entryDao, rent, main, 1_200, "2026-08-03T12:00:00Z")
            expense(entryDao, rent, main, 900, "2026-07-03T12:00:00Z")

            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = {})
            }

            onNodeWithText("Aug 2026").assertIsDisplayed()
            onAllNodesWithText("12.00 CHF").assertCountEquals(2)

            onNodeWithContentDescription("Previous period").performClick()
            waitForIdle()

            onNodeWithText("Jul 2026").assertIsDisplayed()
            onAllNodesWithText("9.00 CHF").assertCountEquals(2)

            onNodeWithContentDescription("Next period").performClick()
            waitForIdle()

            onNodeWithText("Aug 2026").assertIsDisplayed()
            onAllNodesWithText("12.00 CHF").assertCountEquals(2)
        }
    }

    "future entries never count towards the split" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val main = account(accountDao)
            val rent = category(categoryDao, "Rent", CategorySplit.AlwaysNeed)
            expense(entryDao, rent, main, 1_200, "2026-08-03T12:00:00Z")
            expense(entryDao, rent, main, 900, "2026-08-20T12:00:00Z")

            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = {})
            }

            onAllNodesWithText("12.00 CHF").assertCountEquals(2)
            onNodeWithText("21.00 CHF").assertDoesNotExist()
        }
    }

    "hiding totals masks the amounts" {
        withSpendingTypeViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
            hideEntryTotal = true,
        ) { accountDao, categoryDao, entryDao, viewModel ->
            val main = account(accountDao)
            val rent = category(categoryDao, "Rent", CategorySplit.AlwaysNeed)
            expense(entryDao, rent, main, 1_200, "2026-08-03T12:00:00Z")

            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = {})
            }

            onAllNodesWithText("••••••").assertCountEquals(4)
            onNodeWithText("12.00 CHF").assertDoesNotExist()
        }
    }

    "shows an empty hint while the database has no entries" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { _, _, _, viewModel ->
            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = {})
            }

            onNodeWithText("Add an expense to see your needs and wants split.").assertIsDisplayed()
            onNodeWithText("By category").assertDoesNotExist()
        }
    }

    "back button triggers navigation" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { _, _, _, viewModel ->
            var navigatedBack = false
            setContent {
                SpendingTypeScreen(viewModel = viewModel, onNavigateBack = { navigatedBack = true })
            }

            onNodeWithContentDescription("Back").performClick()
            navigatedBack shouldBe true
        }
    }
})
