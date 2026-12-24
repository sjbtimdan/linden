package org.sjbtimdan.linden.ui.ledger

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.essential_breakdown_info
import org.sjbtimdan.linden.ui.BackHandler
import org.sjbtimdan.linden.ui.ErrorSnackbar
import org.sjbtimdan.linden.ui.LocalBottomBarContentPadding
import org.sjbtimdan.linden.ui.insights.PaceConfidence
import org.sjbtimdan.linden.ui.screenContainerWithIme

@Composable
fun LedgerScreen(
    viewModel: LedgerViewModel,
    onNavigateToEntry: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToCategories: () -> Unit = {},
) {
    // One snapshot for the whole chrome (tabs, filters, period bar, totals) plus one
    // per rendered region: rows and their total can never come from different
    // emissions, and the screen collects five flows instead of twenty-seven.
    val chrome by viewModel.chrome.collectAsState()
    val accounts = chrome.accounts
    val visibleAccounts = chrome.visibleAccounts
    val categories = chrome.categories
    val searchQuery = chrome.searchQuery
    val typeFilter = chrome.typeFilter
    val amountFilter = chrome.amountFilter
    val showFuture = chrome.showFuture
    val upcomingCount = chrome.upcomingCount
    val periodSelection = chrome.periodSelection
    val defaultCurrency = chrome.defaultCurrency
    val hideTotal = chrome.hideTotal
    val viewMode = chrome.viewMode
    val categoryFilter = chrome.categoryFilter
    val accountFilter = chrome.accountFilter
    val hasAnyEntries = chrome.hasAnyEntries
    // The surplus/deficit with wants excluded, shown in the header only on the
    // categories view while the period has any wants.
    val totalWithoutWants by viewModel.categoryTotalWithoutWants.collectAsState()
    val showBreakdownDialog by viewModel.showEssentialBreakdown.collectAsState()
    // The root only needs to know whether the dialog is open, for back handling;
    // its host collects the draft so typing does not recompose the whole ledger.
    val hasDialogFlow = remember(viewModel) {
        viewModel.dialogUiState.map { it.draft != null }.distinctUntilChanged()
    }
    val hasDialog by hasDialogFlow.collectAsState(initial = viewModel.dialogUiState.value.draft != null)

    val todayDate = viewModel.today()
    val periodStart = periodSelection.period.windowStart(periodSelection.anchor)
    val periodEnd = periodSelection.period.windowEnd(periodSelection.anchor)

    // Adjust Balance targets today's balance, so it is only offered while the shown
    // window contains today.
    val periodSpansToday = periodSelection.period.includes(todayDate, periodSelection.anchor)
    // The show-future toggle only matters while the shown window still holds days
    // after today to reveal: its end lies strictly after today (or it is the
    // unbounded All). A window closing today — a Week on its last day, a Day view,
    // a period seen on its final day — never hides anything, so the toggle would be
    // a no-op there.
    val showFutureRelevant = periodEnd == null ||
        (periodStart != null && periodStart <= todayDate && todayDate < periodEnd)

    var adjustState by remember { mutableStateOf<AdjustBalanceDialogState?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    // Starts collapsed so the tabs, period bar and list lead; active filters stay
    // visible as removable chips below the period bar.
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    var requestSearchFocus by remember { mutableStateOf(false) }

    // The filter icon lights up while any narrowing is active, including a
    // non-blank search.
    val hasActiveFilters = listOf(
        searchQuery.isNotBlank(),
        typeFilter != null,
        categoryFilter != null,
        accountFilter != null,
        amountFilter != null,
    ).any { it }

    // The surplus/deficit on essentials is a period-level total, so it hides
    // under search, category, account and amount filters — the type filter
    // (expenses vs income) is already reflected in the computed value.
    val essentialRelevant = searchQuery.isBlank() &&
        categoryFilter == null &&
        accountFilter == null &&
        amountFilter == null

    // The one-line Pace strip belongs to the default current-month entries view:
    // a filtered or future-inclusive list no longer describes the whole month.
    val paceRelevant = viewMode == LedgerViewMode.Entries &&
        periodSelection.period == LedgerPeriod.Month &&
        periodSelection.period.includes(todayDate, periodSelection.anchor) &&
        !hideTotal &&
        !showFuture &&
        !filtersExpanded &&
        searchQuery.isBlank() &&
        typeFilter == null &&
        amountFilter == null &&
        categoryFilter == null &&
        accountFilter == null

    LaunchedEffect(requestSearchFocus) {
        if (requestSearchFocus) {
            searchFocusRequester.requestFocus()
            requestSearchFocus = false
        }
    }

    BackHandler(enabled = !hasDialog && (categoryFilter != null || accountFilter != null)) {
        viewModel.exitDrillDown()
    }

    BackHandler(enabled = hasDialog) {
        viewModel.dismissDialog()
    }

    BackHandler(enabled = showBreakdownDialog) {
        viewModel.setEssentialBreakdownShown(false)
    }

    if (showBreakdownDialog) {
        EssentialBreakdownDialog(
            breakdown = viewModel.essentialBreakdown,
            currency = defaultCurrency,
            onDismiss = { viewModel.setEssentialBreakdownShown(false) },
        )
    }

    viewModel.ErrorSnackbar(snackbarHostState)

    // Distance the outgoing/incoming view slides during a mode switch.
    val viewModeSlide = with(LocalDensity.current) { 16.dp.roundToPx() }

    Column(
        modifier = Modifier.screenContainerWithIme(),
    ) {
        // The view-mode tabs share their row with the filter entry point, so the
        // period bar below has room for the period label, the show-future toggle
        // and the period total on a phone.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LedgerViewModeTabs(
                viewMode = viewMode,
                onSelect = viewModel::setViewMode,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            LedgerFilterActions(
                hasActiveFilters = hasActiveFilters,
                onToggle = {
                    if (!filtersExpanded) requestSearchFocus = true
                    filtersExpanded = !filtersExpanded
                },
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LedgerFilterPanel(
            expanded = filtersExpanded,
            viewMode = viewMode,
            searchQuery = searchQuery,
            onSearchQueryChange = viewModel::setSearchQuery,
            categories = categories,
            accounts = visibleAccounts,
            activeCategoryId = categoryFilter,
            activeAccountId = accountFilter,
            onCategorySelected = viewModel::setCategoryFilter,
            onAccountSelected = viewModel::setAccountFilter,
            focusRequester = searchFocusRequester,
            typeFilter = typeFilter,
            onTypeFilterChange = viewModel::setTypeFilter,
            amountFilter = amountFilter,
            onAmountFilterChange = viewModel::setAmountFilter,
            onClearAmountFilter = viewModel::clearAmountFilter,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                PeriodNavigator(
                    period = periodSelection.period,
                    anchor = periodSelection.anchor,
                    onPeriodChange = viewModel::setPeriod,
                    onPrevious = viewModel::goToPreviousPeriod,
                    onNext = viewModel::goToNextPeriod,
                    showFuture = showFuture,
                    onToggleShowFuture = if (showFutureRelevant) {
                        { viewModel.setShowFuture(!showFuture) }
                    } else {
                        null
                    },
                    today = todayDate,
                    onToday = viewModel::goToToday,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                TotalLabel(
                    total = chrome.viewTotalMinor,
                    currency = defaultCurrency,
                    hidden = hideTotal,
                )
                val essentials = totalWithoutWants
                if (viewMode == LedgerViewMode.Categories && !hideTotal && essentialRelevant && essentials != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatTotal(essentials, defaultCurrency),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(
                            onClick = { viewModel.setEssentialBreakdownShown(true) },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("essentialBreakdownInfo"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(Res.string.essential_breakdown_info),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // While future entries are shown, the notice next to the period bar
        // explains what the calendar toggle did and offers to undo it. It only
        // appears while the window still holds days after today to reveal —
        // elsewhere the toggle is hidden and no entry is kept out of view.
        if (showFuture && showFutureRelevant) {
            Spacer(modifier = Modifier.height(8.dp))
            FutureEntriesNotice(
                label = futureEntriesNoticeLabel(
                    viewMode = viewMode,
                    upcoming = upcomingCount,
                    bounded = periodSelection.period != LedgerPeriod.All,
                ),
                onClick = { viewModel.setShowFuture(false) },
            )
        }

        LedgerActiveFilters(
            viewMode = viewMode,
            searchQuery = searchQuery,
            typeFilter = typeFilter,
            categoryFilter = categoryFilter,
            accountFilter = accountFilter,
            amountFilter = amountFilter,
            categories = categories,
            accounts = accounts,
            onClearSearch = { viewModel.setSearchQuery("") },
            onClearType = { viewModel.setTypeFilter(null) },
            onClearCategory = viewModel::clearCategoryFilter,
            onClearAccount = viewModel::clearAccountFilter,
            onClearAmount = viewModel::clearAmountFilter,
            onClearAll = {
                viewModel.setSearchQuery("")
                viewModel.setTypeFilter(null)
                viewModel.clearCategoryFilter()
                viewModel.clearAccountFilter()
                viewModel.clearAmountFilter()
            },
        )

        AnimatedContent(
            targetState = viewMode,
            transitionSpec = {
                val travel = viewModeTravel(initialState, targetState)
                val enter = slideInHorizontally(animationSpec = tween(220)) { travel * viewModeSlide } +
                    fadeIn(animationSpec = tween(220))
                val exit = slideOutHorizontally(animationSpec = tween(160)) { -travel * viewModeSlide } +
                    fadeOut(animationSpec = tween(120))
                enter togetherWith exit
            },
            label = "ledgerViewMode",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { mode ->
            when (mode) {
                LedgerViewMode.Accounts -> LedgerAccountsRegion(
                    viewModel = viewModel,
                    accounts = accounts,
                    defaultCurrency = defaultCurrency,
                    hideAmounts = hideTotal,
                    searchQuery = searchQuery,
                    canAdjustBalance = periodSpansToday,
                    onEmptyAction = onNavigateToAccounts,
                    onAdjustBalance = { adjustState = it },
                    modifier = Modifier.fillMaxSize(),
                )

                LedgerViewMode.Categories -> LedgerCategoriesRegion(
                    viewModel = viewModel,
                    categories = categories,
                    defaultCurrency = defaultCurrency,
                    hideAmounts = hideTotal,
                    searchQuery = searchQuery,
                    showFuture = showFuture,
                    upcomingCount = upcomingCount,
                    onEmptyAction = onNavigateToCategories,
                    modifier = Modifier.fillMaxSize(),
                )

                LedgerViewMode.Entries -> LedgerEntriesRegion(
                    viewModel = viewModel,
                    hideAmounts = hideTotal,
                    searchQuery = searchQuery,
                    typeFilter = typeFilter,
                    categoryFilter = categoryFilter,
                    accountFilter = accountFilter,
                    amountFilter = amountFilter,
                    periodIsAll = periodSelection.period == LedgerPeriod.All,
                    showFuture = showFuture,
                    upcomingCount = upcomingCount,
                    hasAnyEntries = hasAnyEntries,
                    paceRelevant = paceRelevant,
                    defaultCurrency = defaultCurrency,
                    onAddFirstEntry = onNavigateToEntry,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.offset(y = -LocalBottomBarContentPadding.current),
        )
        viewModel.UndoDeleteBar(
            modifier = Modifier.offset(y = -LocalBottomBarContentPadding.current),
        )
    }

    LedgerDialogHost(
        viewModel = viewModel,
        accounts = accounts,
        categories = categories,
        adjustState = adjustState,
        hideAmounts = hideTotal,
        onAdjustStateChange = { adjustState = it },
    )
}

@Composable
private fun LedgerAccountsRegion(
    viewModel: LedgerViewModel,
    accounts: List<Account>,
    defaultCurrency: Currency,
    hideAmounts: Boolean,
    searchQuery: String,
    canAdjustBalance: Boolean,
    onEmptyAction: () -> Unit,
    onAdjustBalance: (AdjustBalanceDialogState) -> Unit,
    modifier: Modifier,
) {
    val state by viewModel.accountsUiState.collectAsState()

    LedgerAccountsView(
        accounts = accounts,
        balances = state.balances,
        conversions = state.conversions,
        defaultCurrency = defaultCurrency,
        hideAmounts = hideAmounts,
        searchQuery = searchQuery,
        canAdjustBalance = canAdjustBalance,
        currentBalances = state.currentBalances,
        onEmptyAction = onEmptyAction,
        onAccountClick = { viewModel.openAccount(it.account.id) },
        onAdjustBalance = onAdjustBalance,
        modifier = modifier,
    )
}

@Composable
private fun LedgerCategoriesRegion(
    viewModel: LedgerViewModel,
    categories: List<Category>,
    defaultCurrency: Currency,
    hideAmounts: Boolean,
    searchQuery: String,
    showFuture: Boolean,
    upcomingCount: Int,
    onEmptyAction: () -> Unit,
    modifier: Modifier,
) {
    val totals by viewModel.categoryTotals.collectAsState()

    LedgerCategoriesView(
        categories = categories,
        totals = totals,
        defaultCurrency = defaultCurrency,
        hideAmounts = hideAmounts,
        searchQuery = searchQuery,
        showFuture = showFuture,
        upcomingCount = upcomingCount,
        onEmptyAction = onEmptyAction,
        onCategoryClick = { viewModel.openCategory(it.category?.id ?: 0L) },
        modifier = modifier,
    )
}

@Composable
private fun LedgerEntriesRegion(
    viewModel: LedgerViewModel,
    hideAmounts: Boolean,
    searchQuery: String,
    typeFilter: EntryType?,
    categoryFilter: Long?,
    accountFilter: Long?,
    amountFilter: AmountFilter?,
    periodIsAll: Boolean,
    showFuture: Boolean,
    upcomingCount: Int,
    hasAnyEntries: Boolean,
    paceRelevant: Boolean,
    defaultCurrency: Currency,
    onAddFirstEntry: () -> Unit,
    modifier: Modifier,
) {
    val displayedEntries by viewModel.displayedEntries.collectAsState()
    // Collected only while the pace strip can render, so the forecast never runs
    // for filtered, future-inclusive or non-current-month ledgers.
    val paceHeader: (@Composable () -> Unit)? = if (paceRelevant) {
        val paceForecast by viewModel.paceForecast.collectAsState()
        paceForecast
            ?.takeIf { it.confidence != PaceConfidence.Low && it.missingCurrencies.isEmpty() }
            ?.let { forecast -> { PaceStrip(forecast = forecast, currency = defaultCurrency) } }
    } else {
        null
    }

    LedgerEntriesView(
        entries = displayedEntries,
        zone = viewModel.zone,
        hideAmounts = hideAmounts,
        searchQuery = searchQuery,
        typeFilter = typeFilter,
        categoryFilter = categoryFilter,
        accountFilter = accountFilter,
        amountFilter = amountFilter,
        periodIsAll = periodIsAll,
        showFuture = showFuture,
        upcomingCount = upcomingCount,
        hasAnyEntries = hasAnyEntries,
        paceHeader = paceHeader,
        onEntryClick = viewModel::openEditDialog,
        onAddFirstEntry = onAddFirstEntry,
        onRevealUpcoming = { viewModel.setShowFuture(true) },
        modifier = modifier,
    )
}
