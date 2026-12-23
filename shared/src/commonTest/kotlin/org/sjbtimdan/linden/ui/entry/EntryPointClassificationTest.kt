package org.sjbtimdan.linden.ui.entry

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.enterAmount
import org.sjbtimdan.linden.ui.withEntryPoint

@OptIn(ExperimentalTestApi::class)
class EntryPointClassificationTest : StringSpec({

    "the chip shows the category's split and an override saves" {
        withEntryPoint(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao) // Groceries defaults to Always Want

            setContent {
                EntryPoint(viewModel = viewModel)
            }

            enterAmount("12.50")
            onNodeWithText("Category").performClick()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Account").performClick()
            onNodeWithText("Main").performClick()
            tapOutside()

            onNodeWithTag("entrySplitChip").assertIsDisplayed()
            onNodeWithText("Wants").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Essential").performClick()
            waitForIdle()

            onNodeWithText("Essential").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            val saved = entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
            saved.classificationOverride shouldBe CategorySplit.AlwaysNeed
        }
    }

    "use category's split resets an override" {
        withEntryPoint(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)

            setContent {
                EntryPoint(viewModel = viewModel)
            }

            enterAmount("12.50")
            onNodeWithText("Category").performClick()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Account").performClick()
            onNodeWithText("Main").performClick()
            tapOutside()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Mostly Essential").performClick()
            waitForIdle()
            onNodeWithText("Mostly Essential").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Use category's split").performClick()
            waitForIdle()
            onNodeWithText("Wants").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
                .classificationOverride shouldBe null
        }
    }

    "a mixed category's split is the default and picking a split overrides" {
        withEntryPoint(clock = FakeClock()) { _, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)
            categoryDao.create("Rent", CategoryType.Expense, null, CategorySplit.MostlyNeed)

            setContent {
                EntryPoint(viewModel = viewModel)
            }

            enterAmount("12.50")
            onNodeWithText("Category").performClick()
            onNodeWithText("Rent").performClick()
            onNodeWithText("Account").performClick()
            onNodeWithText("Main").performClick()
            tapOutside()

            onNodeWithText("Mostly Essential").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Even Split").performClick()
            waitForIdle()

            onNodeWithText("Even Split").assertIsDisplayed()
        }
    }
})
