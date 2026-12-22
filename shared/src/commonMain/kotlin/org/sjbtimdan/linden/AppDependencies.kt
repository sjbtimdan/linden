package org.sjbtimdan.linden

import app.cash.sqldelight.db.SqlDriver
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import org.sjbtimdan.linden.backup.LindenBackupManager
import org.sjbtimdan.linden.capture.CaptureRepository
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.AccountSeed
import org.sjbtimdan.linden.data.BudgetDao
import org.sjbtimdan.linden.data.CategoryBudgetService
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.DefaultDataSeeder
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.FxRateDao
import org.sjbtimdan.linden.data.FxRatesFetcher
import org.sjbtimdan.linden.data.FxRatesRepository
import org.sjbtimdan.linden.data.FxRatesSource
import org.sjbtimdan.linden.data.RatesFlowProvider
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.data.createLindenDatabase
import org.sjbtimdan.linden.db.LindenDatabase
import org.sjbtimdan.linden.export.CsvExportManager
import org.sjbtimdan.linden.imports.IvyImporter
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.AppLanguage
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.ThemeMode
import org.sjbtimdan.linden.time.SystemClock
import org.sjbtimdan.linden.ui.accounts.AccountListViewModel
import org.sjbtimdan.linden.ui.budget.BudgetViewModel
import org.sjbtimdan.linden.ui.capture.CaptureSettingsViewModel
import org.sjbtimdan.linden.ui.capture.CapturedPaymentsViewModel
import org.sjbtimdan.linden.ui.categories.CategoryListViewModel
import org.sjbtimdan.linden.ui.entry.EntryPointViewModel
import org.sjbtimdan.linden.ui.insights.InsightsViewModel
import org.sjbtimdan.linden.ui.ledger.LedgerViewModel
import org.sjbtimdan.linden.ui.rates.RatesViewModel
import org.sjbtimdan.linden.ui.settings.SettingsViewModel
import org.sjbtimdan.linden.ui.spendingtype.SpendingTypeViewModel
import org.sjbtimdan.linden.util.FlowPolicy
import org.sjbtimdan.linden.util.stateFlow

/**
 * Composition root owning every long-lived dependency of the app.
 * DAOs, the repository and the start screen's ViewModels are created eagerly;
 * screen-scoped ViewModels are created on first use, so their database and
 * aggregation subscriptions never run for a screen that was not opened. Only
 * [httpClient] stays lazy — building its engine is the one genuinely expensive
 * step, and tests injecting a fake FX source never trigger it.
 */
class AppDependencies(
    val database: LindenDatabase,
    val initialTheme: ThemeMode,
    val initialCurrency: Currency,
    initialHideEntryTotal: Boolean,
    initialLanguage: AppLanguage,
    val firstRun: Boolean,
    fxRatesSource: FxRatesSource?,
    private val logger: AppLogger = NoOpAppLogger,
    private val flowPolicy: FlowPolicy = FlowPolicy.Production,
) {
    val settingsDao = SettingsDao(database.settingsQueries)
    val accountDao = AccountDao(database.accountQueries)
    val categoryDao = CategoryDao(database.categoryQueries)
    val entryDao = EntryDao(database.entryQueries)
    val fxRateDao = FxRateDao(database.fxRateQueries)
    val budgetDao = BudgetDao(database.budgetQueries)
    val seeder = DefaultDataSeeder(database)
    val captureRepository = CaptureRepository(settingsDao)
    private val httpClientLazy = lazy {
        HttpClient {
            install(HttpTimeout) {
                // Generous timeouts: rates are fetched over a network that may be slow.
                requestTimeoutMillis = 60_000
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = 60_000
            }
        }
    }
    val httpClient: HttpClient by httpClientLazy
    val fxRatesRepository = FxRatesRepository(
        fxRateDao,
        fxRatesSource ?: FxRatesFetcher(httpClient),
        clock = SystemClock,
    )

    /** App-wide scope for the shared [ratesProvider]; lives as long as the dependencies. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * The default currency and its FX rates as state flows, shared by every screen
     * that converts amounts, so they observe one subscription instead of each
     * screen querying the settings and rates tables independently.
     */
    val ratesProvider = RatesFlowProvider(settingsDao, fxRatesRepository, appScope, flowPolicy.started)

    /**
     * Every entry as one shared state flow. The screens that need rows across all
     * time (insights, all-time balances, the entry screen total, the ledger's
     * "All" period) observe this instead of each querying and re-mapping the
     * whole table independently on every change.
     */
    val allEntries: StateFlow<List<Entry>> =
        entryDao.getAll().stateFlow(appScope, emptyList(), flowPolicy.started)

    val backupManager = LindenBackupManager(database)
    val csvExportManager = CsvExportManager(entryDao)

    // The start screen's ViewModels and the always-visible chrome's are created
    // eagerly; every other screen's are created the first time that screen is
    // shown (see below).
    val settingsViewModel = SettingsViewModel(
        settingsDao,
        IvyImporter(database, clock = SystemClock),
        backupManager,
        csvExportManager,
        initialTheme,
        initialCurrency,
        initialHideEntryTotal,
        initialLanguage,
        logger = logger,
        flowPolicy = flowPolicy,
    )
    val ratesViewModel = RatesViewModel(
        settingsDao,
        fxRatesRepository,
        clock = SystemClock,
        logger = logger,
        flowPolicy = flowPolicy,
    )
    val entryViewModel = EntryPointViewModel(
        entryDao,
        accountDao,
        categoryDao,
        settingsDao,
        ratesProvider,
        allEntries,
        initialHideEntryTotal = initialHideEntryTotal,
        clock = SystemClock,
        onCaptureConsumed = { captureId, entry -> captureRepository.completeCapture(captureId, entry) },
        logger = logger,
        flowPolicy = flowPolicy,
    )
    val capturedPaymentsViewModel = CapturedPaymentsViewModel(
        captureRepository,
        accountDao,
        categoryDao,
        clock = SystemClock,
        flowPolicy = flowPolicy,
    )

    // Screen-scoped ViewModels are created on first use: each owns several
    // database and aggregation subscriptions, so building them at startup made
    // every screen's flows run from launch even when that screen was never
    // opened. The ledger delegate is separate so the host can dismiss its dialog
    // without forcing the ledger to exist.
    private val ledgerViewModelLazy = lazy {
        LedgerViewModel(
            entryDao,
            accountDao,
            categoryDao,
            settingsDao,
            budgetDao,
            ratesProvider,
            allEntries,
            clock = SystemClock,
            logger = logger,
            flowPolicy = flowPolicy,
        )
    }
    val ledgerViewModel: LedgerViewModel by ledgerViewModelLazy

    /** The ledger ViewModel if a screen has created it, without creating it. */
    fun ledgerViewModelIfCreated(): LedgerViewModel? =
        if (ledgerViewModelLazy.isInitialized()) ledgerViewModelLazy.value else null

    val categoryListViewModel: CategoryListViewModel by lazy {
        CategoryListViewModel(categoryDao, CategoryBudgetService(database), entryDao, logger, flowPolicy)
    }
    val accountListViewModel: AccountListViewModel by lazy {
        AccountListViewModel(
            accountDao,
            entryDao,
            settingsDao,
            allEntries,
            initialHideEntryTotal = initialHideEntryTotal,
            logger = logger,
            flowPolicy = flowPolicy,
        )
    }
    val budgetViewModel: BudgetViewModel by lazy {
        BudgetViewModel(
            budgetDao,
            categoryDao,
            settingsDao,
            initialHideEntryTotal = initialHideEntryTotal,
            logger = logger,
            flowPolicy = flowPolicy,
        )
    }
    val insightsViewModel: InsightsViewModel by lazy {
        InsightsViewModel(
            entryDao,
            settingsDao,
            ratesProvider,
            budgetDao,
            allEntries,
            initialHideEntryTotal = initialHideEntryTotal,
            clock = SystemClock,
            logger = logger,
            flowPolicy = flowPolicy,
        )
    }
    val spendingTypeViewModel: SpendingTypeViewModel by lazy {
        SpendingTypeViewModel(
            entryDao,
            settingsDao,
            ratesProvider,
            allEntries,
            initialHideEntryTotal = initialHideEntryTotal,
            clock = SystemClock,
            logger = logger,
            flowPolicy = flowPolicy,
        )
    }
    val captureSettingsViewModel: CaptureSettingsViewModel by lazy {
        CaptureSettingsViewModel(captureRepository, accountDao, categoryDao, flowPolicy)
    }

    /**
     * Completes the first-run setup: persists the chosen language, theme and
     * default currency, then seeds the starter categories and the accounts the
     * user set up in the wizard. Called once from the first-run screen before
     * the app is shown.
     */
    suspend fun completeFirstRun(
        language: AppLanguage,
        currency: Currency,
        theme: ThemeMode,
        accounts: List<AccountSeed>,
    ) {
        settingsDao.setLanguage(language)
        settingsDao.setTheme(theme)
        settingsDao.setDefaultCurrency(currency)
        seeder.seedIfEmpty(accounts)
    }

    /**
     * Releases the app-wide scope and, if it was ever built, the HTTP client.
     * Called when [AppRootViewModel] is cleared (activity finishing, not a
     * configuration change).
     */
    fun close() {
        appScope.cancel()
        if (httpClientLazy.isInitialized()) httpClientLazy.value.close()
    }
}

suspend fun createAppDependencies(
    driver: SqlDriver,
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
): AppDependencies {
    val database = createLindenDatabase(driver)
    val settingsDao = SettingsDao(database.settingsQueries)
    val initialTheme = settingsDao.getTheme()
    val initialCurrency = settingsDao.getDefaultCurrency()
    val initialHideEntryTotal = settingsDao.getHideEntryTotal()
    val initialLanguage = settingsDao.getLanguage()
    // On a fresh install the user has not chosen a currency yet: seeding is
    // deferred until the first-run screen completes, so the starter accounts
    // are created in the currency the user actually picks.
    val firstRun = !settingsDao.hasDefaultCurrency()
    return AppDependencies(
        database,
        initialTheme,
        initialCurrency,
        initialHideEntryTotal,
        initialLanguage,
        firstRun,
        null,
        logger,
        flowPolicy,
    )
}
