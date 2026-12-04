package org.sjbtimdan.linden.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.sjbtimdan.linden.data.DatabaseDriverFactory
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.data.createLindenDatabase
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.appLogger
import kotlin.time.Duration.Companion.milliseconds

/**
 * Reads notifications from user-allowlisted apps and turns payment-like ones
 * into pending captures. The allowlist is checked before any content is read;
 * everything else returns untouched, and nothing reaches the ledger from here
 * — the user reviews and confirms each capture in the app.
 *
 * Declared in the manifest with BIND_NOTIFICATION_LISTENER_SERVICE and
 * `android:exported="false"`: only the system binds it, and only once the user
 * granted notification access.
 *
 * The system can stop delivering callbacks for hours (rebinding the service,
 * killing its process, freezing the app) without telling the user. The
 * listener therefore scans the notifications still in the shade on every
 * (re)connect and whenever the app returns to the foreground, capturing the
 * recent ones it has not handled; handled versions are remembered in the
 * settings table, so the catch-up cannot duplicate a capture or re-add one the
 * user already confirmed. Notifications dismissed before recovery are
 * unrecoverable.
 */
class PaymentCaptureListener : NotificationListenerService(), CaptureRecoveryListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isOngoing) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        scope.launch { serialized { processPostedWithRetry(sbn) } }
    }

    override fun onListenerConnected() {
        Log.i(TAG, "Listener connected")
        connected = this
        connectionGeneration++
        applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CONNECTED, System.currentTimeMillis())
            .apply()
        recoverActive()
    }

    override fun onListenerDisconnected() {
        Log.i(TAG, "Listener disconnected")
        if (connected === this) connected = null
        // The system dropped this registration (or is dropping it for our own
        // restart). Asking again re-enables a snoozed component and rebinds it;
        // a listener the user turned off stays off, because the system denies
        // the request without access.
        recover(applicationContext)
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        scope.cancel()
        super.onDestroy()
    }

    override fun recoverMissed() {
        recoverActive()
    }

    /**
     * A round-trip to the notification manager: it throws once this listener's
     * registration is gone, which is the state that silently drops every later
     * callback while the component still reads as enabled.
     */
    override fun probe(): Boolean = try {
        activeNotifications
        true
    } catch (_: SecurityException) {
        false
    } catch (e: Exception) {
        Log.w(TAG, "Cannot probe the listener registration", e)
        false
    }

    /**
     * Captures the notifications still in the shade, on the listener's IO scope:
     * reading the shade is a binder call. The connect and resume paths use the
     * same scope so neither blocks the main thread; posted notifications and the
     * catch-up are serialized by [mutex] and deduped by fingerprint.
     */
    private fun recoverActive() {
        scope.launch {
            val active = snapshotActive()
            serialized { catchUp(active) }
        }
    }

    private fun snapshotActive(): List<StatusBarNotification> = try {
        activeNotifications?.toList().orEmpty()
    } catch (e: Exception) {
        Log.w(TAG, "Cannot read the active notifications", e)
        emptyList()
    }

    private suspend fun serialized(block: suspend () -> Unit) {
        try {
            mutex.withLock { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Capture work failed", e)
        }
    }

    /** Captures the recent notifications still in the shade that this listener has not handled. */
    private suspend fun catchUp(active: List<StatusBarNotification>) {
        retrying(label = "catch-up notifications") { ingest ->
            // Filter by package before reading any content, so a non-allowlisted
            // app's notification is never parsed.
            val allowed = ingest.allowedPackages()
            val candidates = active
                .filter { it.packageName in allowed }
                .mapNotNull { it.toCandidate() }
            val result = ingest.catchUp(candidates)
            result.seeded?.let { Log.i(TAG, "Seeded $it active notifications") }
        }
    }

    /**
     * Reads the allowlist before the notification content: only an allowlisted
     * package is turned into a [CaptureCandidate]. Uses the same retry as the
     * catch-up, so one bad connection cannot drop the notification.
     */
    private suspend fun processPostedWithRetry(sbn: StatusBarNotification) {
        retrying(label = sbn.packageName) { ingest ->
            if (!ingest.isAllowed(sbn.packageName)) return@retrying
            val candidate = sbn.toCandidate() ?: return@retrying
            ingest.process(candidate)
        }
    }

    /**
     * Runs [block] against a repository, retrying a failed database write with a
     * fresh connection: a connection left in a bad state would otherwise make
     * every later capture fail until the process restarts.
     */
    private suspend fun retrying(label: String, block: suspend (CaptureIngest) -> Unit) {
        var lastError: Exception? = null
        for (attempt in 0 until PROCESS_ATTEMPTS) {
            if (attempt > 0) delay(RETRY_DELAY)
            try {
                val repository = sharedRepository(applicationContext)
                if (repository == null) {
                    lastError = IllegalStateException("Cannot open the database")
                } else {
                    block(CaptureIngest(repository))
                    return
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                discardSharedRepository()
            }
        }
        Log.w(TAG, "Failed to process $label", lastError)
        appLogger.report(
            AppFailure.CaptureWriteFailed,
            lastError ?: IllegalStateException("Cannot process $label"),
        )
    }

    private fun StatusBarNotification.toCandidate(): CaptureCandidate? = try {
        val notification = notification ?: return null
        if (isOngoing) return null
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        // Extras is a public Java field that can come back null after parcelling.
        val extras = notification.extras ?: return null
        CaptureCandidate(
            packageName = packageName,
            key = key,
            postTime = postTime,
            content = CaptureNotification(
                title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
                subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            ),
        )
    } catch (e: Exception) {
        // A third-party notification with malformed extras must not crash the listener.
        Log.w(TAG, "Cannot read a notification", e)
        null
    }

    companion object {
        private const val TAG = "PaymentCaptureListener"
        private const val PROCESS_ATTEMPTS = 3
        private val RETRY_DELAY = 500.milliseconds

        private const val PREFS = "paymentCaptureDiagnostics"
        private const val KEY_LAST_CONNECTED = "lastConnectedAtMillis"
        private const val ENABLED_LISTENERS_SETTING = "enabled_notification_listeners"

        /** How long the system gets to process an unbind before the rebind follows. */
        private const val RESTART_SETTLE_MILLIS = 1_000L

        /** How long one rebind gets to produce a fresh registration. */
        private const val RECONNECT_TIMEOUT_MILLIS = 5_000L
        private const val RECONNECT_POLL_MILLIS = 100L
        private const val RESTART_ATTEMPTS = 3

        @Volatile
        private var connected: PaymentCaptureListener? = null

        @Volatile
        private var connectionGeneration = 0

        @Volatile
        private var appContext: Context? = null

        @Volatile
        private var repository: CaptureRepository? = null

        @Volatile
        private var driver: SqlDriver? = null

        private val lock = Any()
        private val recoveryLock = Mutex()
        private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val recovery: CaptureRecovery by lazy {
            CaptureRecovery(
                listener = { connected },
                requestRebind = { requestRebindForCurrentContext() },
                restart = { restartListener() },
            )
        }

        /**
         * Called when the app returns to the foreground. The system can drop the
         * listener's registration without telling the app — the component still
         * reads as enabled and only a fresh registration resumes callbacks — so
         * ask the system for the active notifications as a liveness probe and
         * recover accordingly.
         */
        fun recover(context: Context) {
            val app = context.applicationContext
            appContext = app
            recoveryScope.launch {
                if (!isListenerAccessGranted(app)) return@launch
                recoveryLock.withLock { recovery.recover() }
            }
        }

        /**
         * The documented way to bring back a listener the system snoozed or
         * never bound: re-enable its component and let the system bind it.
         */
        private fun requestRebindForCurrentContext() {
            val context = appContext ?: return
            Log.w(TAG, "Listener not connected (${describeInactivity(context)}); requesting a rebind")
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(context, PaymentCaptureListener::class.java),
                )
            } catch (e: Exception) {
                Log.w(TAG, "Cannot request a listener rebind", e)
            }
        }

        /**
         * Replaces a listener the system still registers as enabled but no
         * longer serves. A plain rebind is a no-op in that state, so the
         * registration is unbound first and rebound only after the system has
         * processed the unbind: both are binder calls handled on separate
         * threads, and issuing them back to back can leave the component
         * snoozed — capture off until the process dies.
         */
        private suspend fun restartListener() {
            val context = appContext ?: return
            val component = ComponentName(context, PaymentCaptureListener::class.java)
            val generation = connectionGeneration
            Log.w(TAG, "Listener is registered but dead (${describeInactivity(context)}); restarting it")
            unbindRegistration(component)
            delay(RESTART_SETTLE_MILLIS)
            repeat(RESTART_ATTEMPTS) { attempt ->
                try {
                    NotificationListenerService.requestRebind(component)
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot rebind the listener", e)
                }
                if (awaitReconnect(generation)) {
                    Log.i(TAG, "Listener restarted")
                    return
                }
                if (attempt < RESTART_ATTEMPTS - 1) delay(RESTART_SETTLE_MILLIS)
            }
            Log.w(TAG, "Listener did not come back after a restart")
            appLogger.report(
                AppFailure.CaptureRecoveryFailed,
                IllegalStateException("Listener did not reconnect"),
            )
        }

        /**
         * Drops the listener's registration. From API 34 the component can be
         * unbound without a live token, which also covers a registration the
         * system lost; before that only the connected instance can unbind
         * itself.
         */
        private fun unbindRegistration(component: ComponentName) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    NotificationListenerService.requestUnbind(component)
                } else {
                    connected?.requestUnbind()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Cannot unbind the listener before restarting it", e)
            }
        }

        /** Waits for the system to deliver a connection newer than [generation]. */
        private suspend fun awaitReconnect(generation: Int): Boolean {
            repeat((RECONNECT_TIMEOUT_MILLIS / RECONNECT_POLL_MILLIS).toInt()) {
                if (connectionGeneration > generation) return true
                delay(RECONNECT_POLL_MILLIS)
            }
            return connectionGeneration > generation
        }

        /** How long the listener has been without a connection, for the recovery log. */
        private fun describeInactivity(context: Context): String {
            val lastConnected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_CONNECTED, 0L)
            if (lastConnected == 0L) return "no recorded connection"
            val staleMinutes = (System.currentTimeMillis() - lastConnected) / 60_000L
            return "inactive for ~$staleMinutes minutes"
        }

        /**
         * Mirrors `NotificationManagerCompat.getEnabledListenerPackages` without another
         * dependency, matching the package because OEMs store the component short-form
         * (`pkg/.Listener`) where a flattened-component comparison would fail.
         */
        private fun isListenerAccessGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, ENABLED_LISTENERS_SETTING)
            return enabled?.split(':')?.any { entry ->
                entry.substringBefore('/').equals(context.packageName, ignoreCase = true)
            } == true
        }

        /**
         * One database connection for the process, shared by every bind of the
         * listener and never closed while healthy — the app's own connection
         * lives just as long. Null when the database cannot be opened; then
         * nothing is captured rather than crashing the listener.
         */
        private suspend fun sharedRepository(context: Context): CaptureRepository? {
            repository?.let { return it }
            val created = try {
                val newDriver = DatabaseDriverFactory(context).createDriver()
                try {
                    val database = createLindenDatabase(newDriver)
                    CaptureRepository(SettingsDao(database.settingsQueries)) to newDriver
                } catch (e: Exception) {
                    closeQuietly(newDriver)
                    throw e
                }
            } catch (e: Exception) {
                appLogger.report(AppFailure.CaptureDbOpenFailed, e)
                return null
            }
            synchronized(lock) {
                repository?.let {
                    created.second.close()
                    return it
                }
                driver = created.second
                repository = created.first
            }
            return created.first
        }

        /** Drops the cached connection so the next attempt opens a fresh one. */
        private fun discardSharedRepository() {
            synchronized(lock) {
                repository = null
                driver?.let(::closeQuietly)
                driver = null
            }
        }

        private fun closeQuietly(closable: SqlDriver) {
            try {
                closable.close()
            } catch (_: Exception) {
                // A connection that cannot close is already unusable.
            }
        }
    }
}
