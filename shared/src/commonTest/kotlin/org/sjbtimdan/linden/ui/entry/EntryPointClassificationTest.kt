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
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.enterAmount
import org.sjbtimdan.linden.ui.withEntryPoint

@OptIn(ExperimentalTestApi::class)
class EntryPointClassificationTest : StringSpec({

    "an endpoint category shows its side and an override saves" {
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

            onNodeWithTag("entryClassificationChip").assertIsDisplayed()
            onNodeWithText("Want").assertIsDisplayed()
            onNodeWithText("Always Want").assertIsDisplayed()

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()

            onNodeWithText("Need").assertIsDisplayed()
            onNodeWithText("Changed for this entry").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            val saved = entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
            saved.classificationOverride shouldBe CategoryClassification.Need
        }
    }

    "the chip cycles follow → Need → Want → follow" {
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

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()
            onNodeWithText("Changed for this entry").assertIsDisplayed()
            onNodeWithText("Need").assertIsDisplayed()

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()
            onNodeWithText("Changed for this entry").assertIsDisplayed()
            onNodeWithText("Want").assertIsDisplayed()

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()
            onNodeWithText("Always Want").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
                .classificationOverride shouldBe null
        }
    }

    "a mixed category shows Split and changing category resets the override" {
        withEntryPoint(clock = FakeClock()) { _, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)
            categoryDao.create("Rent", CategoryType.Expense, null, CategorySplit.MostlyNeed)

            setContent {
                EntryPoint(viewModel = viewModel)
            }

            enterAmount("12.50")
            onNodeWithText("Category").performClick()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Account").performClick()
            onNodeWithText("Main").performClick()
            tapOutside()

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()
            onNodeWithText("Changed for this entry").assertIsDisplayed()

            // Picking a mixed category re-defaults the chip to "Split".
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Rent").performClick()
            tapOutside()

            onNodeWithText("Split").assertIsDisplayed()
            onNodeWithText("Mostly Need").assertIsDisplayed()
        }
    }
})
