package org.sjbtimdan.linden.ui.accounts

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.AccountWrites
import org.sjbtimdan.linden.data.DaoWrites
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.HideEntryTotalSetting
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.domain.accounts.accountBalancesAtEnd
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.uniqueName
import org.sjbtimdan.linden.ui.SearchableListViewModel
import org.sjbtimdan.linden.util.FlowPolicy

class AccountListViewModel(
    private val accountDao: AccountDao,
    entryDao: EntryDao,
    settingsDao: SettingsDao,
    allEntries: StateFlow<List<Entry>>,
    initialHideEntryTotal: Boolean = false,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
    private val writes: DaoWrites = DaoWrites(),
) : SearchableListViewModel(logger, flowPolicy) {
    private val accountWrites: AccountWrites get() = writes.accounts ?: accountDao
    val defaultCurrency: StateFlow<Currency> = settingsDao.defaultCurrencyFlow().stateFlow(Currency.CHF)

    /** Whether amounts are masked by the "Hide totals" setting. */
    val hideTotal: StateFlow<Boolean> =
        HideEntryTotalSetting(settingsDao, initialHideEntryTotal, viewModelScope, appLogger).state

    private val searchableAccounts = accountDao.getAll().searchable()

    val accounts: StateFlow<List<Account>> = searchableAccounts.filtered

    /** Accounts referenced by at least one entry; their currency must not be changed. */
    val accountsWithEntries: StateFlow<Set<Long>> = entryDao.accountsWithEntries().stateFlow(emptySet())

    /**
     * Total value of each account in its own currency (minor units) across all
     * time, including future-dated entries: the initial balance plus the net of
     * every entry. The amount a hidden account would remove from the totals.
     */
    val allTimeBalances: StateFlow<Map<Long, Long>> = combine(
        searchableAccounts.all,
        allEntries,
    ) { accounts, entries ->
        accountBalancesAtEnd(entries, cutoff = null, accounts, zone)
            .associate { item -> item.account.id to item.balance }
    }.flowOn(computationDispatcher)
        .stateFlow(emptyMap())

    /** Hides or reveals [id]; hidden accounts stay in history but leave the ledger, pickers and filters. */
    fun setHidden(id: Long, hidden: Boolean) {
        launchWrite { accountDao.setHidden(id, hidden) }
    }

    /** Creates an account; returns false when the name is empty or already taken (case-insensitive). */
    fun createAccount(name: String, currency: Currency, initialBalance: Long = 0): Boolean {
        val trimmed = uniqueName(searchableAccounts.all.value, name) ?: return false
        launchWrite { accountWrites.create(trimmed, currency, initialBalance) }
        return true
    }

    /** Updates an account; returns false when the name is empty or taken by another account (case-insensitive). */
    fun updateAccount(account: Account): Boolean {
        val trimmed = uniqueName(searchableAccounts.all.value, account.name, excludingId = account.id) ?: return false
        launchWrite {
            val current = searchableAccounts.all.value.firstOrNull { it.id == account.id }
            val currencyChanged = current != null && current.currency != account.currency
            // Changing the currency of an account with entries would reinterpret
            // every historical entry in the new currency, so it is refused.
            if (currencyChanged && account.id in accountsWithEntries.value) return@launchWrite
            accountDao.update(account.copy(name = trimmed))
        }
        return true
    }

    /** Deletes an account; ignored when the account still has entries on it. */
    fun deleteAccount(id: Long) {
        launchWrite {
            if (id in accountsWithEntries.value) return@launchWrite
            accountDao.delete(id)
        }
    }
}
