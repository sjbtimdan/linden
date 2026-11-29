package org.sjbtimdan.linden.ui.entry

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.sjbtimdan.linden.predictions.UpcomingRecurring

/**
 * Session-scoped dismissals of predicted upcoming bills, with the undo offer shown
 * after a dismissal. Nothing is persisted: the recurrence detector re-surfaces a
 * bill the user logs again. [onDismissed]/[onRestored] are the predictor's
 * suppression hooks.
 */
internal class EntryDismissals(
    private val onDismissed: (String) -> Unit,
    private val onRestored: (String) -> Unit,
) {
    private val _lastDismissed = MutableStateFlow<String?>(null)

    /**
     * The description of the most recently dismissed upcoming bill, shown as an
     * undo offer; null while there is nothing to undo.
     */
    val lastDismissed: StateFlow<String?> = _lastDismissed.asStateFlow()

    /** Hides [upcoming] for the session. */
    fun dismiss(upcoming: UpcomingRecurring) {
        val description = upcoming.entry.description.orEmpty()
        onDismissed(description)
        _lastDismissed.value = description
    }

    /** Reverts the last dismissal, restoring recurring detection for it. */
    fun undo() {
        val description = _lastDismissed.value ?: return
        _lastDismissed.value = null
        onRestored(description)
    }

    /** Clears the undo offer without restoring; the dismissal becomes final. */
    fun clear() {
        _lastDismissed.value = null
    }
}
