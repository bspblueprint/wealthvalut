package com.wealthvault.app.domain.invest

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Basic numbers for a watchlist stock, as far as NSE's reply has them (null = NSE didn't send it). */
data class Fundamentals(
    val pe: Double? = null,
    val sectorPe: Double? = null,
    val dividendYield: Double? = null,
    val eps: Double? = null,
    val bookValue: Double? = null,
    val faceValue: Double? = null,
    val marketCapCr: Double? = null,
    val industry: String? = null,
    /** % change over 30 days / 365 days, when NSE sends them with the quote. */
    val change30d: Double? = null,
    val change365d: Double? = null,
)

/** One day's closing price. */
data class Close(val day: LocalDate, val price: Double)

/** Returns over the usual periods, from a close series (null where the series doesn't reach back far enough). */
data class Performance(
    val m1: Double? = null,
    val m3: Double? = null,
    val m6: Double? = null,
    val y1: Double? = null,
    /** Where the series came from, for the screen: "NSE history" or "Saved on this phone". */
    val source: String = "",
)

/**
 * Reads fundamentals and price history out of NSE's MCP replies. The field names aren't formally
 * documented, so like [com.wealthvault.app.domain.market.NseQuoteParser] it looks for the usual
 * names anywhere in the tree instead of one exact layout.
 */
object StockStats {

    private val PE = listOf("pdsymbolpe", "symbolpe", "peratio", "pe", "pricetoearnings", "ttmpe")
    private val SECTOR_PE = listOf("pdsectorpe", "sectorpe", "industrype")
    private val DIV_YIELD = listOf("dividendyield", "divyield", "yield", "dividendyieldpct")
    private val EPS = listOf("eps", "ttmeps", "earningspershare")
    private val BOOK = listOf("bookvalue", "bvps", "bookvaluepershare")
    private val FACE = listOf("facevalue", "fv")
    private val MCAP = listOf("marketcap", "totalmarketcap", "mktcap", "marketcapitalisation", "marketcapitalization", "ffmc")
    private val INDUSTRY = listOf("industry", "basicindustry", "sector", "pdsectorind")
    private val CH30 = listOf("perchange30d", "pchange30d", "change30d", "onemonthchange")
    private val CH365 = listOf("perchange365d", "pchange365d", "change365d", "oneyearchange", "yearchange")

    private val CLOSE = listOf("close", "closeprice", "chclosingprice", "closingprice", "ltp", "lastprice", "price")
    private val DATE = listOf("date", "chtimestamp", "mtimestamp", "timestamp", "tradedate", "day")

    fun fundamentals(tree: Any?): Fundamentals {
        val flat = flatten(tree)
        fun num(keys: List<String>): Double? = keys.firstNotNullOfOrNull { k ->
            flat.entries.filter { leaf(it.key) == k }.minByOrNull { depth(it.key) }?.value?.let(::toNum)
        }
        fun text(keys: List<String>): String? = keys.firstNotNullOfOrNull { k ->
            flat.entries.filter { leaf(it.key) == k }.minByOrNull { depth(it.key) }?.value
                ?.takeIf { it is String && it.isNotBlank() && toNum(it) == null }?.toString()
        }
        val mcap = num(MCAP)?.let { v -> if (v > 1e9) v / 1e7 else v } // rupees → crore when it's clearly in rupees
        return Fundamentals(
            pe = num(PE)?.takeIf { it > 0 },
            sectorPe = num(SECTOR_PE)?.takeIf { it > 0 },
            dividendYield = num(DIV_YIELD)?.takeIf { it >= 0 && it < 100 },
            eps = num(EPS),
            bookValue = num(BOOK),
            faceValue = num(FACE)?.takeIf { it > 0 },
            marketCapCr = mcap?.takeIf { it > 0 },
            industry = text(INDUSTRY),
            change30d = num(CH30),
            change365d = num(CH365),
        )
    }

    /** Daily closes found anywhere in a history reply, oldest first, one per day. */
    fun closes(tree: Any?): List<Close> {
        val out = HashMap<LocalDate, Double>()
        objects(tree).forEach { m ->
            val keys = m.entries.associate { norm(it.key.toString()) to it.value }
            val day = DATE.firstNotNullOfOrNull { k -> keys[k]?.let(::toDate) } ?: return@forEach
            val price = CLOSE.firstNotNullOfOrNull { k -> keys[k]?.let(::toNum) }?.takeIf { it > 0 } ?: return@forEach
            out[day] = price
        }
        return out.entries.sortedBy { it.key }.map { Close(it.key, it.value) }
    }

    /** % returns from the latest close back 1, 3, 6 and 12 months (nearest close on or before each date). */
    fun performance(closes: List<Close>, source: String): Performance {
        if (closes.size < 2) return Performance(source = source)
        val sorted = closes.sortedBy { it.day }
        val last = sorted.last()
        fun back(months: Long): Double? {
            val target = last.day.minusMonths(months)
            if (sorted.first().day.isAfter(target.plusDays(5))) return null
            val base = sorted.lastOrNull { !it.day.isAfter(target) } ?: sorted.first()
            return if (base.price > 0 && base.day != last.day) (last.price - base.price) / base.price * 100 else null
        }
        return Performance(back(1), back(3), back(6), back(12), source)
    }

    // ------------------------------------------------------------------ helpers

    private val DATE_FORMATS = listOf("yyyy-MM-dd", "dd-MMM-yyyy", "dd-MM-yyyy", "dd/MM/yyyy", "d-MMM-yyyy", "dd MMM yyyy")
        .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    internal fun toDate(v: Any?): LocalDate? {
        val s = v?.toString()?.trim() ?: return null
        if (s.isEmpty()) return null
        // epoch millis or seconds
        s.toLongOrNull()?.let { n ->
            val ms = if (n > 10_000_000_000L) n else n * 1000
            return runCatching { java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.of("Asia/Kolkata")).toLocalDate() }.getOrNull()
        }
        val heads = listOf(s.substringBefore('T'), s.substringBefore(' '), s.take(11), s.take(10)).map { it.trim() }.distinct()
        for (h in heads) {
            // "10-DEC-2026" → "10-Dec-2026" so the month name parses
            val fixed = h.replace(Regex("[A-Za-z]{3}")) { m -> m.value.lowercase().replaceFirstChar { it.uppercase() } }
            for (cand in listOf(h, fixed)) for (f in DATE_FORMATS) runCatching { return LocalDate.parse(cand, f) }
        }
        return null
    }

    private fun objects(tree: Any?): List<Map<*, *>> {
        val out = ArrayList<Map<*, *>>()
        fun walk(n: Any?) {
            when (n) {
                is Map<*, *> -> { out += n; n.values.forEach { walk(it) } }
                is List<*> -> n.forEach { walk(it) }
            }
        }
        walk(tree)
        return out
    }

    private fun flatten(tree: Any?): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        fun walk(node: Any?, prefix: String) {
            when (node) {
                is Map<*, *> -> node.forEach { (k, v) ->
                    val p = if (prefix.isEmpty()) norm(k.toString()) else prefix + "." + norm(k.toString())
                    if (v is Map<*, *> || v is List<*>) walk(v, p) else out.putIfAbsent(p, v)
                }
                is List<*> -> node.firstOrNull()?.let { walk(it, prefix) }
                else -> if (prefix.isNotEmpty()) out.putIfAbsent(prefix, node)
            }
        }
        walk(tree, "")
        return out
    }

    private fun norm(k: String) = k.lowercase().filter { it.isLetterOrDigit() }
    private fun leaf(path: String) = path.substringAfterLast('.')
    private fun depth(path: String) = path.count { it == '.' }

    internal fun toNum(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is String -> v.replace(",", "").replace("₹", "").replace("%", "").trim().toDoubleOrNull()
        else -> null
    }
}
