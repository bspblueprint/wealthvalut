package com.wealthvault.app.domain.market

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A delayed (1–3 min) NSE quote from NSE's official public MCP server. */
data class NseQuote(
    val symbol: String,
    val lastPrice: Double,
    val change: Double? = null,
    val pChange: Double? = null,
    val prevClose: Double? = null,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val volume: Double? = null,
    val yearHigh: Double? = null,
    val yearLow: Double? = null,
    val name: String? = null,
    /** As reported by NSE (free text), e.g. "03-Dec-2026 10:41:12". */
    val asOf: String? = null,
)

/**
 * Reads a quote out of whatever JSON the MCP tool returns. The field names aren't formally
 * documented, so this looks for the usual NSE names anywhere in the tree (lastPrice, pChange,
 * priceInfo.intraDayHighLow.max, …) instead of depending on one exact layout.
 *
 * The tree is plain Kotlin: Map<String, Any?>, List<Any?>, String, Number, Boolean or null.
 */
object NseQuoteParser {

    private val LAST = listOf("lastprice", "ltp", "lasttradedprice", "lasttradeprice", "lastpx", "currentprice", "price", "last", "currentvalue", "indexvalue", "close")
    private val CHANGE = listOf("change", "netchange", "pricechange", "chg", "changeabs", "variation", "pointchange")
    private val PCHANGE = listOf("pchange", "percentchange", "percchange", "changepercent", "perchange", "pctchange", "changepct", "changeinpercent", "netchangepercent")
    private val PREV = listOf("previousclose", "prevclose", "previousprice", "prevprice", "baseprice")
    private val OPEN = listOf("open", "openprice", "dayopen")
    private val HIGH = listOf("dayhigh", "high", "highprice", "intradayhigh")
    private val LOW = listOf("daylow", "low", "lowprice", "intradaylow")
    private val VOLUME = listOf("totaltradedvolume", "volume", "tradedvolume", "totalvolume", "qty")
    private val YEAR_HIGH = listOf("yearhigh", "weekhigh52", "high52", "fiftytwoweekhigh", "52weekhigh", "week52high")
    private val YEAR_LOW = listOf("yearlow", "weeklow52", "low52", "fiftytwoweeklow", "52weeklow", "week52low")
    private val NAME = listOf("companyname", "securityname", "name", "longname")
    private val TIME = listOf("lastupdatetime", "lastupdated", "timestamp", "asof", "quotetime", "updatedat", "time", "tradetime")

    /** Error message NSE put inside a successful result, if any. */
    fun error(tree: Any?): String? = (tree as? Map<*, *>)?.let { m ->
        m.entries.firstOrNull { norm(it.key.toString()) == "error" }?.value?.let { v ->
            when (v) {
                is Map<*, *> -> v["message"]?.toString() ?: v.toString()
                false, null -> null
                else -> v.toString()
            }
        }
    }

    fun parse(symbol: String, tree: Any?): NseQuote? {
        if (tree == null || error(tree) != null) return null
        val flat = LinkedHashMap<String, Any?>()
        flatten(tree, "", flat)
        fun num(keys: List<String>): Double? {
            for (k in keys) {
                // the shallowest field wins, so an index's own "last" beats a constituent's in a nested list
                flat.entries.filter { leaf(it.key) == k }.minByOrNull { depth(it.key) }?.value?.let { toNum(it) }?.let { return it }
            }
            return null
        }
        fun text(keys: List<String>) = keys.firstNotNullOfOrNull { k ->
            flat.entries.filter { leaf(it.key) == k }.minByOrNull { depth(it.key) }?.value?.toString()?.takeIf { it.isNotBlank() }
        }

        // NSE's own nesting: intraDayHighLow / weekHighLow hold {min, max}
        fun minMax(group: String, which: String) = flat.entries.firstOrNull {
            val parts = it.key.split('.')
            parts.size >= 2 && parts[parts.size - 2] == group && parts.last() == which
        }?.value?.let { toNum(it) }

        val last = num(LAST) ?: return null
        if (last <= 0) return null
        val prev = num(PREV)
        val change = num(CHANGE) ?: prev?.let { last - it }
        val pChange = num(PCHANGE) ?: if (prev != null && prev > 0) (last - prev) / prev * 100 else null
        return NseQuote(
            symbol = symbol.uppercase(),
            lastPrice = last,
            change = change,
            pChange = pChange,
            prevClose = prev ?: change?.let { last - it },
            open = num(OPEN),
            high = num(HIGH) ?: minMax("intradayhighlow", "max"),
            low = num(LOW) ?: minMax("intradayhighlow", "min"),
            volume = num(VOLUME),
            yearHigh = num(YEAR_HIGH) ?: minMax("weekhighlow", "max"),
            yearLow = num(YEAR_LOW) ?: minMax("weekhighlow", "min"),
            name = text(NAME),
            asOf = text(TIME),
        )
    }

    /** Every object anywhere in the tree (depth-first), for list-shaped answers. */
    fun objects(tree: Any?): List<Map<*, *>> {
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

    /**
     * Quote for one entry of a list answer, e.g. the "NIFTY 50" row of an index response: the
     * object that has a value equal to [name] (case-insensitive) and a price.
     */
    fun parseRecord(name: String, tree: Any?): NseQuote? {
        // the most specific object naming [name]: a leaf record (no nested lists) beats a container
        // such as {"name": "NIFTY 50", "data": [ …constituents… ]}, whose first child is a stock
        val candidates = objects(tree).filter { m ->
            m.values.any { it is String && it.trim().equals(name, ignoreCase = true) } && parse(name, m) != null
        }
        val best = candidates.minByOrNull { m -> m.values.count { it is List<*> } * 100 + m.values.count { it is Map<*, *> } }
        return best?.let { parse(name, it) } ?: parse(name, tree)
    }

    /** (symbol, name) pairs from an "all stocks" answer, for search. */
    fun symbolList(tree: Any?): List<Pair<String, String>> = objects(tree).mapNotNull { m ->
        val sym = m.entries.firstOrNull { norm(it.key.toString()) == "symbol" }?.value as? String ?: return@mapNotNull null
        val nm = NAME.firstNotNullOfOrNull { k -> m.entries.firstOrNull { norm(it.key.toString()) == k }?.value as? String }
            ?: (m.entries.firstOrNull { norm(it.key.toString()) == "meta" }?.value as? Map<*, *>)?.let { meta ->
                meta.entries.firstOrNull { norm(it.key.toString()) == "companyname" }?.value as? String
            }
        sym.trim().uppercase().takeIf { it.isNotEmpty() && !it.contains(' ') }?.let { it to nm.orEmpty().trim() }
    }.distinctBy { it.first }

    /**
     * MCP streamable HTTP answers either with plain JSON or with an SSE stream
     * ("event: message\ndata: {...}"). Returns the JSON-RPC message text.
     */
    fun jsonRpcBody(body: String, contentType: String?): String {
        val sse = contentType?.contains("event-stream", true) == true || body.trimStart().startsWith("event:") || body.trimStart().startsWith("data:")
        if (!sse) return body
        val messages = ArrayList<String>()
        val current = StringBuilder()
        body.lineSequence().forEach { line ->
            when {
                line.startsWith("data:") -> current.append(line.removePrefix("data:").trimStart())
                line.isBlank() -> { if (current.isNotEmpty()) { messages += current.toString(); current.clear() } }
            }
        }
        if (current.isNotEmpty()) messages += current.toString()
        return messages.lastOrNull { it.contains("\"result\"") || it.contains("\"error\"") } ?: messages.lastOrNull().orEmpty()
    }

    private fun norm(k: String) = k.lowercase().filter { it.isLetterOrDigit() }
    private fun leaf(path: String) = path.substringAfterLast('.')
    private fun depth(path: String) = path.count { it == '.' }

    private fun flatten(node: Any?, prefix: String, out: MutableMap<String, Any?>) {
        when (node) {
            is Map<*, *> -> node.forEach { (k, v) ->
                val key = norm(k.toString())
                val p = if (prefix.isEmpty()) key else "$prefix.$key"
                if (v is Map<*, *> || v is List<*>) flatten(v, p, out) else out.putIfAbsent(p, v)
            }
            // a single-item list (e.g. data: [ {...} ]) is treated as that item
            is List<*> -> node.firstOrNull()?.let { flatten(it, prefix, out) }
            else -> if (prefix.isNotEmpty()) out.putIfAbsent(prefix, node)
        }
    }

    private fun toNum(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is String -> v.replace(",", "").replace("₹", "").replace("%", "").trim().toDoubleOrNull()
        else -> null
    }
}

/** NSE cash-market hours, Monday–Friday 09:15–15:30 IST (exchange holidays not included). */
object MarketHours {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    private val OPEN = LocalTime.of(9, 15)
    private val CLOSE = LocalTime.of(15, 30)

    fun isOpen(now: ZonedDateTime = ZonedDateTime.now(IST)): Boolean {
        val t = now.withZoneSameInstant(IST)
        if (t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY) return false
        val time = t.toLocalTime()
        return !time.isBefore(OPEN) && time.isBefore(CLOSE)
    }
}
