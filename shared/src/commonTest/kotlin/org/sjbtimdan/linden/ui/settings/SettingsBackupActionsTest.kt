package org.sjbtimdan.linden.ui.settings

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.sjbtimdan.linden.backup.LindenBackupManager
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.lindenDatabase
import org.sjbtimdan.linden.db.LindenDatabase
import org.sjbtimdan.linden.export.CsvExportManager
import org.sjbtimdan.linden.imports.IvyImporter
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.log.RecordingAppLogger
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.onTestMain
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.time.Duration.Companion.milliseconds

private const val TIMEOUT_MILLIS = 5_000L

class SettingsBackupActionsTest : StringSpec({
    "every operation starts idle" {
        onTestMain {
            val database = lindenDatabase()
            val actions = actions(database, EntryDao(database.entryQueries))

            actions.importState.value shouldBe BackupState.Idle
            actions.backupState.value shouldBe BackupState.Idle
            actions.restoreState.value shouldBe BackupState.Idle
            actions.exportState.value shouldBe BackupState.Idle
        }
    }

    "a successful backup reports Success and writes a restorable file" {
        onTestMain {
            val database = lindenDatabase()
            database.accountQueries.insert("Cash", "CHF", 500)
            val actions = actions(database, EntryDao(database.entryQueries))

            val bytes = ByteArrayOutputStream()
            actions.backupTo(bytes)

            withTimeout(TIMEOUT_MILLIS.milliseconds) { actions.backupState.first { it is BackupState.Success } }
            bytes.size().toLong() shouldBeGreaterThan 0L
        }
    }

    "a failed restore reports Error, logs the kind and leaves settings alone" {
        onTestMain {
            val database = lindenDatabase()
            val logger = RecordingAppLogger()
            var restored = false
            val actions = actions(
                database = database,
                entryDao = EntryDao(database.entryQueries),
                logger = logger,
                onRestored = { restored = true },
            )

            actions.restoreFrom(ByteArrayInputStream("garbage".encodeToByteArray()))

            val state = withTimeout(TIMEOUT_MILLIS.milliseconds) {
                actions.restoreState.first { it is BackupState.Error }
            }
            (state is BackupState.Error) shouldBe true
            restored shouldBe false
            logger.reports shouldContainExactly listOf(AppFailure.RestoreFailed)
        }
    }

    "a successful restore reloads the settings through the callback" {
        onTestMain {
            val source = lindenDatabase()
            source.accountQueries.insert("Cash", "CHF", 500)
            val bytes = ByteArrayOutputStream()
            LindenBackupManager(source).backupTo(bytes)

            val database = lindenDatabase()
            var restored = false
            val actions = actions(
                database = database,
                entryDao = EntryDao(database.entryQueries),
                onRestored = { restored = true },
            )

            actions.restoreFrom(ByteArrayInputStream(bytes.toByteArray()))

            withTimeout(TIMEOUT_MILLIS.milliseconds) { actions.restoreState.first { it is BackupState.Success } }
            restored shouldBe true
        }
    }

    "clear returns the state to idle" {
        onTestMain {
            val database = lindenDatabase()
            val actions = actions(database, EntryDao(database.entryQueries))

            actions.backupTo(ByteArrayOutputStream())
            withTimeout(TIMEOUT_MILLIS.milliseconds) { actions.backupState.first { it !is BackupState.Working } }

            actions.clearBackupState()

            actions.backupState.value shouldBe BackupState.Idle
        }
    }
})

private fun actions(
    database: LindenDatabase,
    entryDao: EntryDao,
    logger: AppLogger = NoOpAppLogger,
    onRestored: suspend () -> Unit = {},
) = SettingsBackupActions(
    importer = IvyImporter(database, clock = FakeClock()),
    backupManager = LindenBackupManager(database),
    csvExporter = CsvExportManager(entryDao),
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    logger = logger,
    onRestored = onRestored,
)
