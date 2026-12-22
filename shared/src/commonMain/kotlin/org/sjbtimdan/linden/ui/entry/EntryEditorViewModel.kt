package org.sjbtimdan.linden.ui.entry

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.AccountWrites
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.CategoryWrites
import org.sjbtimdan.linden.data.DaoWrites
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.EntryWrites
import org.sjbtimdan.linden.data.HideEntryTotalSetting
import org.sjbtimdan.linden.data.RatesFlowProvider
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryIcon
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.model.uniqueName
import org.sjbtimdan.linden.ui.AppViewModel
import org.sjbtimdan.linden.util.FlowPolicy
import kotlin.time.Instant

/**
 * ViewModel base for screens that create or edit entries. Shares the in-progress
 * draft and its persistence, the account/category lookups, and the currency
 * state ([defaultCurrency], [rates], [hideTotal]) that entry screens convert
 * their totals into.
 */
abstract class EntryEditorViewModel(
    protected val entryDao: EntryDao,
    protected val accountDao: AccountDao,
    protected val categoryDao: CategoryDao,
    protected val settingsDao: SettingsDao,
    private val ratesProvider: RatesFlowProvider,
    initialHideTotal: Boolean = false,
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
    private val writes: DaoWrites = DaoWrites(),
) : AppViewModel(logger, flowPolicy) {
    /** Write seams; reads stay on the concrete DAOs. */
    protected val entryWrites: EntryWrites get() = writes.entries ?: entryDao
    protected val accountWrites: AccountWrites get() = writes.accounts ?: accountDao
    protected val categoryWrites: CategoryWrites get() = writes.categories ?: categoryDao

    /** The currency totals are displayed in, from the settings. */
    val defaultCurrency: StateFlow<Currency> = ratesProvider.defaultCurrency

    /** FX rates that convert the default currency into each quote currency. */
    protected val rates: StateFlow<List<FxRate>> get() = ratesProvider.rates

    /** Every account, hidden or not — resolves names, currency and edited entries. */
    val accounts: StateFlow<List<Account>> = accountDao.getAll().stateFlow(emptyList())

    /** Accounts that are not hidden — the ones pickers, filters and balances may use. */
    val visibleAccounts: StateFlow<List<Account>> = accounts
        .map { list -> list.filterNot { it.hidden } }
        .stateFlow(emptyList())

    val categories: StateFlow<List<Category>> = categoryDao.getAll().stateFlow(emptyList())

    private val hideEntryTotalSetting = HideEntryTotalSetting(settingsDao, initialHideTotal, viewModelScope, appLogger)

    /**
     * Whether the totals shown by the screen are masked. Mirrors the "Hide totals"
     * setting; seeded with [initialHideTotal] so a masked total never flashes at startup.
     */
    val hideTotal: StateFlow<Boolean> get() = hideEntryTotalSetting.state

    /** Persists the masked-total setting; the database flow propagates it back. */
    fun setHideTotal(hidden: Boolean) = hideEntryTotalSetting.set(hidden)

    /** In-progress entry being created or edited, or null when no editor is shown. */
    protected val draftState = MutableStateFlow<EntryDraft?>(null)
    val draft: StateFlow<EntryDraft?> = draftState.asStateFlow()

    fun onAmountChange(text: String) = draftState.update { it?.copy(amountText = text) }

    /**
     * Selects the category and drops any classification override, so the chip
     * re-defaults from the new category instead of carrying a stale explicit
     * choice.
     */
    fun onCategoryChange(id: Long?) = draftState.update {
        it?.copy(categoryId = id, classificationOverride = null)
    }

    /**
     * Sets the expense's split override: [split] when it differs from the
     * category's split, or null (follow) when it matches.
     */
    fun onClassificationChange(split: CategorySplit) = draftState.update { state ->
        state?.copy(classificationOverride = state.overrideFor(split, categories.value))
    }

    fun onAccountChange(id: Long?) = draftState.update { it?.copy(accountId = id) }
    fun onToAccountChange(id: Long?) = draftState.update { it?.copy(toAccountId = id) }
    fun onToAmountChange(text: String) = draftState.update { it?.copy(toAmountText = text) }
    fun onDescriptionChange(text: String) = draftState.update { it?.copy(description = text) }
    fun onCreatedAtChange(instant: Instant) = draftState.update { it?.copy(createdAt = instant) }

    /**
     * Creates a category and selects it in the draft; false when the name is
     * empty or already taken (case-insensitive). The draft is never cleared.
     */
    fun createCategory(name: String, type: CategoryType, icon: CategoryIcon? = null): Boolean {
        val trimmed = uniqueName(categories.value, name) ?: return false
        launchWrite {
            val createdId = categoryWrites.create(trimmed, type, icon)
            draftState.update { it?.copy(categoryId = createdId) }
        }
        return true
    }

    /**
     * Creates an account and selects it in the draft; false when the name is
     * empty or already taken (case-insensitive). [selectAsTo] selects the new
     * account as the transfer destination instead of the source.
     */
    fun createAccount(
        name: String,
        currency: Currency,
        initialBalance: Long = 0,
        selectAsTo: Boolean = false,
    ): Boolean {
        val trimmed = uniqueName(accounts.value, name) ?: return false
        launchWrite {
            val createdId = accountWrites.create(trimmed, currency, initialBalance)
            draftState.update { state ->
                state?.let {
                    if (selectAsTo) it.copy(toAccountId = createdId) else it.copy(accountId = createdId)
                }
            }
        }
        return true
    }

    fun deleteEntry(id: Long) {
        launchWrite { entryWrites.delete(id) }
    }
}
