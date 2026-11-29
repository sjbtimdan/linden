package org.sjbtimdan.linden.ui.entry

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.time.AppClock

/**
 * The selected entry type and the draft that belongs to it. Switching types
 * carries over the fields shared across types; seeding fills an empty draft
 * from the latest entry of the selected type. Kept out of [EntryPointViewModel]
 * so the carry-over rules can be read and tested without the save surface.
 */
internal class EntryTypeSwitcher(
    private val entryDao: EntryDao,
    private val draft: MutableStateFlow<EntryDraft?>,
    private val categories: StateFlow<List<Category>>,
    private val clock: AppClock,
    private val scope: CoroutineScope,
) {
    private val _selectedType = MutableStateFlow(EntryType.Expense)

    /** The type the form is currently creating or editing. */
    val selectedType: StateFlow<EntryType> = _selectedType.asStateFlow()

    /** Switches the entry type, carrying over the fields shared across types. */
    fun selectType(type: EntryType) {
        if (type == _selectedType.value) return
        _selectedType.value = type
        scope.launch {
            val previous = draft.value
            draft.value = when {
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
        scope.launch {
            if (draft.value == null) {
                val seeded = newEntryState(_selectedType.value)
                // A capture draft can be loaded while the seed query runs; never
                // overwrite it (that would silently drop its sourceCaptureId).
                draft.compareAndSet(null, seeded)
            }
        }
    }

    /** Points the switcher at a draft loaded from outside the screen. */
    fun loadDraft(draft: EntryDraft) {
        _selectedType.value = draft.type
        this.draft.value = draft
    }

    /** Resets the form to an empty draft of the selected type. */
    fun clearDraft() {
        draft.value = EntryDraft.forNew(_selectedType.value, clock = clock)
    }

    /** A new draft of [type] prefilled from the latest entry of that type. */
    suspend fun newEntryState(type: EntryType): EntryDraft = EntryDraft.forNew(
        type,
        entryDao.latest(type),
        clock,
    )
}
