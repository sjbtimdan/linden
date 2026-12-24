package org.sjbtimdan.linden.capture

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import org.sjbtimdan.linden.data.DatabaseDriverFactory
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.data.createLindenDatabase
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.appLogger

/**
 * One database connection for the process, shared by every bind of the listener
 * and never closed while healthy — the app's own connection lives just as long.
 * Returns null when the database cannot be opened; then nothing is captured
 * rather than crashing the listener.
 */
internal class CaptureRepositoryPool {
    @Volatile
    private var repository: CaptureRepository? = null

    @Volatile
    private var driver: SqlDriver? = null

    private val lock = Any()

    suspend fun get(context: Context): CaptureRepository? {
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
    fun discard() {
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
