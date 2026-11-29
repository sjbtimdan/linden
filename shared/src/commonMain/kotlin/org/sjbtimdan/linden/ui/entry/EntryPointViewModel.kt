package org.sjbtimdan.linden.ui.entry

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.RatesFlowProvider
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.model.TransferEntry
import org.sjbtimdan.linden.predictions.QuickEntry
import org.sjbtimdan.linden.predictions.UpcomingRecurring
import org.sjbtimdan.linden.predictions.autoCategoryForAccount
import org.sjbtimdan.linden.time.AppClock
import org.sjbtimdan.linden.util.FlowPolicy

class EntryPointViewModel(
    entryDao: EntryDao,
    accountDao: AccountDao,
    categoryDao: CategoryDao,
    settingsDao: SettingsDao,
    ratesProvider: RatesFlowProvider,
    private val allEntries: StateFlow<List<Entry>>,
    initialHideEntryTotal: Boolean = false,
    private val clock: AppClock,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    private val onCaptureConsumed: suspend (Long, Entry) -> Unit = { _, _ -> },
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
) : EntryEditorViewModel(
    entryDao,
    accountDao,
    categoryDao,
    settingsDao,
    ratesProvider,
    initialHideTotal = initialHideEntryTotal,
    logger = logger,
    flowPolicy = flowPolicy,
) {
    /** Whether the ledger has any entry yet; drives the first-entry coach card. */
    val hasEntries: StateFlow<Boolean> = allEntries.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, allEntries.value.isNotEmpty())

    private val suggestions = EntrySuggestionsProvider(
        entryDao,
        categoryDao,
        accountDao,
        draft,
        viewModelScope,
        clock = clock,
        zone = zone,
        started = flowPolicy.started,
    )

    /** Totals, pace forecasts and the rates warning. */
    internal val totals = EntryTotals(
        allEntries = allEntries,
        visibleAccounts = visibleAccounts,
        draft = draft,
        defaultCurrency = defaultCurrency,
        rates = rates,
        ratesSeen = settingsDao.ratesSeenFlow(),
        clock = clock,
        zone = zone,
        scope = viewModelScope,
        policy = flowPolicy,
    )

    /** The "already added" receipt and its undo/edit actions. */
    internal val receipt = EntryReceipt(
        onUndoAdd = { entry ->
            deleteEntry(entry.id)
            _selectedType.value = entry.type
            draftState.value = EntryDraft.forEdit(entry).copy(editing = null)
        },
        onEdit = { entry ->
            _selectedType.value = entry.type
            draftState.value = EntryDraft.forEdit(entry)
        },
    )

    /** Session-scoped dismissals of predicted upcoming bills. */
    internal val dismissals = EntryDismissals(
        onDismissed = suggestions::dismissRecurring,
        onRestored = suggestions::restoreRecurring,
    )

    /** Most likely account ids for the current draft; only for new entries. */
    val accountSuggestions: StateFlow<List<Long>> get() = suggestions.accountSuggestions

    /** Most likely category ids for the current draft; only for new entries. */
    val categorySuggestions: StateFlow<List<Long>> get() = suggestions.categorySuggestions

    /** Most likely descriptions for the current draft; only for new entries. */
    val descriptionSuggestions: StateFlow<List<String>> get() = suggestions.descriptionSuggestions

    /** Whole entries the user is likely to repeat right now, time first with field matches boosted. */
    val quickEntries: StateFlow<List<QuickEntry>> get() = suggestions.quickEntries

    /** Recurring bills due within the next week, most imminent first. */
    val upcomingRecurring: StateFlow<List<UpcomingRecurring>> get() = suggestions.upcomingRecurring

    /**
     * Fills the draft from a quick-entry chip, keeping the current date and time
     * and any amount already entered.
     */
    fun applyQuickEntry(quickEntry: QuickEntry) = draftState.update { state ->
        state?.repeatEntry(quickEntry.entry)
    }

    /**
     * Sets the account and auto-fills the category with that account's most-used
     * one for a new, non-transfer entry, so the two most-related fields collapse
     * into one tap. Only the explicit account dropdown drives this: quick
     * entries, captures and account creation already set the category they mean,
     * and editing an existing entry never auto-mutates its category.
     */
    fun onAccountChangeWithAutoCategory(id: Long?) {
        onAccountChange(id)
        val state = draftState.value ?: return
        if (state.editing != null || state.type == EntryType.Transfer || id == null) return
        val categoryId = autoCategoryForAccount(
            entries = allEntries.value,
            type = state.type,
            accountId = id,
            currentCategoryId = state.categoryId,
            now = clock.now(),
            timeZone = zone,
        )
        if (categoryId != null && categoryId != state.categoryId) {
            onCategoryChange(categoryId)
        }
    }

    private val _selectedType = MutableStateFlow(EntryType.Expense)
    val selectedType: StateFlow<EntryType> = _selectedType.asStateFlow()

    /** Switches the entry type, carrying over the fields shared across types. */
    fun selectType(type: EntryType) {
        if (type == _selectedType.value) return
        _selectedType.value = type
        viewModelScope.launch {
            val previous = draftState.value
            draftState.value = when {
                previous == null || previous.type == type -> newEntryState(type)

                // A type flip on an edited entry still edits that row, so Add
                // updates it instead of quietly creating a duplicate.
                previous.editing != null -> previous.withType(type, categories.value)

                else -> newEntryState(type).carryOverCommonFields(previous)
            }
        }
    }

    /** Seeds the draft from the latest entry of the selected type, unless one already exists. */
    fun seedDraft() {
        viewModelScope.launch {
            if (draftState.value == null) {
                val seeded = newEntryState(_selectedType.value)
                // A capture draft can be loaded while the seed query runs; never
                // overwrite it (that would silently drop its sourceCaptureId).
                draftState.compareAndSet(null, seeded)
            }
        }
    }

    /**
     * Replaces the form with [draft], loaded from outside the screen: the
     * captured-payment inbox prefills amount, description and account. An
     * abandoned draft leaves its capture pending; a saved one consumes it.
     */
    fun loadDraft(draft: EntryDraft) {
        _selectedType.value = draft.type
        draftState.value = draft
    }

    /** A new draft of [type] prefilled from the latest entry of that type. */
    internal suspend fun newEntryState(type: EntryType): EntryDraft = EntryDraft.forNew(
        type,
        entryDao.latest(type),
        clock,
    )

    /** Resets the form to an empty draft of the selected type. */
    fun clearDraft() {
        receipt.dismiss()
        draftState.value = EntryDraft.forNew(_selectedType.value, clock = clock)
    }

    /** Guards [saveDraft] against a second tap while the first write is still in flight. */
    private val saving = MutableStateFlow(false)

    /**
     * Saves the current draft and resets the form prefilled from the saved entry.
     * A draft carrying an edited entry updates that row; a new draft inserts one.
     * Drafts only resolve against visible accounts: an account hidden while a
     * draft referenced it simply cannot be saved.
     */
    suspend fun saveDraft(): Boolean {
        val state = draftState.value ?: return false
        val entry = state.toEntry(visibleAccounts.value, categories.value) ?: return false
        if (!saving.compareAndSet(expect = false, update = true)) return false
        try {
            val updated = state.editing != null
            val saved = try {
                if (updated) {
                    entryDao.update(entry)
                    entry
                } else {
                    entry.withId(entryDao.create(entry))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                appLogger.report(AppFailure.WriteFailed, e)
                reportError()
                return false
            }
            receipt.record(saved, updated)
            state.sourceCaptureId?.let { consumeCapture(it, entry) }
            draftState.value = EntryDraft.forNew(entry.type, entry, clock)
            return true
        } finally {
            saving.value = false
        }
    }

    /**
     * Hands the capture a saved draft came from, together with the entry it
     * became, to the host — which removes it and remembers what the user's
     * entry teaches. The entry is already written, so a failed cleanup only
     * leaves the capture in the inbox for a manual dismiss — it must never
     * fail the save that succeeded.
     */
    private suspend fun consumeCapture(captureId: Long, entry: Entry) {
        try {
            onCaptureConsumed(captureId, entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            appLogger.report(AppFailure.CaptureWriteFailed, e)
        }
    }
}

/** Copy of an entry with its database-assigned [id], after an insert. */
private fun Entry.withId(id: Long): Entry = when (this) {
    is ExpenseEntry -> copy(id = id)
    is IncomeEntry -> copy(id = id)
    is TransferEntry -> copy(id = id)
}
