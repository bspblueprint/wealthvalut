package com.wealthvault.app.data.market

import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.domain.market.FxRates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the USD → INR and 24K gold rates current: fetched when the app opens if they're more than a few hours
 * old (and on Home's refresh). USD from the ECB reference rate (Frankfurter), falling back to ExchangeRate-API;
 * gold from NSE's EGR 999 or international spot + import duty. A rate that can't be fetched keeps its old value.
 */
@Singleton
class RatesUpdater @Inject constructor(
    private val http: OkHttpClient,
    private val market: MarketData,
    private val settings: SettingsStore,
) {
    private val lock = Mutex()

    data class Result(val usd: Double?, val gold: Double?, val note: String)

    suspend fun updateIfStale(maxAgeMs: Long = STALE_MS): Result? {
        val st = settings.current()
        if (!st.autoRates || System.currentTimeMillis() - st.ratesUpdatedAt < maxAgeMs) return null
        return update()
    }

    suspend fun update(): Result = lock.withLock {
        val st = settings.current()
        val usd = runCatching { usdInr() }.getOrNull()
        val gold = runCatching { market.gold(0L) }.getOrNull()?.takeIf { it.quote.lastPrice > 0 }
        if (usd != null || gold != null) {
            settings.setRates(usd?.first ?: st.usdInr, gold?.quote?.lastPrice ?: st.gold24kPerGram)
            settings.setRatesSource(
                listOfNotNull(usd?.let { "USD: ${it.second}" }, gold?.let { "Gold: ${it.source.label}" }).joinToString(" · "),
            )
        }
        Result(
            usd?.first, gold?.quote?.lastPrice,
            listOfNotNull(
                usd?.let { "USD ₹${"%.2f".format(Locale.ENGLISH, it.first)}" } ?: "USD rate unavailable",
                gold?.let { "gold ₹${Math.round(it.quote.lastPrice)}/g" } ?: "gold rate unavailable",
            ).joinToString(" · "),
        )
    }

    /** Rate and a short source label. */
    private suspend fun usdInr(): Pair<Double, String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = get(FxRates.FRANKFURTER)
            val r = FxRates.inr(body) ?: error("no INR rate")
            r to ("ECB reference rate" + (FxRates.date(body)?.let { " " + it.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) } ?: ""))
        }.getOrElse {
            val body = get(FxRates.OPEN_ER)
            (FxRates.inr(body) ?: error("no INR rate")) to "ExchangeRate-API (daily)"
        }
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }

    companion object {
        const val STALE_MS = 6 * 60 * 60_000L
    }
}
