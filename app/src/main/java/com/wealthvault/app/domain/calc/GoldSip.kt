package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.round

/**
 * Digital gold SIP: on each SIP date the app buys `amount / (24K rate × 1.03)` grams (3% GST is
 * paid on digital gold purchases), adds them to the holding and updates the average cost. Runs when
 * the app opens on or after the date, using that day's live 24K rate, so a missed day is caught up.
 */
object GoldSip {
    const val DIGITAL = "Digital gold"
    /** Selling digital gold fetches about this much less than the market rate (platform spread). */
    const val SELL_SPREAD = 0.03
    const val GST = 0.03
    private const val LOG_KEEP = 12

    data class Buy(val date: LocalDate, val amount: Double, val grams: Double, val ratePerGram: Double)

    fun isDigitalGoldSip(a: Asset): Boolean =
        a.type == AssetType.GOLD_ETF && a.extra(X.GOLD_KIND) == DIGITAL && (a.extraDouble(X.SIP_AMOUNT) ?: 0.0) > 0

    fun sipDay(a: Asset): Int = (a.extra(X.SIP_DAY)?.toIntOrNull() ?: 1).coerceIn(1, 31)

    /** The SIP date in [ym] (the 31st becomes the month's last day). */
    fun dateIn(ym: YearMonth, day: Int): LocalDate = ym.atDay(minOf(day, ym.lengthOfMonth()))

    /** Next SIP date on or after [from]. */
    fun nextDate(a: Asset, from: LocalDate): LocalDate {
        val d = dateIn(YearMonth.from(from), sipDay(a))
        return if (d.isBefore(from)) dateIn(YearMonth.from(from).plusMonths(1), sipDay(a)) else d
    }

    /**
     * SIP dates whose grams haven't been added yet, up to [today]. Starts after the last applied date,
     * or from "Add SIP grams from"; with neither, nothing is due (the app first records today as the
     * starting point, so grams you entered aren't counted twice).
     */
    fun due(a: Asset, today: LocalDate): List<LocalDate> {
        if (!isDigitalGoldSip(a)) return emptyList()
        val last = a.extra(X.SIP_LAST)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val from = last?.plusDays(1) ?: a.extra(X.SIP_FROM)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return emptyList()
        val out = ArrayList<LocalDate>()
        var d = nextDate(a, from)
        while (!d.isAfter(today) && out.size < 60) { out += d; d = dateIn(YearMonth.from(d).plusMonths(1), sipDay(a)) }
        return out
    }

    /** Adds the grams for [dates] at [ratePerGram] (24K excl. GST). Returns the updated asset and what was bought. */
    fun apply(a: Asset, dates: List<LocalDate>, ratePerGram: Double): Pair<Asset, List<Buy>> {
        val amount = a.extraDouble(X.SIP_AMOUNT) ?: return a to emptyList()
        if (dates.isEmpty() || ratePerGram <= 0) return a to emptyList()
        val price = ratePerGram * (1 + GST)
        val buys = dates.map { Buy(it, amount, round4(amount / price), ratePerGram) }
        val qty0 = a.quantity ?: 0.0
        val cost0 = qty0 * (a.avgCost ?: price)
        val qty = round4(qty0 + buys.sumOf { it.grams })
        val cost = cost0 + buys.sumOf { it.amount }
        val log = (buys.map { "${it.date}=${it.grams}@${round2(it.ratePerGram)}" } + a.extra(X.SIP_LOG).orEmpty().split(';').filter { it.isNotBlank() })
            .take(LOG_KEEP).joinToString(";")
        val extras = a.extras + mapOf(X.SIP_LAST to dates.max().toString(), X.SIP_LOG to log)
        return a.copy(
            quantity = qty,
            avgCost = if (qty > 0) round2(cost / qty) else a.avgCost,
            investedAmount = a.investedAmount?.let { it + buys.sumOf { b -> b.amount } },
            extras = extras,
        ) to buys
    }

    /** First run for a SIP: remember today as the starting point. */
    fun markStart(a: Asset, today: LocalDate): Asset = a.copy(extras = a.extras + (X.SIP_LAST to today.toString()))

    fun needsStart(a: Asset): Boolean = isDigitalGoldSip(a) && a.extra(X.SIP_LAST) == null && a.extra(X.SIP_FROM) == null

    /** Recent buys, newest first. */
    fun log(a: Asset): List<Buy> = a.extra(X.SIP_LOG).orEmpty().split(';').mapNotNull { e ->
        val d = e.substringBefore('=', "").let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
        val g = e.substringAfter('=').substringBefore('@').toDoubleOrNull() ?: return@mapNotNull null
        val r = e.substringAfter('@', "").toDoubleOrNull() ?: 0.0
        Buy(d, a.extraDouble(X.SIP_AMOUNT) ?: 0.0, g, r)
    }

    private fun round4(v: Double) = round(v * 10_000) / 10_000
    private fun round2(v: Double) = round(v * 100) / 100
}
