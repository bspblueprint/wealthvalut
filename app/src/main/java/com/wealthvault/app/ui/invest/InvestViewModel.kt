package com.wealthvault.app.ui.invest

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.invest.InvestMarket
import com.wealthvault.app.data.invest.InvestStore
import com.wealthvault.app.data.invest.KiteAccount
import com.wealthvault.app.data.invest.KiteAccountReader
import com.wealthvault.app.data.invest.PriceAlertChecker
import com.wealthvault.app.data.invest.PriceAlertScheduler
import com.wealthvault.app.data.invest.StockView
import com.wealthvault.app.data.kite.KiteStore
import com.wealthvault.app.data.kite.KiteSyncManager
import com.wealthvault.app.data.market.MarketData
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.calc.Valuator
import com.wealthvault.app.domain.invest.InvestData
import com.wealthvault.app.domain.invest.Performance
import com.wealthvault.app.domain.invest.PriceAlert
import com.wealthvault.app.domain.invest.PriceAlerts
import com.wealthvault.app.domain.invest.RiskQuiz
import com.wealthvault.app.domain.invest.StockStats
import com.wealthvault.app.domain.invest.Surplus
import com.wealthvault.app.domain.invest.SurplusCalc
import com.wealthvault.app.domain.invest.WatchItem
import com.wealthvault.app.domain.kite.KiteMapping
import com.wealthvault.app.domain.model.X
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class WatchRow(
    val item: WatchItem,
    val view: StockView? = null,
    val error: String? = null,
    val performance: Performance? = null,
    val loading: Boolean = false,
)

data class KiteHoldingRow(val id: Long, val name: String, val qty: Double?, val invested: Double, val current: Double)

data class KiteUi(
    val configured: Boolean = false,
    val loggedIn: Boolean = false,
    val account: KiteAccount? = null,
    val accountError: String? = null,
    val holdings: List<KiteHoldingRow> = emptyList(),
    val lastImport: String = "",
    val busy: Boolean = false,
) {
    val invested: Double get() = holdings.sumOf { it.invested }
    val current: Double get() = holdings.sumOf { it.current }
}

data class InvestUi(
    val loaded: Boolean = false,
    val hideAmounts: Boolean = false,
    val surplus: Surplus? = null,
    val watch: List<WatchRow> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    val quizAnswers: List<Int>? = null,
    val kite: KiteUi = KiteUi(),
) {
    val profile: RiskQuiz.Profile? get() = quizAnswers?.let { RiskQuiz.score(it) }?.let(RiskQuiz::profile)
}

/** Trial Invest tab: surplus, watchlist, risk quiz, price alerts and the Zerodha card. Analysis only: nothing here buys or sells. */
@HiltViewModel
class InvestViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
    private val store: InvestStore,
    private val market: InvestMarket,
    private val marketData: MarketData,
    private val alerts: PriceAlertChecker,
    private val kiteStore: KiteStore,
    private val kiteReader: KiteAccountReader,
    private val kiteSync: KiteSyncManager,
) : ViewModel() {

    private val rows = MutableStateFlow<Map<String, WatchRow>>(emptyMap())
    private val kiteAccount = MutableStateFlow<Pair<KiteAccount?, String?>>(null to null)
    private val kiteBusy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val searchResults = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private var searchJob: Job? = null

    private val kiteUi = combine(kiteStore.state, repo.assetsFlow, settings.settings, kiteAccount, kiteBusy) { ks, assets, st, acct, busy ->
        val ctx = st.market
        val holdings = assets.filter { it.extra(X.SOURCE) == KiteMapping.SOURCE_KITE }.map { a ->
            val v = Valuator.value(a, ctx)
            KiteHoldingRow(a.id, a.name, a.quantity, v.invested, v.current)
        }.sortedByDescending { it.current }
        KiteUi(ks.configured, ks.tokenValid, acct.first, acct.second, holdings, ks.lastSyncSummary, busy)
    }

    val ui: StateFlow<InvestUi> = combine(
        repo.transactionsFlow.map { SurplusCalc.compute(it, LocalDate.now()) },
        settings.settings,
        store.data.filterNotNull(),
        rows,
        kiteUi,
    ) { surplus, st, data, r, kite ->
        InvestUi(
            loaded = true,
            hideAmounts = st.hideAmounts,
            surplus = surplus,
            watch = data.watch.map { w -> r[w.symbol] ?: WatchRow(w, loading = true) },
            alerts = data.alerts.sortedWith(compareBy({ !it.active }, { it.symbol })),
            quizAnswers = data.quizAnswers,
            kite = kite,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InvestUi())

    init {
        viewModelScope.launch {
            val d = store.current()
            PriceAlertScheduler.sync(context, d.alerts.any { it.active })
            refreshAll(d)
        }
        refreshKite()
    }

    // ------------------------------------------------------------------ watchlist

    fun refresh() = viewModelScope.launch {
        refreshAll(store.current(), maxAgeMs = 0L)
        refreshKite()
        val fired = runCatching { alerts.check() }.getOrDefault(emptyList())
        if (fired.isNotEmpty()) message.value = fired.joinToString { it.describe() } + ": reached"
    }

    private suspend fun refreshAll(d: InvestData, maxAgeMs: Long = 60_000L) {
        d.watch.forEach { w -> viewModelScope.launch { load(w, maxAgeMs) } }
    }

    private suspend fun load(w: WatchItem, maxAgeMs: Long = 60_000L) {
        rows.value = rows.value + (w.symbol to (rows.value[w.symbol]?.copy(item = w, loading = true) ?: WatchRow(w, loading = true)))
        val view = runCatching { market.stock(w.symbol, maxAgeMs) }
        val price = view.getOrNull()?.quote?.lastPrice
        // keep one price a day on the phone, so past performance builds up even without NSE history
        val data = if (price != null) store.update { PriceAlerts.recordClose(it, w.symbol, LocalDate.now(), price) } else store.current()
        val nseHistory = runCatching { market.history(w.symbol) }.getOrDefault(emptyList())
        val perf = if (nseHistory.size >= 20) StockStats.performance(nseHistory, "NSE history")
        else StockStats.performance(PriceAlerts.savedCloses(data, w.symbol), "Prices saved on this phone")
        rows.value = rows.value + (w.symbol to WatchRow(
            item = data.watch.firstOrNull { it.symbol == w.symbol } ?: w,
            view = view.getOrNull() ?: rows.value[w.symbol]?.view,
            error = view.exceptionOrNull()?.message,
            performance = perf,
        ))
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) { searchResults.value = emptyList(); return }
        searchJob = viewModelScope.launch {
            delay(250)
            searchResults.value = runCatching { marketData.search(query, 20) }.getOrDefault(emptyList())
        }
    }

    fun addToWatchlist(symbol: String, name: String) = viewModelScope.launch {
        val s = symbol.trim().uppercase()
        if (s.isEmpty()) return@launch
        if (store.current().watch.any { it.symbol == s }) { message.value = "$s is already on your watchlist"; return@launch }
        val price = runCatching { market.stock(s).quote.lastPrice }.getOrNull()
        val item = WatchItem(s, name, System.currentTimeMillis(), price)
        store.update { it.copy(watch = it.watch + item) }
        searchResults.value = emptyList()
        load(item)
    }

    fun removeFromWatchlist(symbol: String) = viewModelScope.launch {
        store.update { d -> d.copy(watch = d.watch.filterNot { it.symbol == symbol }) }
        rows.value = rows.value - symbol
    }

    // ------------------------------------------------------------------ alerts

    fun addAlert(symbol: String, target: Double) = viewModelScope.launch {
        if (target <= 0) { message.value = "Enter a price above zero"; return@launch }
        val current = rows.value[symbol]?.view?.quote?.lastPrice
        val alert = PriceAlerts.create(System.currentTimeMillis(), symbol, target, current, System.currentTimeMillis())
        val d = store.update { it.copy(alerts = it.alerts + alert) }
        PriceAlertScheduler.sync(context, d.alerts.any { it.active })
        message.value = "Alert set: ${alert.describe()}. Checked every 15 minutes in market hours."
    }

    fun rearmAlert(id: Long) = viewModelScope.launch {
        val current = store.current().alerts.firstOrNull { it.id == id }?.let { rows.value[it.symbol]?.view?.quote?.lastPrice }
        val d = store.update { data ->
            data.copy(alerts = data.alerts.map { a ->
                if (a.id == id) a.copy(triggeredAt = null, triggeredPrice = null, above = current == null || a.target >= current) else a
            })
        }
        PriceAlertScheduler.sync(context, d.alerts.any { it.active })
    }

    fun deleteAlert(id: Long) = viewModelScope.launch {
        val d = store.update { data -> data.copy(alerts = data.alerts.filterNot { it.id == id }) }
        PriceAlertScheduler.sync(context, d.alerts.any { it.active })
    }

    // ------------------------------------------------------------------ quiz

    fun saveQuiz(answers: List<Int>) = viewModelScope.launch { store.update { it.copy(quizAnswers = answers) } }
    fun clearQuiz() = viewModelScope.launch { store.update { it.copy(quizAnswers = null) } }

    // ------------------------------------------------------------------ Zerodha

    fun refreshKite() = viewModelScope.launch {
        if (!kiteStore.current().tokenValid) { kiteAccount.value = null to null; return@launch }
        kiteAccount.value = runCatching { kiteReader.read() }.fold({ it to null }, { null to (it.message ?: "Couldn't read your Kite account") })
    }

    /** Zerodha's holdings export (.xlsx or .csv). Uses the same import as the Kite screen, so Wealth updates too. */
    fun importHoldings(uri: Uri) = viewModelScope.launch {
        kiteBusy.value = true
        message.value = runCatching { kiteSync.importFile(uri) }.fold({ "Imported: ${it.summary}" }, { it.message ?: "Couldn't read that file" })
        kiteBusy.value = false
    }

    fun messageShown() { message.value = null }
}

/** Just the surplus, for the small card on the Money tab. */
@HiltViewModel
class SurplusCardViewModel @Inject constructor(repo: FinanceRepository, settings: SettingsStore) : ViewModel() {
    val state: StateFlow<Pair<Surplus?, Boolean>?> = combine(
        repo.transactionsFlow.map { SurplusCalc.compute(it, LocalDate.now()) },
        settings.settings.map { it.hideAmounts },
    ) { s, hide -> s to hide }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
