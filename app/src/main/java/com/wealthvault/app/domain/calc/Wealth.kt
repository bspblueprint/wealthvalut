package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.NetWorthSnapshot
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

/** The broad buckets the Wealth tab groups by (and that the target allocation is set in). */
enum class Bucket(val label: String) {
    EQUITY("Equity"),
    /** US stocks / ETFs and other USD holdings: its own group in the Wealth tab (counted as Equity in the target allocation). */
    US("US investments"),
    /** EPF, PPF, NPS. */
    RETIREMENT("Retirement"),
    DEBT("Debt"),
    REAL_ESTATE("Real Estate"),
    COMMODITIES("Commodities"),
    CASH("Cash & Savings"),
    OTHER("Others");

    companion object {
        /** The group an asset is listed under in the Wealth tab. */
        fun display(a: com.wealthvault.app.domain.model.Asset): Bucket = if (isUs(a)) US else of(a.assetClass)

        /** For opening the Wealth tab on a class: International → US investments. */
        fun forClass(c: AssetClass): Bucket = if (c == AssetClass.INTL_EQUITY) US else of(c)

        fun isUs(a: com.wealthvault.app.domain.model.Asset): Boolean =
            a.assetClass == AssetClass.INTL_EQUITY || a.type == com.wealthvault.app.domain.model.AssetType.US_STOCK || a.currency.equals("USD", true)

        /** The bucket for the target allocation (US holdings count as Equity there). */
        fun of(c: AssetClass): Bucket = when (c) {
            AssetClass.EQUITY, AssetClass.INTL_EQUITY, AssetClass.ESOP -> EQUITY
            AssetClass.RETIREMENT -> RETIREMENT
            AssetClass.DEBT, AssetClass.INSURANCE -> DEBT
            AssetClass.REAL_ESTATE -> REAL_ESTATE
            AssetClass.GOLD -> COMMODITIES
            AssetClass.CASH -> CASH
            AssetClass.ALTERNATIVE -> OTHER
        }
    }
}

data class BucketGroup(val bucket: Bucket, val assets: List<ValuedAsset>) {
    val current: Double get() = assets.sumOf { it.valuation.current }
    /** Cost basis of holdings that have one (others are left out of the gain). */
    val invested: Double get() = assets.filter { it.valuation.invested > 0 }.sumOf { it.valuation.invested }
    val gain: Double get() = assets.filter { it.valuation.invested > 0 }.sumOf { it.valuation.gain }
    val gainPct: Double? get() = if (invested > 0) gain / invested * 100 else null
}

enum class AssetSort(val label: String) { VALUE("Value"), GAIN_PCT("Gain %"), GAIN("Gain ₹"), NAME("Name") }

/** One line of target vs actual allocation. [move] > 0 means add that much, < 0 reduce. */
data class AllocRow(val bucket: Bucket, val targetPct: Double, val actualPct: Double, val actual: Double, val move: Double) {
    val diffPct: Double get() = actualPct - targetPct
}

object Wealth {
    /**
     * Buckets the target allocation is set in: what you can invest and rebalance. Your home, vehicles,
     * EPF/PPF/NPS (locked till retirement) and meal/metro card balances are left out.
     */
    val INVESTABLE = listOf(Bucket.EQUITY, Bucket.DEBT, Bucket.COMMODITIES, Bucket.CASH, Bucket.OTHER)

    fun isInvestable(v: ValuedAsset): Boolean =
        Bucket.of(v.asset.assetClass) in INVESTABLE && v.asset.type != com.wealthvault.app.domain.model.AssetType.VEHICLE && !v.asset.isRestricted

    fun investable(assets: List<ValuedAsset>): List<ValuedAsset> = assets.filter(::isInvestable)

    /**
     * A starting target for your age: equity about 100 − age (kept between 40% and 75%), 10% gold,
     * 5% cash, the rest debt. Without an age: 60 / 25 / 10 / 5.
     */
    fun targetFor(age: Int?): Map<Bucket, Double> {
        val equity = age?.let { ((100 - it).coerceIn(40, 75) / 5) * 5.0 } ?: 60.0
        return linkedMapOf(Bucket.EQUITY to equity, Bucket.DEBT to 100 - equity - 15, Bucket.COMMODITIES to 10.0, Bucket.CASH to 5.0)
    }

    /** Starting target until you set your own. */
    val DEFAULT_TARGET: Map<Bucket, Double> = targetFor(null)

    /** A saved target limited to the investable buckets, scaled back to 100% (older targets included Real Estate / Retirement). */
    fun normalize(t: Map<Bucket, Double>): Map<Bucket, Double> {
        val kept = t.filterKeys { it in INVESTABLE }.filterValues { it > 0 }
        val sum = kept.values.sum()
        if (sum <= 0) return DEFAULT_TARGET
        if (kotlin.math.abs(sum - 100) < 0.5) return kept
        // whole percentages that still add up to 100 (largest remainder)
        val raw = kept.mapValues { (_, v) -> v / sum * 100 }
        val floors = raw.mapValues { (_, v) -> kotlin.math.floor(v) }.toMutableMap()
        var left = (100 - floors.values.sum()).toInt()
        raw.entries.sortedByDescending { it.value - kotlin.math.floor(it.value) }.forEach { e -> if (left > 0) { floors[e.key] = floors.getValue(e.key) + 1; left-- } }
        return Bucket.entries.filter { it in floors }.associateWith { floors.getValue(it) }
    }
    const val REBALANCE_BAND = 5.0

    fun groups(assets: List<ValuedAsset>, sort: AssetSort = AssetSort.VALUE, query: String = ""): List<BucketGroup> {
        val q = query.trim()
        return assets.filter { q.isEmpty() || it.asset.name.contains(q, true) || it.asset.type.label.contains(q, true) || it.asset.institution.contains(q, true) }
            .groupBy { Bucket.display(it.asset) }
            .map { (b, l) -> BucketGroup(b, sortAssets(l, sort)) }
            .filter { it.current > 0 || it.assets.isNotEmpty() }
            .sortedByDescending { it.current }
    }

    fun sortAssets(l: List<ValuedAsset>, sort: AssetSort): List<ValuedAsset> = when (sort) {
        AssetSort.VALUE -> l.sortedByDescending { it.valuation.current }
        AssetSort.GAIN_PCT -> l.sortedByDescending { it.valuation.gainPct ?: Double.NEGATIVE_INFINITY }
        AssetSort.GAIN -> l.sortedByDescending { if (it.valuation.invested > 0) it.valuation.gain else Double.NEGATIVE_INFINITY }
        AssetSort.NAME -> l.sortedBy { it.asset.name.lowercase() }
    }

    fun byBucket(assets: List<ValuedAsset>): Map<Bucket, Double> =
        assets.groupBy { Bucket.of(it.asset.assetClass) }.mapValues { (_, l) -> l.sumOf { it.valuation.current } }.filterValues { it > 0 }

    /** Target vs actual for every bucket that has a target or holdings, in bucket order. */
    fun allocation(actual: Map<Bucket, Double>, target: Map<Bucket, Double>): List<AllocRow> {
        val total = actual.values.sum()
        return Bucket.entries.filter { (target[it] ?: 0.0) > 0 || (actual[it] ?: 0.0) > 0 }.map { b ->
            val a = actual[b] ?: 0.0
            val t = target[b] ?: 0.0
            AllocRow(b, t, if (total > 0) a / total * 100 else 0.0, a, total * t / 100 - a)
        }
    }

    /** Buckets more than [band] points away from target. */
    fun offTarget(rows: List<AllocRow>, band: Double = REBALANCE_BAND): List<AllocRow> = rows.filter { abs(it.diffPct) > band }

    fun encodeTarget(t: Map<Bucket, Double>): String = t.entries.joinToString(";") { "${it.key.name}=${it.value}" }

    fun decodeTarget(s: String?): Map<Bucket, Double>? {
        if (s.isNullOrBlank()) return null
        val m = s.split(';').mapNotNull { p ->
            val (k, v) = p.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            val b = runCatching { Bucket.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            v.toDoubleOrNull()?.takeIf { it >= 0 }?.let { b to it }
        }.toMap()
        return m.takeIf { abs(it.values.sum() - 100.0) < 0.5 }
    }

    /**
     * Money put into investments each month (buys: Investment and DIGI Gold spends), oldest first,
     * for the [months] ending with [end]. Sales are not subtracted.
     */
    fun monthlyInvestments(txns: List<Transaction>, end: YearMonth, months: Int = 12): List<Pair<YearMonth, Double>> {
        val start = end.minusMonths((months - 1).toLong())
        val sums = txns.filter { it.kind == TxnKind.INVEST && it.direction == TxnDirection.OUT }
            .groupBy { YearMonth.from(it.date) }
            .filterKeys { !it.isBefore(start) && !it.isAfter(end) }
            .mapValues { (_, l) -> l.sumOf { it.amount } }
        return (0 until months).map { i -> start.plusMonths(i.toLong()).let { it to (sums[it] ?: 0.0) } }
    }

    /** The last snapshot of each month, newest first, with the change from the month before. */
    fun monthEnds(snaps: List<NetWorthSnapshot>): List<Pair<NetWorthSnapshot, Double?>> {
        val ends = snaps.groupBy { YearMonth.from(it.date) }.map { (_, l) -> l.maxBy { it.date } }.sortedBy { it.date }
        return ends.mapIndexed { i, s -> s to ends.getOrNull(i - 1)?.let { s.netWorth - it.netWorth } }.reversed()
    }

    /** India vs international (US stocks, international funds, foreign-currency holdings). */
    fun geography(assets: List<ValuedAsset>): List<Pair<String, Double>> {
        val intl = assets.filter { it.asset.assetClass == AssetClass.INTL_EQUITY || !it.asset.currency.equals("INR", true) }
        val india = assets - intl.toSet()
        return listOf("India" to india.sumOf { it.valuation.current }, "International" to intl.sumOf { it.valuation.current }).filter { it.second > 0 }
    }

    fun pct(part: Double, total: Double): Int = if (total > 0) (part / total * 100).roundToInt() else 0
}

/** Showing US holdings in dollars: each holding at its own USD-INR rate if it has one, else today's. */
object Usd {
    fun rate(a: com.wealthvault.app.domain.model.Asset, usdInr: Double): Double = a.fxRate?.takeIf { it > 0 } ?: usdInr

    fun current(v: ValuedAsset, usdInr: Double): Double = v.valuation.current / rate(v.asset, usdInr)
    fun invested(v: ValuedAsset, usdInr: Double): Double = v.valuation.invested / rate(v.asset, usdInr)

    /** "$1,234.56", "$12.3K", "$1.25M". */
    fun format(v: Double, compact: Boolean = true): String {
        val a = kotlin.math.abs(v)
        val s = when {
            compact && a >= 1_000_000 -> String.format(java.util.Locale.ENGLISH, "%.2fM", a / 1_000_000)
            compact && a >= 10_000 -> String.format(java.util.Locale.ENGLISH, "%.1fK", a / 1_000)
            else -> String.format(java.util.Locale.ENGLISH, "%,.2f", a)
        }
        return (if (v < 0) "-$" else "$") + s
    }
}
