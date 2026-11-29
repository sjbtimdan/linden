package org.sjbtimdan.linden.ui.rates

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.sjbtimdan.linden.data.FxRatesRepository
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.log.AppLogger
import org.sjbtimdan.linden.log.NoOpAppLogger
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.time.AppClock
import org.sjbtimdan.linden.ui.AppViewModel
import org.sjbtimdan.linden.util.FlowPolicy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

private val RATES_WARNING_STALE_AFTER: Duration = 7.days

sealed interface RatesRefreshState {
    data object Idle : RatesRefreshState
    data object Refreshing : RatesRefreshState
    data class Error(val message: String?) : RatesRefreshState
}

sealed interface RatesWarning {
    data object Missing : RatesWarning
    data object Outdated : RatesWarning
}

class RatesViewModel(
    private val settingsDao: SettingsDao,
    private val fxRatesRepository: FxRatesRepository,
    private val clock: AppClock,
    logger: AppLogger = NoOpAppLogger,
    flowPolicy: FlowPolicy = FlowPolicy.Production,
) : AppViewModel(logger, flowPolicy) {
    // Read synchronously by the startup refresh and the refresh actions, which
    // may run before any screen collects them; both are single-row settings.
    val base: StateFlow<Currency> =
        settingsDao.defaultCurrencyFlow().stateFlow(Currency.CHF, SharingStarted.Eagerly)

    val autoUpdateRates: StateFlow<Boolean> =
        settingsDao.autoUpdateRatesFlow().stateFlow(true, SharingStarted.Eagerly)

    private val _rates = MutableStateFlow<List<FxRate>>(emptyList())
    val rates: StateFlow<List<FxRate>> = _rates.asStateFlow()

    private val _ratesRefreshState = MutableStateFlow<RatesRefreshState>(RatesRefreshState.Idle)
    val ratesRefreshState: StateFlow<RatesRefreshState> = _ratesRefreshState.asStateFlow()

    private val _ratesWarning = MutableStateFlow<RatesWarning?>(null)
    val ratesWarning: StateFlow<RatesWarning?> = _ratesWarning.asStateFlow()

    init {
        viewModelScope.launch {
            base.collectLatest { currency ->
                fxRatesRepository.ratesFor(currency).collect { _rates.value = it }
            }
        }
        viewModelScope.launch {
            base.drop(1).collectLatest { currency ->
                if (autoUpdateRates.value) refresh(currency)
            }
        }
    }

    fun refreshRates(currency: Currency = base.value) {
        refresh(currency)
    }

    fun refreshRatesIfStale(currency: Currency = base.value) {
        viewModelScope.launch {
            if (!autoUpdateRates.value) return@launch
            try {
                fxRatesRepository.refreshIfStale(currency)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                evaluateRatesWarning(currency)
                _ratesRefreshState.update { RatesRefreshState.Error(e.message) }
            }
        }
    }

    fun setAutoUpdateRates(enabled: Boolean) {
        launchWrite { settingsDao.setAutoUpdateRates(enabled) }
    }

    /** Persists that the user has opened the Rates screen, unlocking the Entry-tab warning. */
    fun markRatesSeen() {
        launchWrite { settingsDao.setRatesSeen(true) }
    }

    fun setRate(quote: Currency, rate: Double) {
        launchWrite {
            fxRatesRepository.setRate(base.value, quote, rate)
            _ratesWarning.value = null
        }
    }

    fun clearRatesError() {
        _ratesRefreshState.update { RatesRefreshState.Idle }
    }

    private fun refresh(currency: Currency) {
        viewModelScope.launch {
            _ratesRefreshState.update { RatesRefreshState.Refreshing }
            _ratesRefreshState.update {
                try {
                    fxRatesRepository.refreshRates(currency)
                    RatesRefreshState.Idle
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    RatesRefreshState.Error(e.message)
                }
            }
            if (_ratesRefreshState.value is RatesRefreshState.Idle) {
                _ratesWarning.value = null
            }
        }
    }

    /**
     * After a failed startup refresh, warns when rates are unusable: no rates
     * cached at all, or cached rates fetched more than a week ago.
     */
    private suspend fun evaluateRatesWarning(currency: Currency) {
        val fetchedAt = fxRatesRepository.lastFetchedAt(currency)
        _ratesWarning.value = when {
            fetchedAt == null -> RatesWarning.Missing
            clock.now() - Instant.fromEpochMilliseconds(fetchedAt) >= RATES_WARNING_STALE_AFTER -> RatesWarning.Outdated
            else -> null
        }
    }
}
