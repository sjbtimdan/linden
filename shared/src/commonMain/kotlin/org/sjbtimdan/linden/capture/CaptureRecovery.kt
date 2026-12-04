package org.sjbtimdan.linden.capture

import org.sjbtimdan.linden.time.AppClock
import org.sjbtimdan.linden.time.SystemClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A capture listener that can report whether the system still accepts calls for
 * it, and re-scan the notifications still in the shade.
 */
interface CaptureRecoveryListener {
    /**
     * Whether the notification manager still recognises this listener. Its
     * answer is a binder round-trip, so a stale registration reports false
     * instead of silently dropping every callback.
     */
    fun probe(): Boolean

    /** Captures the notifications still in the shade that were missed. */
    fun recoverMissed()
}

/**
 * Decides how to restore capture when the app returns to the foreground.
 *
 * A listener that answers [CaptureRecoveryListener.probe] is healthy, so it
 * only catches up on the shade: unbinding it would stop capture until the
 * system registers it again. With no listener at all, re-enabling the component
 * is the documented way to have the system bind it. A listener that fails the
 * probe is registered but dead — the system keeps its component enabled, so a
 * plain rebind is a no-op and only [restart] (unbind, then rebind) replaces it.
 *
 * Both paths are throttled because a reconnect takes the system a moment; a
 * second unbind while the first is still settling would leave the component
 * unregistered.
 */
class CaptureRecovery(
    private val listener: () -> CaptureRecoveryListener?,
    private val requestRebind: () -> Unit,
    private val restart: suspend () -> Unit,
    private val clock: AppClock = SystemClock,
    private val restartCooldown: Duration = 15.seconds,
) {
    private var lastRequestAtMillis: Long? = null

    /** @return true when capture was restarted rather than just re-scanned. */
    suspend fun recover(): Boolean {
        val current = listener()
        if (current != null && current.probe()) {
            current.recoverMissed()
            return false
        }
        val now = clock.now().toEpochMilliseconds()
        val lastRequest = lastRequestAtMillis
        if (lastRequest != null && now - lastRequest < restartCooldown.inWholeMilliseconds) return false
        lastRequestAtMillis = now
        if (current == null) requestRebind() else restart()
        return true
    }
}
