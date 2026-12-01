package org.sjbtimdan.linden.ui.ledger

import androidx.compose.ui.test.ExperimentalTestApi
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.withLedgerViewModel

@OptIn(ExperimentalTestApi::class)
class LedgerUiStateTest : StringSpec({
    fun chrome(viewTotal: Long?): LedgerChromeUiState = LedgerChromeUiState(
        viewMode = LedgerViewMode.Entries,
        periodSelection = PeriodSelection(LedgerPeriod.Month, LocalDate(2026, 11, 1)),
        searchQuery = "",
        typeFilter = null,
        amountFilter = null,
        categoryFilter = null,
        accountFilter = null,
        showFuture = false,
        hideTotal = false,
        defaultCurrency = Currency.CHF,
        viewTotalMinor = viewTotal,
        upcomingCount = 0,
        hasAnyEntries = false,
        accounts = emptyList(),
        visibleAccounts = emptyList(),
        categories = emptyList(),
    )

    "the chrome snapshot carries the active view's total" {
        chrome(100).viewTotalMinor shouldBe 100
        chrome(null).viewTotalMinor.shouldBeNull()
    }

    "the chrome snapshot carries filter changes from the ViewModel" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            viewModel.setSearchQuery("coffee")

            viewModel.chrome.first { it.searchQuery == "coffee" }.searchQuery shouldBe "coffee"
        }
    }

    "the dialog snapshot carries the draft being edited" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            val entry = ExpenseEntry(0, groceries, "Coffee", main, 450)
            viewModel.dialogUiState.value.draft.shouldBeNull()

            viewModel.openEditDialog(entry)

            viewModel.dialogUiState.first { it.draft != null }.draft.shouldNotBeNull()
        }
    }
})
