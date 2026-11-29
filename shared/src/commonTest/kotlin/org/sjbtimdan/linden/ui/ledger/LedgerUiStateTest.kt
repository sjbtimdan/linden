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
    fun chrome(
        viewMode: LedgerViewMode,
        total: Long?,
        accountTotal: Long?,
        categoryTotal: Long?,
    ): LedgerChromeUiState = LedgerChromeUiState(
        viewMode = viewMode,
        periodSelection = PeriodSelection(LedgerPeriod.Month, LocalDate(2026, 11, 1)),
        searchQuery = "",
        typeFilter = null,
        amountFilter = null,
        categoryFilter = null,
        accountFilter = null,
        showFuture = false,
        hideTotal = false,
        defaultCurrency = Currency.CHF,
        totalMinor = total,
        accountTotalMinor = accountTotal,
        categoryTotalMinor = categoryTotal,
        upcomingCount = 0,
        hasAnyEntries = false,
        paceForecast = null,
        accounts = emptyList(),
        visibleAccounts = emptyList(),
        categories = emptyList(),
    )

    "the period bar total follows the active view mode" {
        chrome(LedgerViewMode.Entries, 100, 200, 300).viewTotalMinor shouldBe 100
        chrome(LedgerViewMode.Accounts, 100, 200, 300).viewTotalMinor shouldBe 200
        chrome(LedgerViewMode.Categories, 100, 200, 300).viewTotalMinor shouldBe 300
        chrome(LedgerViewMode.Entries, null, null, null).viewTotalMinor.shouldBeNull()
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
