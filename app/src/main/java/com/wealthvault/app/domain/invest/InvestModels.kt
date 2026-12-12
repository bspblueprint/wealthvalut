package com.wealthvault.app.domain.invest

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** A stock on the trial Invest tab's watchlist (NSE symbol). */
@Serializable
data class WatchItem(
    val symbol: String,
    val name: String = "",
    val addedAt: Long = 0,
    /** Price when added, for "since you added it". */
    val addedPrice: Double? = null,
)

/** "Tell me when SYMBOL goes above / falls below TARGET". Fires once, then waits until you turn it on again. */
@Serializable
data class PriceAlert(
    val id: Long,
    val symbol: String,
    val target: Double,
    /** true: price at or above target; false: at or below. */
    val above: Boolean,
    val createdAt: Long = 0,
    val triggeredAt: Long? = null,
    val triggeredPrice: Double? = null,
) {
    val active: Boolean get() = triggeredAt == null
    fun describe(): String = "$symbol ${if (above) "at or above" else "at or below"} ₹" + "%,.2f".format(java.util.Locale.ENGLISH, target)
}

@Serializable
data class SavedClose(val epochDay: Long, val price: Double)

/** Everything the trial Invest tab keeps on the phone. Stored on its own, so removing the tab removes it cleanly. */
@Serializable
data class InvestData(
    val watch: List<WatchItem> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    /** Chosen option per quiz question, once the quiz is finished. */
    val quizAnswers: List<Int>? = null,
    /** Last price seen each day per symbol, used for past performance when NSE sends no history. */
    val closes: Map<String, List<SavedClose>> = emptyMap(),
)

object PriceAlerts {

    /** Should an alert fire at [price]? */
    fun hits(a: PriceAlert, price: Double): Boolean = a.active && price > 0 && if (a.above) price >= a.target else price <= a.target

    /** Above or below is set from where the price is now: a target over today's price waits for a rise. */
    fun create(id: Long, symbol: String, target: Double, current: Double?, now: Long): PriceAlert =
        PriceAlert(id, symbol.uppercase(), target, above = current == null || target >= current, createdAt = now)

    /** Records today's price for [symbol], keeping about 400 days. */
    fun recordClose(data: InvestData, symbol: String, day: LocalDate, price: Double): InvestData {
        if (price <= 0) return data
        val key = symbol.uppercase()
        val list = data.closes[key].orEmpty().filter { it.epochDay != day.toEpochDay() } + SavedClose(day.toEpochDay(), price)
        return data.copy(closes = data.closes + (key to list.sortedBy { it.epochDay }.takeLast(400)))
    }

    fun savedCloses(data: InvestData, symbol: String): List<Close> =
        data.closes[symbol.uppercase()].orEmpty().map { Close(LocalDate.ofEpochDay(it.epochDay), it.price) }
}
