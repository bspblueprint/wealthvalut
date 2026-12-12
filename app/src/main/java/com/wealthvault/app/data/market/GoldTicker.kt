package com.wealthvault.app.data.market

import com.wealthvault.app.data.prefs.SettingsStore
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** The latest gold prices from both national sources, and when they were fetched. */
data class GoldLive(
    /** NSE EGR 999: Indian exchange price (trades in market hours). */
    val egr: GoldQuote? = null,
    /** International spot + import duty: moves round the clock on weekdays. */
    val spot: GoldQuote? = null,
    val fetchedAt: Long = 0,
    val loading: Boolean = false,
    val error: String? = null,
) {
    /** The rate to use: NSE's when it's there, else spot-based. */
    val primary: GoldQuote? get() = egr ?: spot
}

/**
 * Live gold rates while the app is on screen: fetched straight away, then every 5 minutes, and never in
 * the background (MainActivity runs [run] only while it's started). Each fetch also moves the gold rate
 * used to value your gold, if automatic rates are on.
 */
@Singleton
class GoldTicker @Inject constructor(
    private val market: MarketData,
    private val settings: SettingsStore,
) {
    private val _state = MutableStateFlow(GoldLive())
    val state: StateFlow<GoldLive> = _state
    private val lock = Mutex()

    /** Runs until cancelled (the app goes to the background). */
    suspend fun run() {
        while (true) {
            val wait = INTERVAL_MS - (System.currentTimeMillis() - _state.value.fetchedAt)
            if (wait > 0) delay(wait)
            refresh()
        }
    }

    suspend fun refresh() = lock.withLock {
        _state.update { it.copy(loading = true) }
        val (egr, spot) = coroutineScope {
            val e = async { runCatching { market.goldEgr(maxAgeMs = 60_000L) }.getOrNull()?.takeIf { it.quote.lastPrice > 0 } }
            val s = async { runCatching { market.goldFromSpot() }.getOrNull()?.takeIf { it.quote.lastPrice > 0 } }
            e.await() to s.await()
        }
        val old = _state.value
        _state.value = GoldLive(
            egr = egr ?: old.egr, spot = spot ?: old.spot,
            fetchedAt = System.currentTimeMillis(), loading = false,
            error = if (egr == null && spot == null) "Couldn't reach the gold price services; showing the last rates" else null,
        )
        val rate = (egr ?: spot)?.quote?.lastPrice
        val st = settings.current()
        if (rate != null && st.autoRates && kotlin.math.abs(rate - st.gold24kPerGram) >= 0.5) settings.setGoldRate(rate)
    }

    companion object {
        const val INTERVAL_MS = 5 * 60_000L
    }
}
