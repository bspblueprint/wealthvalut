package com.wealthvault.app.ui.portfolio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.market.AmfiNavService
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.calc.Valuator
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.MarketContext
import com.wealthvault.app.domain.model.ValuationMethod
import com.wealthvault.app.domain.model.X
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class PortfolioUi(
    val summary: PortfolioSummary? = null,
    val filter: AssetClass? = null,
    val query: String = "",
    val hideAmounts: Boolean = false,
)

@HiltViewModel
class PortfolioViewModel @Inject constructor(
    savedState: SavedStateHandle,
    summaryProvider: SummaryProvider,
    settings: SettingsStore,
) : ViewModel() {
    private val filter = MutableStateFlow(savedState.get<String>("cls")?.let { runCatching { AssetClass.valueOf(it) }.getOrNull() })
    private val query = MutableStateFlow("")

    val ui: StateFlow<PortfolioUi> = combine(summaryProvider.summary, filter, query, settings.settings) { s, f, q, st ->
        PortfolioUi(s, f, q, st.hideAmounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortfolioUi())

    fun setFilter(c: AssetClass?) { filter.value = c }
    fun setQuery(q: String) { query.value = q }
}

data class AssetDetailUi(
    val loading: Boolean = true,
    val asset: Asset? = null,
    val valuation: AssetValuation? = null,
    val market: MarketContext? = null,
    val hideAmounts: Boolean = false,
)

@HiltViewModel
class AssetDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: FinanceRepository,
    private val amfi: AmfiNavService,
    settings: SettingsStore,
) : ViewModel() {
    private val id: Long = savedState.get<Long>("id") ?: 0L
    val message = MutableStateFlow<String?>(null)
    val deleted = MutableStateFlow(false)

    val ui: StateFlow<AssetDetailUi> = combine(repo.observeAsset(id), settings.settings) { a, s ->
        val ctx = s.market.copy(today = LocalDate.now())
        AssetDetailUi(false, a, a?.let { Valuator.value(it, ctx) }, ctx, s.hideAmounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssetDetailUi())

    /** Quick update of the one number that changes most often (price, NAV or balance). */
    fun quickUpdate(value: Double) = viewModelScope.launch {
        val a = ui.value.asset ?: return@launch
        val updated = when (a.type.method) {
            ValuationMethod.MARKET, ValuationMethod.ESOP -> a.copy(currentPrice = value)
            ValuationMethod.UNITS_OR_BALANCE -> if (a.quantity != null && a.quantity > 0) a.copy(currentPrice = value) else a.copy(currentValue = value)
            else -> a.copy(currentValue = value)
        }
        repo.save(updated.copy(updatedAt = System.currentTimeMillis()))
        message.value = "Updated"
    }

    fun refreshNav() = viewModelScope.launch {
        val a = ui.value.asset ?: return@launch
        val code = a.extra(X.SCHEME_CODE) ?: run { message.value = "Add the AMFI scheme code first"; return@launch }
        runCatching { amfi.schemes(forceRefresh = true)[code] }
            .onSuccess { s ->
                if (s == null) message.value = "Scheme $code not found in AMFI list"
                else {
                    repo.save(a.copy(currentPrice = s.nav, extras = a.extras + (X.NAV_DATE to s.date), updatedAt = System.currentTimeMillis()))
                    message.value = "NAV ₹${s.nav} as of ${s.date}"
                }
            }
            .onFailure { message.value = "Couldn't reach AMFI: ${it.message}" }
    }

    fun delete() = viewModelScope.launch { repo.deleteAsset(id); deleted.value = true }
}
