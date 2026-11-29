package org.sjbtimdan.linden.ui.ledger

import androidx.compose.runtime.Immutable
import org.sjbtimdan.linden.domain.accounts.AccountWithBalance
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.ui.entry.EntryDraft
import org.sjbtimdan.linden.ui.insights.PaceForecast

/**
 * Everything the ledger chrome renders — tabs, filter panel, period bar, total
 * label and future notice — as one snapshot, so the screen collects a single
 * flow instead of one per field and cannot show a row from one emission next to
 * a total from another.
 */
@Immutable
data class LedgerChromeUiState(
    val viewMode: LedgerViewMode,
    val periodSelection: PeriodSelection,
    val searchQuery: String,
    val typeFilter: EntryType?,
    val amountFilter: AmountFilter?,
    val categoryFilter: Long?,
    val accountFilter: Long?,
    val showFuture: Boolean,
    val hideTotal: Boolean,
    val defaultCurrency: Currency,
    /** Net total of the current view: entries, account balances or category totals. */
    val totalMinor: Long?,
    val accountTotalMinor: Long?,
    val categoryTotalMinor: Long?,
    val upcomingCount: Int,
    val hasAnyEntries: Boolean,
    val paceForecast: PaceForecast?,
    val accounts: List<Account>,
    val visibleAccounts: List<Account>,
    val categories: List<Category>,
) {
    /** The total the period bar shows for the active view mode. */
    val viewTotalMinor: Long?
        get() = when (viewMode) {
            LedgerViewMode.Accounts -> accountTotalMinor
            LedgerViewMode.Categories -> categoryTotalMinor
            LedgerViewMode.Entries -> totalMinor
        }
}

/** The accounts region's rows: period-end balances, their conversions, and current balances for adjustments. */
@Immutable
data class LedgerAccountsUiState(
    val balances: List<AccountWithBalance>,
    val conversions: Map<Long, Long?>,
    val currentBalances: Map<Long, Long>,
)

/** The ledger's entry dialog: the draft being edited and whether a write is in flight. */
@Immutable
data class LedgerDialogUiState(
    val draft: EntryDraft?,
    val saving: Boolean,
)
