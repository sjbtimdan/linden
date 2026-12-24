package org.sjbtimdan.linden.capture

import android.content.Context
import android.util.Log

/**
 * Diagnostics for the notification listener: a persisted ring of recent capture
 * events plus the last-connection bookkeeping, so the listener's state can be
 * pulled from logcat without force-stopping it (which destabilizes the
 * registration). Kept separate from [PaymentCaptureListener] so the recovery
 * and capture paths stay readable.
 */
internal class CaptureDiagnostics {
    private val lock = Any()
    private var eventLog: CaptureEventLog? = null

    fun recordEvent(context: Context, message: String) {
        Log.i(TAG, "capture: $message")
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(lock) {
            val log = loadEventLog(prefs.getString(KEY_EVENT_LOG, null))
            log.record(CaptureEvent(System.currentTimeMillis(), message))
            prefs.edit().putString(KEY_EVENT_LOG, log.toJson()).apply()
        }
    }

    fun dumpEventLog(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val events = synchronized(lock) {
            loadEventLog(prefs.getString(KEY_EVENT_LOG, null)).snapshot()
        }
        events.forEach { Log.i(TAG, "history: ${it.atMillis} ${it.message}") }
    }

    fun markConnected(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CONNECTED, System.currentTimeMillis())
            .apply()
    }

    fun describeInactivity(context: Context): String {
        val lastConnected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CONNECTED, 0L)
        return inactivityDescription(lastConnected, System.currentTimeMillis())
    }

    /** The cached ring, or the one decoded from [raw]; only called while holding [lock]. */
    private fun loadEventLog(raw: String?): CaptureEventLog =
        eventLog ?: CaptureEventLog.fromJson(raw).also { eventLog = it }

    private companion object {
        const val TAG = "PaymentCaptureListener"
        const val PREFS = "paymentCaptureDiagnostics"
        const val KEY_EVENT_LOG = "eventLog"
        const val KEY_LAST_CONNECTED = "lastConnectedAtMillis"
    }
}
