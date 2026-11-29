package org.sjbtimdan.linden.ui.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.sjbtimdan.linden.backup.LindenBackupManager
import org.sjbtimdan.linden.data.HideEntryTotalSetting
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.export.CsvExportManager
import org.sjbtimdan.linden.imports.IvyImporter
import org.sjbtimdan.linden.log.AppFailure
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.AppLanguage
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ThemeMode
import org.sjbtimdan.linden.ui.AppViewModel
import org.sjbtimdan.linden.util.FlowPolicy

/**
 * The Settings screen's preferences — theme, default currency, language and the
 * hidden-totals mask — kept in sync with the settings table. Data transfers (import,
 * backup, restore, export) live in [backup].
 */
class SettingsViewModel(
    private val settingsDao: SettingsDao,
    importer: IvyImporter,
    backupManager: LindenBackupManager,
    csvExporter: CsvExportManager,
    initialTheme: ThemeMode,
    initialCurrency: Currency,
    initialHideEntryTotal: Boolean = false,
    initialLanguage: AppLanguage = AppLanguage.SYSTEM,
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
) : AppViewModel(logger, flowPolicy) {
    private val _themeMode = MutableStateFlow(initialTheme)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _defaultCurrency = MutableStateFlow(initialCurrency)
    val defaultCurrency: StateFlow<Currency> = _defaultCurrency.asStateFlow()

    private val _language = MutableStateFlow(initialLanguage)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val hideEntryTotalSetting = HideEntryTotalSetting(
        settingsDao,
        initialHideEntryTotal,
        viewModelScope,
        appLogger,
    )

    val hideEntryTotal: StateFlow<Boolean> = hideEntryTotalSetting.state

    /** Import, backup, restore and export, each with its own progress state. */
    internal val backup = SettingsBackupActions(
        importer = importer,
        backupManager = backupManager,
        csvExporter = csvExporter,
        scope = viewModelScope,
        logger = logger,
        onRestored = ::reloadSettings,
    )

    init {
        // Keep theme, language and currency in sync with the settings table: the
        // first-run screen writes them before the app is shown, and a restored
        // backup can change them too. The optimistic updates in [setThemeMode],
        // [setLanguage] and [setDefaultCurrency] still apply instantly.
        viewModelScope.launch {
            settingsDao.themeFlow().collect { _themeMode.value = it }
        }
        viewModelScope.launch {
            settingsDao.languageFlow().collect { _language.value = it }
        }
        viewModelScope.launch {
            settingsDao.defaultCurrencyFlow().collect { _defaultCurrency.value = it }
        }
    }

    fun setThemeMode(mode: ThemeMode) = setOptimistic(_themeMode, mode, settingsDao::setTheme)

    fun setDefaultCurrency(currency: Currency) =
        setOptimistic(_defaultCurrency, currency, settingsDao::setDefaultCurrency)

    fun setLanguage(language: AppLanguage) = setOptimistic(_language, language, settingsDao::setLanguage)

    fun setHideEntryTotal(hidden: Boolean) = hideEntryTotalSetting.set(hidden)

    /** Re-reads theme, currency and language so the UI reflects a restored backup. */
    private suspend fun reloadSettings() {
        _themeMode.value = settingsDao.getTheme()
        _defaultCurrency.value = settingsDao.getDefaultCurrency()
        _language.value = settingsDao.getLanguage()
    }

    private fun <T> setOptimistic(state: MutableStateFlow<T>, value: T, persist: suspend (T) -> Unit) {
        state.value = value
        viewModelScope.launch {
            try {
                persist(value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                appLogger.report(AppFailure.WriteFailed, e)
            }
        }
    }
}
