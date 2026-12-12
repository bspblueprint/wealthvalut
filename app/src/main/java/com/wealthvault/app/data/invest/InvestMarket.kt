package com.wealthvault.app.data.invest

import com.wealthvault.app.data.market.MarketData
import com.wealthvault.app.data.market.McpClient
import com.wealthvault.app.data.market.McpException
import com.wealthvault.app.data.market.McpTool
import com.wealthvault.app.domain.invest.Close
import com.wealthvault.app.domain.invest.Fundamentals
import com.wealthvault.app.domain.invest.StockStats
import com.wealthvault.app.domain.market.NseQuote
import com.wealthvault.app.domain.market.NseQuoteParser
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class StockView(val quote: NseQuote, val fundamentals: Fundamentals)

/**
 * Trial Invest tab: NSE data for the watchlist, from the same free NSE MCP server the app already uses
 * for NIFTY 50 and gold (no key, NSE only). Prices are delayed 1–3 minutes. Read-only.
 */
@Singleton
class InvestMarket @Inject constructor(http: OkHttpClient) {

    private val nse = McpClient(http, MarketData.NSE_LIVE)
    private val cache = HashMap<String, Pair<Long, StockView>>()
    @Volatile private var historyTool: Pair<McpTool?, Boolean>? = null

    /** Price and basic numbers in one NSE call (cached for a minute). */
    suspend fun stock(symbol: String, maxAgeMs: Long = 60_000L): StockView {
        val s = symbol.trim().uppercase()
        synchronized(cache) { cache[s]?.let { (at, v) -> if (System.currentTimeMillis() - at < maxAgeMs) return v } }
        val tree = try {
            nse.callTool(MarketData.NSE_QUOTE_TOOL, mapOf("symbol" to s))
        } catch (e: Exception) {
            synchronized(cache) { cache[s]?.second }?.let { return it }
            throw e
        }
        val quote = NseQuoteParser.parseRecord(s, tree) ?: throw McpException("No NSE price for $s")
        val view = StockView(quote, StockStats.fundamentals(tree))
        synchronized(cache) { cache[s] = System.currentTimeMillis() to view }
        return view
    }

    /**
     * About a year of daily closes, if NSE's server offers a history tool (one whose name mentions
     * history or chart). Empty when it doesn't; the screen then uses prices saved on the phone.
     */
    suspend fun history(symbol: String, today: LocalDate = LocalDate.now()): List<Close> {
        val tool = findHistoryTool() ?: return emptyList()
        val args = LinkedHashMap<String, String>()
        val names = tool.args.map { it.name }.ifEmpty { tool.stringArgs }
        val symArg = names.firstOrNull { it.contains("symbol", true) } ?: names.firstOrNull() ?: return emptyList()
        args[symArg] = symbol.trim().uppercase()
        val from = names.firstOrNull { it.contains("from", true) || it.contains("start", true) }
        val to = names.firstOrNull { it.contains("to", true) && it != symArg && it != from || it.contains("end", true) }
        val fmt = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH)
        from?.let { args[it] = today.minusYears(1).minusDays(7).format(fmt) }
        to?.let { args[it] = today.format(fmt) }
        names.firstOrNull { it.contains("series", true) }?.let { args[it] = "EQ" }
        return runCatching { StockStats.closes(nse.callTool(tool.name, args)) }.getOrDefault(emptyList())
    }

    private suspend fun findHistoryTool(): McpTool? {
        historyTool?.let { return it.first }
        val tools = runCatching { nse.listTools() }.getOrNull() ?: return null
        val t = tools.firstOrNull { it.name.contains("histor", true) && (it.name.contains("price", true) || it.name.contains("stock", true) || it.name.contains("equity", true)) }
            ?: tools.firstOrNull { it.name.contains("histor", true) && !it.name.contains("index", true) }
            ?: tools.firstOrNull { it.name.contains("chart", true) }
        historyTool = t to true
        return t
    }

    /** Names of NSE's tools, shown on the Invest tab's "About the data" line. */
    suspend fun historyToolName(): String? = findHistoryTool()?.name
}
