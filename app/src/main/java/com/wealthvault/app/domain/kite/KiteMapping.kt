package com.wealthvault.app.domain.kite

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X

/** Equity/ETF/SGB holding from Kite `/portfolio/holdings`. */
data class KiteHolding(
    val symbol: String,
    val exchange: String,
    val isin: String,
    val quantity: Double,
    val averagePrice: Double,
    val lastPrice: Double,
    val closePrice: Double,
)

/** Mutual-fund holding from Kite `/mf/holdings` (Coin). */
data class KiteMfHolding(
    val isin: String,
    val fund: String,
    val folio: String?,
    val quantity: Double,
    val averagePrice: Double,
    val lastPrice: Double,
)

data class KiteSyncPlan(val upserts: List<Asset>, val deleteIds: List<Long>, val added: Int, val updated: Int)

/**
 * Turns Kite holdings into WealthVault assets. Existing entries are matched by ISIN or symbol and
 * updated in place (keeping your names and notes); new ones are added; Kite-managed entries that
 * no longer appear in Kite (sold) are removed. Manually added entries are never touched.
 */
object KiteMapping {

    const val SOURCE_KITE = "kite"

    fun typeFor(symbol: String): AssetType {
        val s = symbol.uppercase()
        return when {
            s.startsWith("SGB") -> AssetType.SGB
            s.contains("GOLD") && (s.endsWith("BEES") || s.contains("ETF")) -> AssetType.GOLD_ETF
            else -> AssetType.INDIAN_STOCK
        }
    }

    fun mfCategory(fund: String): String {
        val f = fund.lowercase()
        return when {
            "liquid" in f || "overnight" in f || "money market" in f -> "Liquid"
            listOf("elss", "tax saver", "taxsaver").any { it in f } -> "ELSS"
            "gold" in f -> "Gold"
            listOf("nasdaq", "s&p 500", "us equity", "international", "global", "overseas", "world").any { it in f } -> "International"
            listOf("debt", "bond", "gilt", "corporate", "banking & psu", "banking and psu", "short duration", "credit risk", "dynamic bond").any { it in f } -> "Debt"
            listOf("hybrid", "balanced", "advantage", "multi asset", "arbitrage", "equity savings").any { it in f } -> "Hybrid"
            listOf("index", "nifty", "sensex").any { it in f } -> "Index"
            else -> "Equity"
        }
    }

    private fun price(h: KiteHolding, existing: Asset?): Double? =
        h.lastPrice.takeIf { it > 0 } ?: h.closePrice.takeIf { it > 0 } ?: existing?.currentPrice

    fun plan(
        existing: List<Asset>,
        holdings: List<KiteHolding>,
        mfHoldings: List<KiteMfHolding>,
        schemeCodeByIsin: Map<String, String>,
        now: Long,
        /** Remove Kite entries no longer held, for the kinds this sync covers (a shares-only file leaves your funds alone). */
        coversStocks: Boolean = true,
        coversFunds: Boolean = true,
    ): KiteSyncPlan {
        val upserts = mutableListOf<Asset>()
        val touched = mutableSetOf<Long>()
        var added = 0
        var updated = 0

        holdings.filter { it.quantity > 0 }.forEach { h ->
            val type = typeFor(h.symbol)
            val match = existing.firstOrNull { a ->
                a.id !in touched && a.type == type &&
                    ((h.isin.isNotBlank() && a.extra(X.ISIN) == h.isin) || a.extra(X.SYMBOL).equals(h.symbol, true) ||
                        (type == AssetType.SGB && a.name.equals(h.symbol, true)))
            }
            val extras = (match?.extras ?: emptyMap()) + buildMap<String, String> {
                put(X.SOURCE, SOURCE_KITE)
                put(X.SYMBOL, h.symbol)
                put(X.EXCHANGE, h.exchange)
                if (h.isin.isNotBlank()) put(X.ISIN, h.isin)
                if (h.closePrice > 0) put(X.PREV_CLOSE, h.closePrice.toString())
                if (type == AssetType.GOLD_ETF) putIfAbsent(X.GOLD_KIND, "Gold ETF")
            }
            val asset = (match ?: Asset(type = type, name = h.symbol, institution = "Zerodha", interestRate = if (type == AssetType.SGB) 2.5 else null))
                .copy(quantity = h.quantity, avgCost = h.averagePrice, currentPrice = price(h, match), extras = extras, updatedAt = now)
            if (match == null) added++ else { updated++; touched += match.id }
            upserts += asset
        }

        mfHoldings.filter { it.quantity > 0 }.forEach { m ->
            val code = schemeCodeByIsin[m.isin]
            val match = existing.firstOrNull { a ->
                a.id !in touched && a.type == AssetType.MUTUAL_FUND &&
                    (a.extra(X.ISIN) == m.isin || (code != null && a.extra(X.SCHEME_CODE) == code))
            }
            val extras = (match?.extras ?: mapOf(X.MF_CATEGORY to mfCategory(m.fund), X.PLAN to if (m.fund.contains("direct", true)) "Direct" else "Regular")) +
                buildMap<String, String> {
                    put(X.SOURCE, SOURCE_KITE)
                    put(X.ISIN, m.isin)
                    m.folio?.takeIf { it.isNotBlank() }?.let { put(X.FOLIO, it) }
                    code?.let { put(X.SCHEME_CODE, it) }
                }
            val asset = (match ?: Asset(type = AssetType.MUTUAL_FUND, name = m.fund, institution = "Zerodha Coin"))
                .copy(quantity = m.quantity, avgCost = m.averagePrice, currentPrice = m.lastPrice.takeIf { it > 0 } ?: match?.currentPrice, extras = extras, updatedAt = now)
            if (match == null) added++ else { updated++; touched += match.id }
            upserts += asset
        }

        val sold = existing.filter { a ->
            a.extra(X.SOURCE) == SOURCE_KITE && a.id !in touched &&
                (if (a.type == AssetType.MUTUAL_FUND) coversFunds else coversStocks)
        }.map { it.id }
        return KiteSyncPlan(upserts, sold, added, updated)
    }
}
