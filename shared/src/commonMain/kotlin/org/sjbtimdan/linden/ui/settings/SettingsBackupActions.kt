package org.sjbtimdan.linden.ui.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.sjbtimdan.linden.backup.LindenBackupManager
import org.sjbtimdan.linden.backup.RestoreResult
import org.sjbtimdan.linden.export.CsvExportManager
import org.sjbtimdan.linden.imports.IvyImportResult
import org.sjbtimdan.linden.imports.IvyImporter
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.AppLogger
import java.io.InputStream
import java.io.OutputStream

/** State of a backup, restore, export or import operation; [T] is the success payload. */
sealed interface BackupState<out T> {
    data object Idle : BackupState<Nothing>
    data object Working : BackupState<Nothing>
    data class Success<T>(val value: T) : BackupState<T>
    data class Error(val message: String?) : BackupState<Nothing>
}

/**
 * The Settings screen's data-transfer operations — Ivy import, backup, restore and
 * CSV export — each exposing its own [BackupState]. Split from the preference
 * surface so a transfer's progress/error handling is tested without theme,
 * language and currency state, and so a failed transfer cannot be confused with a
 * failed preference write.
 */
internal class SettingsBackupActions(
    private val importer: IvyImporter,
    private val backupManager: LindenBackupManager,
    private val csvExporter: CsvExportManager,
    private val scope: CoroutineScope,
    private val logger: AppLogger,
    private val onRestored: suspend () -> Unit,
) {
    private val _importState = MutableStateFlow<BackupState<IvyImportResult>>(BackupState.Idle)
    val importState: StateFlow<BackupState<IvyImportResult>> = _importState.asStateFlow()

    private val _backupState = MutableStateFlow<BackupState<Unit>>(BackupState.Idle)
    val backupState: StateFlow<BackupState<Unit>> = _backupState.asStateFlow()

    private val _restoreState = MutableStateFlow<BackupState<RestoreResult>>(BackupState.Idle)
    val restoreState: StateFlow<BackupState<RestoreResult>> = _restoreState.asStateFlow()

    private val _exportState = MutableStateFlow<BackupState<Unit>>(BackupState.Idle)
    val exportState: StateFlow<BackupState<Unit>> = _exportState.asStateFlow()

    fun importIvy(input: InputStream) = run(AppFailure.ImportFailed, _importState) {
        withContext(Dispatchers.IO) { importer.import(input) }
    }

    fun clearImportState() {
        _importState.value = BackupState.Idle
    }

    fun backupTo(output: OutputStream) = run(AppFailure.BackupFailed, _backupState) {
        withContext(Dispatchers.IO) { backupManager.backupTo(output) }
    }

    fun clearBackupState() {
        _backupState.value = BackupState.Idle
    }

    fun restoreFrom(input: InputStream) = run(AppFailure.RestoreFailed, _restoreState) {
        val result = withContext(Dispatchers.IO) { backupManager.restoreFrom(input) }
        onRestored()
        result
    }

    fun clearRestoreState() {
        _restoreState.value = BackupState.Idle
    }

    fun exportCsv(output: OutputStream) = run(AppFailure.ExportFailed, _exportState) {
        withContext(Dispatchers.IO) { csvExporter.exportTo(output) }
    }

    fun clearExportState() {
        _exportState.value = BackupState.Idle
    }

    private fun <T> run(failure: AppFailure, state: MutableStateFlow<BackupState<T>>, block: suspend () -> T) {
        scope.launch {
            state.value = BackupState.Working
            state.value = try {
                BackupState.Success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.report(failure, e)
                BackupState.Error(e.message)
            }
        }
    }
}
