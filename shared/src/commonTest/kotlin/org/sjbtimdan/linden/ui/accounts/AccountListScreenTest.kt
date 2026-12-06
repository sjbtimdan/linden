package org.sjbtimdan.linden.ui.accounts

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.ui.withAccountViewModel

@OptIn(ExperimentalTestApi::class)
class AccountListScreenTest : StringSpec({
    "displays empty state when no accounts" {
        withAccountViewModel { viewModel ->
            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("No accounts yet.").assertIsDisplayed()
            onNodeWithText("New Account").assertIsDisplayed()
        }
    }

    "creating an account persists its name, currency and filtered initial balance" {
        withAccountViewModel { viewModel ->
            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithContentDescription("New Account").performClick()
            onNode(hasText("New Account") and !hasClickAction()).assertIsDisplayed()

            onAllNodes(hasSetTextAction())[1].performTextInput("Main")
            onNodeWithText("USD").performClick()
            // Letters are filtered out of amount input.
            onAllNodes(hasSetTextAction())[2].performTextInput("15o00.50")
            onNodeWithText("Save").performClick()

            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("USD").assertIsDisplayed()
            viewModel.accounts.value.single().initialBalance shouldBe 150_050
        }
    }

    "creating an account requires a unique non-empty name and keeps the dialog open" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithContentDescription("New Account").performClick()
            onNodeWithText("Save").performClick()

            onNodeWithText("A name is required").assertIsDisplayed()
            onAllNodes(hasSetTextAction())[1].performTextInput("Main")
            onNodeWithText("Save").performClick()

            onNodeWithText("An account with this name already exists").assertIsDisplayed()
            onNode(hasText("New Account") and !hasClickAction()).assertIsDisplayed()
            viewModel.accounts.value.shouldHaveSize(1)
        }
    }

    "editing an account requires a unique non-empty name and keeps the dialog open" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)
            viewModel.createAccount("Savings", Currency.USD)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onAllNodesWithContentDescription("Clear")[0].performClick()
            onNodeWithText("Save").performClick()

            onNodeWithText("A name is required").assertIsDisplayed()
            onAllNodes(hasSetTextAction())[1].performTextInput("Savings")
            onNodeWithText("Save").performClick()

            onNodeWithText("An account with this name already exists").assertIsDisplayed()
            onNodeWithText("Edit Account").assertIsDisplayed()
            viewModel.accounts.value.map { it.name } shouldBe listOf("Main", "Savings")
        }
    }

    "editing the initial balance rejects invalid input and saves a negative value" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF, initialBalance = 5_000)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithText("Edit Account").assertIsDisplayed()
            onAllNodesWithContentDescription("Clear")[1].performClick()
            onAllNodes(hasSetTextAction())[2].performTextInput("12.3.4")
            onNodeWithText("Save").performClick()

            onNodeWithText("Enter a valid amount").assertIsDisplayed()
            viewModel.accounts.value.single().initialBalance shouldBe 5_000

            onAllNodesWithContentDescription("Clear")[1].performClick()
            onAllNodes(hasSetTextAction())[2].performTextInput("-500")
            onNodeWithText("Save").performClick()

            viewModel.accounts.value.single().initialBalance shouldBe -50_000
        }
    }

    "the new-account dialog offers every currency, an initial balance and no delete action" {
        withAccountViewModel { viewModel ->
            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithContentDescription("New Account").performClick()

            onNode(hasText("New Account") and !hasClickAction()).assertIsDisplayed()
            onNodeWithText("Initial balance").assertIsDisplayed()
            Currency.entries.forEach { currency ->
                onNodeWithText(currency.name).assertIsDisplayed()
            }
            onNodeWithText("EUR").assertIsEnabled()
            onNodeWithText("Delete Account").assertDoesNotExist()
        }
    }

    "an account with entries cannot change currency or be deleted" {
        withAccountViewModel { accountDao, entryDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            viewModel.accountsWithEntries.first { main.id in it }

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithText("Edit Account").assertIsDisplayed()
            onNodeWithText("Currency cannot be changed: this account has entries.").assertIsDisplayed()
            onNodeWithText("EUR").assertIsNotEnabled()
            onNodeWithText("This account cannot be deleted: it has entries.").assertIsDisplayed()
            onNodeWithText("Delete Account").assertIsNotEnabled()
        }
    }

    "editing an account shows its current values with enabled currency and delete actions" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Savings", Currency.CHF, initialBalance = 5_000)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Savings").performClick()
            onNodeWithText("Edit Account").assertIsDisplayed()
            onAllNodes(hasSetTextAction())[2].assertTextContains("50.00")
            onNodeWithText("USD").assertIsEnabled()
            onNodeWithText("Delete Account").assertIsDisplayed()
            onNodeWithText("Delete Account").assertIsEnabled()
        }
    }

    "back button triggers navigation" {
        withAccountViewModel { viewModel ->
            var navigatedBack = false

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navigatedBack = true },
                )
            }

            onNodeWithContentDescription("Back").performClick()
            navigatedBack shouldBe true
        }
    }

    "opening edit dialog shows current values" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Savings", Currency.EUR, initialBalance = 5_000)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Savings").performClick()
            onNodeWithText("Edit Account").assertIsDisplayed()
            onAllNodes(hasSetTextAction())[2].assertTextContains("50.00")
        }
    }

    "displays the initial balance with its currency and an Initial balance label on each account" {
        withAccountViewModel { accountDao, entryDao, categoryDao, viewModel ->
            viewModel.createAccount("Main", Currency.CHF, initialBalance = 150_050)
            viewModel.createAccount("Savings", Currency.USD, initialBalance = 12_345)
            // An entry makes the current balance differ from the initial balance,
            // so the settings view must show the initial balance, not the current one.
            val main = accountDao.getAll().first().first { it.name == "Main" }
            categoryDao.create("Groceries", CategoryType.Expense)
            val groceries = categoryDao.getAll().first().first()
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("1,500.50 CHF").assertIsDisplayed()
            onNodeWithText("123.45 $").assertIsDisplayed()
            onAllNodes(hasText("Initial balance")).assertCountEquals(2)
        }
    }

    "masks initial balances when Hide Totals is on" {
        withAccountViewModel(hideEntryTotal = true) { viewModel ->
            viewModel.createAccount("Main", Currency.CHF, initialBalance = 150_050)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            // The account stays identifiable; only the amount is masked.
            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("1,500.50 CHF").assertDoesNotExist()
            onNodeWithText("••••••").assertIsDisplayed()
        }
    }

    "search filters the list, clears, and reports when nothing matches" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)
            viewModel.createAccount("Savings", Currency.USD)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onAllNodes(hasSetTextAction())[0].performTextInput("main")

            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("Savings").assertDoesNotExist()

            onNodeWithContentDescription("Clear").performClick()

            onNodeWithText("Savings").assertIsDisplayed()

            onAllNodes(hasSetTextAction())[0].performTextInput("nonexistent")
            onNodeWithText("No matching accounts.").assertIsDisplayed()
        }
    }

    "deleting an account without entries removes it from the list" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)
            viewModel.createAccount("Savings", Currency.USD)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithText("Edit Account").assertIsDisplayed()
            onNodeWithText("Delete Account").performClick()

            viewModel.accounts.value.map { it.name } shouldBe listOf("Savings")
            onNodeWithText("Savings").assertIsDisplayed()
            onNodeWithText("Main").assertDoesNotExist()
        }
    }

    "hidden accounts stay listed with a Hidden badge" {
        withAccountViewModel { accountDao, _, _, viewModel ->
            accountDao.create("Main", Currency.CHF)
            accountDao.create("Old", Currency.USD)
            val old = accountDao.getAll().first().first { it.name == "Old" }
            accountDao.setHidden(old.id, true)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("Old").assertIsDisplayed()
            onAllNodes(hasText("Hidden")).assertCountEquals(1)
        }
    }

    "the Hidden switch appears when editing an account but not when creating one" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithTag("hiddenSwitch").assertIsDisplayed()

            onNodeWithText("Cancel").performClick()
            onNodeWithContentDescription("New Account").performClick()
            onNodeWithTag("hiddenSwitch").assertDoesNotExist()
            onNodeWithText("Cancel").performClick()
        }
    }

    "hiding a zero-balance account needs no confirmation and unhiding needs none either" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithTag("hiddenSwitch").performClick()

            onNodeWithText("Hide account?").assertDoesNotExist()
            viewModel.accounts.value.single().hidden shouldBe true

            onNodeWithText("Cancel").performClick()
            onNodeWithText("Main").performClick()
            onNodeWithTag("hiddenSwitch").performClick()

            viewModel.accounts.value.single().hidden shouldBe false
        }
    }

    "hiding an account with a balance asks for confirmation and can be cancelled" {
        withAccountViewModel { viewModel ->
            viewModel.createAccount("Main", Currency.CHF, initialBalance = 5_000)

            setContent {
                AccountListScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }

            onNodeWithText("Main").performClick()
            onNodeWithTag("hiddenSwitch").performClick()

            onNodeWithText("Hide account?").assertIsDisplayed()
            onNode(hasText("has a balance of 50.00 CHF", substring = true)).assertIsDisplayed()
            // The edit dialog behind the confirmation also has a Cancel; the
            // confirmation (composed last) owns the second one.
            onAllNodesWithText("Cancel")[1].performClick()

            onNodeWithText("Hide account?").assertDoesNotExist()
            viewModel.accounts.value.single().hidden shouldBe false

            onNodeWithTag("hiddenSwitch").performClick()
            onNodeWithText("Hide account?").assertIsDisplayed()
            onNodeWithText("Hide").performClick()

            viewModel.accounts.value.single().hidden shouldBe true
            onNodeWithText("Hide account?").assertDoesNotExist()
        }
    }
})
