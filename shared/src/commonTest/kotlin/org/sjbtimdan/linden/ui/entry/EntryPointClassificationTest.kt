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

    "an endpoint category follows by default and an override saves" {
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
            onNodeWithText("Following: Always Want").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Always Need").performClick()
            waitForIdle()

            onNodeWithText("Split: Always Need").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            val saved = entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
            saved.classificationOverride shouldBe CategorySplit.AlwaysNeed
        }
    }

    "follow category clears an override" {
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
            onNodeWithText("Mostly Need").performClick()
            waitForIdle()
            onNodeWithText("Split: Mostly Need").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("Follow category").performClick()
            waitForIdle()
            onNodeWithText("Following: Always Want").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
                .classificationOverride shouldBe null
        }
    }

    "a mixed category shows its split as the default and picking a split overrides" {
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

            onNodeWithText("Following: Mostly Need").assertIsDisplayed()

            onNodeWithTag("entrySplitChip").performClick()
            onNodeWithText("50/50").performClick()
            waitForIdle()

            onNodeWithText("Split: 50/50").assertIsDisplayed()
        }
    }
})
