package org.sjbtimdan.linden.ui.ledger

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.EntryQueries
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.BudgetDao
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.FxRateDao
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.data.lindenDatabase
import org.sjbtimdan.linden.domain.accounts.AccountWithBalance
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.onTestMain
import org.sjbtimdan.linden.ui.testAllEntries
import org.sjbtimdan.linden.ui.testFlowPolicy
import org.sjbtimdan.linden.ui.testRatesProvider
import org.sjbtimdan.linden.ui.withLedgerViewModel

@OptIn(ExperimentalTestApi::class)
class AdjustBalanceHostTest : StringSpec({
    "a higher target with a chosen category saves an income adjustment" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)
            val main = accountDao.getAll().first().first()

            var dismissed = false
            setContent {
                var state by remember {
                    mutableStateOf(
                        AdjustBalanceDialogState(
                            account = AccountWithBalance(main, 10_000),
                            currentBalance = 10_000,
                            targetBalanceText = "100.00",
                        ),
                    )
                }
                AdjustBalanceHost(
                    viewModel = viewModel,
                    state = state,
                    hideAmounts = false,
                    onStateChange = { state = it },
                    onDismiss = { dismissed = true },
                )
            }

            waitForIdle()
            onAllNodes(hasSetTextAction())[0].performTextClearance()
            onAllNodes(hasSetTextAction())[0].performTextInput("125.00")
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Adjust").performClick()
            waitForIdle()

            dismissed shouldBe true
            val entries = entryDao.getAll().first()
            entries.shouldHaveSize(1)
            entries.first().amount shouldBe 2_500
        }
    }

    "a failed write keeps the dialog open and reports the error" {
        onTestMain {
            runComposeUiTest {
                val database = lindenDatabase()
                val entryDao = FailingCreateEntryDao(database.entryQueries)
                val accountDao = AccountDao(database.accountQueries)
                val categoryDao = CategoryDao(database.categoryQueries)
                val settingsDao = SettingsDao(database.settingsQueries)
                val fxRateDao = FxRateDao(database.fxRateQueries)
                val viewModel = LedgerViewModel(
                    entryDao,
                    accountDao,
                    categoryDao,
                    settingsDao,
                    BudgetDao(database.budgetQueries),
                    testRatesProvider(settingsDao, fxRateDao),
                    testAllEntries(entryDao),
                    clock = FakeClock(),
                    flowPolicy = testFlowPolicy(),
                )
                viewModel.setPeriod(LedgerPeriod.All)
                accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
                categoryDao.create("Groceries", CategoryType.Expense)
                val main = accountDao.getAll().first().first()

                var dismissed = false
                setContent {
                    var state by remember {
                        mutableStateOf(
                            AdjustBalanceDialogState(
                                account = AccountWithBalance(main, 10_000),
                                currentBalance = 10_000,
                                targetBalanceText = "125.00",
                            ),
                        )
                    }
                    AdjustBalanceHost(
                        viewModel = viewModel,
                        state = state,
                        hideAmounts = false,
                        onStateChange = { state = it },
                        onDismiss = { dismissed = true },
                    )
                }

                waitForIdle()
                onNodeWithText("Groceries").performClick()
                onNodeWithText("Adjust").performClick()
                waitForIdle()

                dismissed shouldBe false
                onNodeWithText("Adjust").assertIsDisplayed()
                viewModel.error.value shouldBe true
            }
        }
    }

    "the confirm is disabled until a category is chosen" {
        withLedgerViewModel(clock = FakeClock()) { _, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)
            val main = accountDao.getAll().first().first()

            setContent {
                var state by remember {
                    mutableStateOf(
                        AdjustBalanceDialogState(
                            account = AccountWithBalance(main, 10_000),
                            currentBalance = 10_000,
                            targetBalanceText = "100.00",
                        ),
                    )
                }
                AdjustBalanceHost(
                    viewModel = viewModel,
                    state = state,
                    hideAmounts = false,
                    onStateChange = { state = it },
                    onDismiss = {},
                )
            }

            waitForIdle()
            onAllNodes(hasSetTextAction())[0].performTextClearance()
            onAllNodes(hasSetTextAction())[0].performTextInput("125.00")

            onNodeWithText("Adjust").assertIsNotEnabled()

            onNodeWithText("Groceries").performClick()

            onNodeWithText("Adjust").assertIsEnabled()
        }
    }

    "dismissing reports without writing" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, _, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            val main = accountDao.getAll().first().first()

            var dismissed = false
            setContent {
                AdjustBalanceHost(
                    viewModel = viewModel,
                    state = AdjustBalanceDialogState(
                        account = AccountWithBalance(main, 10_000),
                        currentBalance = 10_000,
                        targetBalanceText = "100.00",
                    ),
                    hideAmounts = false,
                    onStateChange = {},
                    onDismiss = { dismissed = true },
                )
            }

            waitForIdle()
            onNodeWithText("Cancel").performClick()

            dismissed shouldBe true
            entryDao.getAll().first().shouldBeEmpty()
        }
    }

    "hideAmounts masks the current balance" {
        withLedgerViewModel(clock = FakeClock()) { _, accountDao, _, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            val main = accountDao.getAll().first().first()

            setContent {
                AdjustBalanceHost(
                    viewModel = viewModel,
                    state = AdjustBalanceDialogState(
                        account = AccountWithBalance(main, 10_000),
                        currentBalance = 10_000,
                        targetBalanceText = "100.00",
                    ),
                    hideAmounts = true,
                    onStateChange = {},
                    onDismiss = {},
                )
            }

            onNodeWithText("Current balance: •••••• CHF").assertIsDisplayed()
        }
    }
})

/** [EntryDao] whose create always fails, to exercise the host's failure path. */
private class FailingCreateEntryDao(queries: EntryQueries) : EntryDao(queries) {
    override suspend fun create(entry: Entry): Long = throw IllegalStateException("write failed")
}
