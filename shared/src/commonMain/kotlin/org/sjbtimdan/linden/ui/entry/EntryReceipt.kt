package org.sjbtimdan.linden.ui.entry

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.sjbtimdan.linden.model.Entry

/**
 * The "already added" receipt shown after a save: holds the last saved entry and
 * whether it replaced an existing row, and offers undo (pull it back into the form)
 * and edit (re-open it as an edit). The receipt never touches the database; the
 * screen supplies what each action does.
 */
internal class EntryReceipt(
    private val onUndoAdd: (Entry) -> Unit,
    private val onEdit: (Entry) -> Unit,
) {
    private val _lastAdded = MutableStateFlow<Entry?>(null)

    /** The entry most recently saved from the screen; null while there is no receipt. */
    val lastAdded: StateFlow<Entry?> = _lastAdded.asStateFlow()

    private val _updated = MutableStateFlow(false)

    /** True when [lastAdded] came from an edit save, so the receipt reads "Updated". */
    val updated: StateFlow<Boolean> = _updated.asStateFlow()

    /** Shows [entry] as the most recent save. */
    fun record(entry: Entry, updated: Boolean) {
        _lastAdded.value = entry
        _updated.value = updated
    }

    /** Clears the receipt without touching the entry; the add becomes final. */
    fun dismiss() {
        _lastAdded.value = null
        _updated.value = false
    }

    /** Pulls the last added entry back into the form as a new draft. */
    fun undoAdd() {
        val entry = _lastAdded.value ?: return
        dismiss()
        onUndoAdd(entry)
    }

    /** Loads the last added entry back into the form as an edit of that row. */
    fun edit() {
        val entry = _lastAdded.value ?: return
        dismiss()
        onEdit(entry)
    }
}
