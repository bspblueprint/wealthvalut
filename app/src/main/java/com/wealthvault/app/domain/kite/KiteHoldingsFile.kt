package com.wealthvault.app.domain.kite

import com.wealthvault.app.domain.statement.StatementException
import com.wealthvault.app.domain.statement.StatementParser

/** Holdings read from a downloaded Kite file: shares/ETFs/SGBs and mutual funds, and which of the two the file covers. */
data class KiteFile(
    val stocks: List<KiteHolding>,
    val funds: List<KiteMfHolding>,
    val hasStocks: Boolean,
    val hasFunds: Boolean,
    /** "as on" date written in the file, if any. */
    val asOn: String?,
)

/**
 * Reads holdings downloaded from Zerodha:
 *  • Kite Console › Portfolio › Holdings › Download (.xlsx with Equity, Mutual Funds and Combined sheets, or CSV):
 *    Symbol, ISIN, Sector / Instrument Type, Quantity Available, Quantity Discrepant, Quantity Pledged…, Average Price, Previous Closing Price
 *  • Kite › Holdings › Download CSV: Instrument, Qty., Avg. cost, LTP, …
 * Only symbols, ISINs, quantities and prices are used; the client ID and totals in the file are ignored.
 */
object KiteHoldingsFile {
    private data class Cols(
        val symbol: Int, val isin: Int, val qty: Int, val extraQty: List<Int>, val avg: Int, val price: Int,
        val sector: Int, val type: Int,
    )

    private val SERIES = Regex("""-(?:BE|BZ|BL|SM|ST|GB|SG|IV|RR|N[0-9A-Z])$""")

    private fun norm(s: String) = s.trim().lowercase().replace(Regex("""\s+"""), " ")

    private fun header(row: List<String>): Cols? {
        val h = row.map(::norm)
        fun idx(p: (String) -> Boolean) = h.indexOfFirst(p)
        val symbol = idx { it == "symbol" || it == "instrument" || it == "tradingsymbol" || it == "scheme" || it == "fund" }
        val qty = idx { it == "quantity available" || it == "qty." || it == "qty" || it == "quantity" }
        val avg = idx { it == "average price" || it == "avg. cost" || it == "avg cost" || it == "average cost" }
        if (symbol < 0 || qty < 0 || avg < 0) return null
        val extra = h.indices.filter { i -> h[i] == "quantity discrepant" || h[i].startsWith("quantity pledged") || h[i] == "t1 quantity" }
        val price = idx { it == "ltp" || it == "last price" || it == "previous closing price" || it == "close price" || it == "cur. price" }
        return Cols(symbol, idx { it == "isin" }, qty, extra, avg, price, idx { it == "sector" }, idx { it == "instrument type" })
    }

    private fun num(s: String?): Double = s?.replace(",", "")?.trim()?.toDoubleOrNull() ?: 0.0

    private data class Sheet(val stocks: List<KiteHolding>, val funds: List<KiteMfHolding>, val kind: String)

    private fun sheet(rows: List<List<String>>): Sheet? {
        val at = rows.indexOfFirst { header(it) != null }
        if (at < 0) return null
        val c = header(rows[at])!!
        // Console: "Sector" = equity sheet, "Instrument Type" = mutual funds, both = combined; Kite web CSV: shares only
        val kind = when {
            c.sector >= 0 && c.type >= 0 -> "combined"
            c.type >= 0 -> "funds"
            else -> "stocks"
        }
        val stocks = ArrayList<KiteHolding>()
        val funds = ArrayList<KiteMfHolding>()
        rows.drop(at + 1).forEach { r ->
            val sym = r.getOrNull(c.symbol)?.trim().orEmpty()
            if (sym.isEmpty() || sym.equals("total", true)) return@forEach
            val qty = num(r.getOrNull(c.qty)) + c.extraQty.sumOf { num(r.getOrNull(it)) }
            if (qty <= 0) return@forEach
            val avg = num(r.getOrNull(c.avg))
            val price = num(r.getOrNull(c.price))
            val isin = r.getOrNull(c.isin)?.trim().orEmpty()
            val type = r.getOrNull(c.type)?.trim().orEmpty()
            val isFund = kind == "funds" || (kind == "combined" && type.isNotEmpty() && type != "-")
            if (isFund) funds += KiteMfHolding(isin, sym, null, qty, avg, price)
            // Kite web adds the series to some symbols ("XYZ-BE"); "BAJAJ-AUTO" is a real symbol and stays
            else stocks += KiteHolding(sym.replace(SERIES, ""), "NSE", isin, qty, avg, price, price)
        }
        return Sheet(stocks, funds, kind)
    }

    fun parse(bytes: ByteArray): KiteFile {
        val tables = StatementParser.tables(bytes)
        val sheets = tables.mapNotNull(::sheet)
        if (sheets.isEmpty()) throw StatementException("Couldn't find Kite holdings columns (Symbol / Instrument, Quantity, Average price). Download holdings from Kite Console or Kite.")
        val asOn = tables.flatten().flatten().firstNotNullOfOrNull { Regex("""as on (\d{4}-\d{2}-\d{2})""").find(it)?.groupValues?.get(1) }
        // the Equity and Mutual Funds sheets, or else the Combined one (never both: that would count twice)
        val separate = sheets.filter { it.kind != "combined" }
        val use = if (separate.isNotEmpty()) separate else sheets.filter { it.kind == "combined" }
        val hasFundsSheet = use.any { it.kind == "funds" || it.kind == "combined" }
        return KiteFile(
            stocks = use.flatMap { it.stocks }.distinctBy { it.isin.ifBlank { it.symbol } },
            funds = use.flatMap { it.funds }.distinctBy { it.isin.ifBlank { it.fund } },
            hasStocks = use.any { it.kind != "funds" },
            hasFunds = hasFundsSheet,
            asOn = asOn,
        )
    }
}
