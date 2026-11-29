package org.sjbtimdan.linden.util

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted

/**
 * How a ViewModel's flows are shared and which dispatcher runs their computation.
 *
 * Production uses [Production]: flows start with their first collector and stop
 * shortly after the last one leaves, and CPU-bound aggregation runs off the main
 * thread. Tests inject [SharingStarted.Eagerly] plus their own dispatcher so a
 * `StateFlow.value` read returns a computed value without a collector — no
 * process-wide switch is involved.
 */
data class FlowPolicy(
    val started: SharingStarted = ScreenStateSharing,
    val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    companion object {
        val Production = FlowPolicy()
    }
}
