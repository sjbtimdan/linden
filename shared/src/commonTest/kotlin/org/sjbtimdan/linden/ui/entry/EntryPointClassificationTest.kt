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
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.enterAmount
import org.sjbtimdan.linden.ui.withEntryPoint

@OptIn(ExperimentalTestApi::class)
class EntryPointClassificationTest : StringSpec({

    "the classification chip defaults from the category and an override saves" {
        withEntryPoint(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao) // Groceries defaults to Want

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
            onNodeWithText("Set by the category").assertIsDisplayed()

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

    "flipping the chip twice lands back on the category default" {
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

            onNodeWithTag("entryClassificationChip").performClick()
            waitForIdle()
            onNodeWithText("Set by the category").assertIsDisplayed()

            onNodeWithText("Add").performClick()
            waitForIdle()

            entryDao.getAll().first().filterIsInstance<ExpenseEntry>().single()
                .classificationOverride shouldBe null
        }
    }

    "a need category starts on Need and changing category resets the override" {
        withEntryPoint(clock = FakeClock()) { _, accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)
            categoryDao.create("Rent", CategoryType.Expense, null, CategoryClassification.Need)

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

            // Picking another category re-defaults the chip.
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Rent").performClick()
            tapOutside()

            onNodeWithText("Need").assertIsDisplayed()
            onNodeWithText("Set by the category").assertIsDisplayed()
        }
    }
})
