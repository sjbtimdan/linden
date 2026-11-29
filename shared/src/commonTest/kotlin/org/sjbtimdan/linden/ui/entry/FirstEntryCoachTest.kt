package org.sjbtimdan.linden.ui.entry

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.time.TEST_NOW
import org.sjbtimdan.linden.ui.withEntryPoint

@OptIn(ExperimentalTestApi::class)
class FirstEntryCoachTest : StringSpec({

    "the coach explains the next step and can be dismissed" {
        withEntryPoint(clock = FakeClock()) {
            var dismissed = false
            setContent {
                FirstEntryCoach(onDismiss = { dismissed = true })
            }

            onNodeWithTag("firstEntryCoach").assertIsDisplayed()
            onNodeWithText("Ready for your first entry?").assertIsDisplayed()
            onNodeWithText(
                "Add an expense, income or transfer to start your ledger. Suggestions will appear as you go.",
            ).assertIsDisplayed()

            onNodeWithTag("firstEntryCoachDismiss").performClick()

            dismissed shouldBe true
        }
    }

    "the coach appears on Entry when setup just finished and the ledger is empty" {
        withEntryPoint(clock = FakeClock()) { viewModel ->
            setContent {
                EntryPoint(viewModel = viewModel, setupComplete = true)
            }
            waitForIdle()

            onNodeWithTag("firstEntryCoach").assertIsDisplayed()
        }
    }

    "dismissing the coach hides it" {
        withEntryPoint(clock = FakeClock()) { viewModel ->
            setContent {
                EntryPoint(viewModel = viewModel, setupComplete = true)
            }
            waitForIdle()

            onNodeWithTag("firstEntryCoachDismiss").performClick()

            onNodeWithTag("firstEntryCoach").assertDoesNotExist()
        }
    }

    "the coach stays away on a normal start without setup" {
        withEntryPoint(clock = FakeClock()) { viewModel ->
            setContent {
                EntryPoint(viewModel = viewModel)
            }
            waitForIdle()

            onNodeWithTag("firstEntryCoach").assertDoesNotExist()
        }
    }

    "an existing entry retires the coach even right after setup" {
        withEntryPoint(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450, createdAt = TEST_NOW))

            setContent {
                EntryPoint(viewModel = viewModel, setupComplete = true)
            }
            waitForIdle()

            viewModel.hasEntries.value shouldBe true
            onNodeWithTag("firstEntryCoach").assertDoesNotExist()
        }
    }
})
