package com.wealthvault.app.data.market

import android.content.Context
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.domain.market.ArgSpec
import com.wealthvault.app.domain.market.IndexArgs
import com.wealthvault.app.domain.market.NseQuote
import com.wealthvault.app.domain.market.NseQuoteParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class GoldSource(val label: String) { NSE_EGR("NSE EGR 999, per gram"), INDIA_FROM_SPOT("Spot + import duty, excl. GST") }
data class GoldQuote(val quote: NseQuote, val source: GoldSource)

/** "NSE" (built in) or "BSE" (your own MCP server, set in Settings). */
data class Listing(val symbol: String, val exchange: String = "NSE") {
    val key get() = "$exchange:$symbol"
}

/**
 * Prices for the app, from MCP servers:
 *  • NSE — NSE's official public server (https://mcp.nseindia.in/cmmkt/mcp). Free, no key,
 *    delayed 1–3 minutes, for personal informational use.
 *  • BSE — BSE has no official public MCP server, so BSE stock quotes come from an MCP
 *    server you add in Settings (URL + optional token). Without one they're skipped.
 */
@Singleton
class MarketData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val settings: SettingsStore,
) {
    private val nse = McpClient(http, NSE_LIVE)
    @Volatile private var bse: McpClient? = null
    private val cache = HashMap<String, Pair<Long, NseQuote>>()
    private val gate = Semaphore(PARALLEL)
    private val dirLock = Mutex()
    @Volatile private var directory: List<Pair<String, String>>? = null

    // ------------------------------------------------------------------ quotes

    suspend fun quotes(items: Collection<Listing>, maxAgeMs: Long = CACHE_MS): Map<String, Result<NseQuote>> = coroutineScope {
        items.distinctBy { it.key }.map { l -> async { l.key to runCatching { quote(l, maxAgeMs) } } }.awaitAll().toMap()
    }

    suspend fun quote(l: Listing, maxAgeMs: Long = CACHE_MS): NseQuote {
        val key = l.key.uppercase()
        cached(key, maxAgeMs)?.let { return it }
        if (l.exchange.equals(INDEX, true)) return index(l.symbol, maxAgeMs)
        val q = try {
            gate.withPermit { if (l.exchange.equals("BSE", true)) bseQuote(l.symbol) else nseQuote(l.symbol) }
        } catch (e: Exception) {
            // keep showing the last good price rather than a blank (without marking it fresh)
            return cached(key, Long.MAX_VALUE) ?: throw e
        }
        synchronized(cache) { cache[key] = System.currentTimeMillis() to q }
        return q
    }

    suspend fun bseConfigured(): Boolean = settings.current().bseMcpUrl.isNotBlank()

    /** NSE indices offered in search. */
    fun indexNames(): List<String> = INDEX_NAMES

    fun cachedAgeMs(l: Listing): Long? = synchronized(cache) { cache[l.key.uppercase()]?.first?.let { System.currentTimeMillis() - it } }

    private fun cached(key: String, maxAgeMs: Long): NseQuote? = synchronized(cache) {
        cache[key]?.let { (at, q) -> if (System.currentTimeMillis() - at < maxAgeMs) q else null }
    }

    private suspend fun nseQuote(symbol: String): NseQuote {
        val s = symbol.trim().uppercase()
        val tree = nse.callTool(NSE_QUOTE_TOOL, mapOf("symbol" to s))
        return NseQuoteParser.parseRecord(s, tree) ?: throw McpException("No NSE price for $s")
    }

    private suspend fun bseQuote(symbol: String): NseQuote {
        val client = bseClient() ?: throw McpException("Add a BSE data source in Settings to price BSE stocks")
        val (tool, arg) = bseTool(client)
        val tree = client.callTool(tool, mapOf(arg to symbol.trim().uppercase()))
        return NseQuoteParser.parseRecord(symbol, tree) ?: throw McpException("No BSE price for $symbol")
    }

    // ------------------------------------------------------------------ indices

    /** NIFTY 50 / NIFTY BANK … from NSE. */
    suspend fun index(name: String, maxAgeMs: Long = CACHE_MS): NseQuote {
        val key = "IDX:" + name.uppercase()
        cached(key, maxAgeMs)?.let { return it }
        val q = try {
            gate.withPermit { nseIndex(name) }
        } catch (e: Exception) {
            return cached(key, Long.MAX_VALUE) ?: throw e
        }
        synchronized(cache) { cache[key] = System.currentTimeMillis() to q }
        return q
    }

    /**
     * NSE index value from NSE's live-market tool (cm_get_live_market_data). The argument name and
     * the exact index spelling come from the tool's own schema ([IndexArgs]); if the schema doesn't
     * list values, NSE's usual spellings are tried in turn ("NIFTY 50", "NIFTY50", "NIFTY").
     * Whatever works is remembered, so later refreshes make a single call.
     */
    private suspend fun nseIndex(name: String): NseQuote {
        val tools = nse.listTools()
        val attempts = ArrayList<Pair<String, Map<String, String>>>()
        workingIndexCall[name.uppercase()]?.let { attempts += it }
        val primary = tools.firstOrNull { it.name == NSE_INDEX_TOOL }
            ?: tools.firstOrNull { it.name.contains("market_data", true) || it.name.contains("index", true) }
        primary?.let { t -> IndexArgs.plan(name, t.args.ifEmpty { t.stringArgs.map { ArgSpec(it) } }).forEach { attempts += t.name to it } }
        // a tool listing all indices, if NSE adds one
        tools.filter { it.name.contains("indices", true) && it !== primary }.forEach { t ->
            IndexArgs.plan(name, t.args).take(2).forEach { attempts += t.name to it }
        }
        val log = ArrayList<String>()
        for ((tool, args) in attempts.distinct().take(MAX_INDEX_TRIES)) {
            val label = tool + args.entries.joinToString(", ", "(", ")") { "${it.key}=\"${it.value}\"" }
            val q = try {
                parseIndex(name, nse.callTool(tool, args))
            } catch (e: Exception) {
                log += "$label → ${e.message?.take(120)}"; continue
            }
            if (q != null) {
                workingIndexCall[name.uppercase()] = tool to args
                lastIndexSource = label
                lastIndexLog = log
                return q
            }
            log += "$label → reply had no ${name} level"
        }
        lastIndexLog = log
        throw McpException(if (primary == null) "NSE has no index tool" else "NSE returned no value for $name")
    }

    /** The index's own record in a reply, under any of its spellings, if it looks like an index level. */
    private fun parseIndex(name: String, tree: Any?): NseQuote? {
        NseQuoteParser.error(tree)?.let { throw McpException(it) }
        for (alias in IndexArgs.aliases(name)) {
            val q = NseQuoteParser.parseRecord(alias, tree) ?: continue
            if (plausibleIndex(name, q.lastPrice)) return q.copy(symbol = name.uppercase(), name = name)
        }
        return null
    }

    private val workingIndexCall = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Map<String, String>>>()
    @Volatile private var lastIndexLog: List<String> = emptyList()

    /** Guards against picking a constituent stock's price instead of the index level. */
    private fun plausibleIndex(name: String, v: Double): Boolean = when {
        name.equals("INDIA VIX", true) -> v in 1.0..200.0
        name.startsWith("NIFTY", true) -> v > 1_000
        else -> v > 0
    }

    @Volatile var lastIndexSource: String? = null
        private set

    /** For Settings → Market data → Test: what the NSE server offers, what was sent and what came back. */
    suspend fun diagnose(): String {
        val tools = try { nse.listTools() } catch (e: Exception) { return "NSE server: not reachable (${e.message})" }
        return buildString {
            append("NSE server: connected, ${tools.size} tools\n")
            tools.firstOrNull { it.name == NSE_INDEX_TOOL }?.let { t -> append("${t.name}: ${IndexArgs.describe(t.args)}\n") }
                ?: append("$NSE_INDEX_TOOL: not offered. Tools: ${tools.joinToString { it.name }}\n")
            workingIndexCall.remove("NIFTY 50")
            runCatching { index("NIFTY 50", 0L) }
                .onSuccess {
                    append("NIFTY 50: ${"%,.2f".format(java.util.Locale.ENGLISH, it.lastPrice)} (${it.pChange?.let { p -> "%+.2f%%".format(java.util.Locale.ENGLISH, p) } ?: "no change"})\n")
                    append("  via ${lastIndexSource ?: "?"}\n")
                }
                .onFailure { append("NIFTY 50: failed (${it.message})\n") }
            lastIndexLog.take(6).forEach { append("  tried ").append(it).append('\n') }
            runCatching { gold(0L) }
                .onSuccess { append("Gold: ₹${"%,.0f".format(java.util.Locale.ENGLISH, it.quote.lastPrice)}/g · ${it.source.label}") }
                .onFailure { append("Gold: failed (${it.message})") }
        }
    }

    // ------------------------------------------------------------------ gold

    /**
     * Gold price per gram in INR. First choice is NSE's own Electronic Gold Receipt for 1 g of
     * 999 gold (GOLD1G99): an Indian market price, quoted through the same NSE MCP server. If NSE
     * doesn't return it, uses the international spot price in INR from xaus.com (free, no key)
     * plus Indian import duty (Settings, 15% by default), which gives the Indian 24K rate
     * before 3% GST. If both fail, the last good value is kept.
     */
    suspend fun gold(maxAgeMs: Long = CACHE_MS): GoldQuote {
        synchronized(cache) {
            goldCache?.let { (at, g) -> if (System.currentTimeMillis() - at < maxAgeMs) return g }
        }
        val g = runCatching { goldEgr(maxAgeMs) }
            .recoverCatching { goldFromSpot() }
            .getOrElse { e -> return goldCache?.second ?: throw e }
        synchronized(cache) { goldCache = System.currentTimeMillis() to g }
        return g
    }

    /** NSE's Electronic Gold Receipt, 1 g of 999 gold: an Indian exchange price, the same anywhere in India. */
    suspend fun goldEgr(maxAgeMs: Long = CACHE_MS): GoldQuote =
        GoldQuote(quote(Listing(GOLD_EGR), maxAgeMs).copy(name = "Gold 999 (NSE EGR)"), GoldSource.NSE_EGR)

    /**
     * Indian 24K rate excl. GST = international spot (per gram, in INR) × (1 + import duty). Duty is 15% since
     * 13 May 2026 (10% BCD + 5% AIDC); adjustable in Settings in case it changes again. Trades round the clock on weekdays.
     */
    suspend fun goldFromSpot(): GoldQuote {
        val k = 1 + settings.current().goldImportDutyPct / 100.0
        val s = spotGold()
        return GoldQuote(
            s.copy(
                name = "Gold 24K India (excl. GST)", lastPrice = s.lastPrice * k, change = s.change?.let { it * k },
                prevClose = s.prevClose?.let { it * k }, open = s.open?.let { it * k }, high = s.high?.let { it * k }, low = s.low?.let { it * k },
            ),
            GoldSource.INDIA_FROM_SPOT,
        )
    }

    /** Drops the cached gold price, e.g. after the import-duty setting changes. */
    fun clearGold() { goldCache = null }
    @Volatile private var goldCache: Pair<Long, GoldQuote>? = null

    private suspend fun spotGold(): NseQuote = withContext(Dispatchers.IO) {
        val req = okhttp3.Request.Builder().url(XAUS_SPOT).header("Accept", "application/json").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw McpException("Gold price service error ${resp.code}")
            val tree = jsonToTree(kotlinx.serialization.json.Json.parseToJsonElement(resp.body?.string().orEmpty()))
            val xau = (tree as? Map<*, *>)?.get("xau") ?: tree
            NseQuoteParser.parse("GOLD", xau)?.copy(name = "Gold (international spot)") ?: throw McpException("No gold price in reply")
        }
    }

    // ------------------------------------------------------------------ search

    /** NSE symbols and names, downloaded once a day from NSE's "all equity stocks" tool. */
    suspend fun search(query: String, limit: Int = 30): List<Pair<String, String>> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return emptyList()
        val all = runCatching { symbolDirectory() }.getOrDefault(emptyList())
        return (all.filter { it.first.startsWith(q) } + all.filter { !it.first.startsWith(q) && (it.first.contains(q) || it.second.uppercase().contains(q)) })
            .take(limit)
    }

    private suspend fun symbolDirectory(): List<Pair<String, String>> = dirLock.withLock {
        directory?.let { return@withLock it }
        val file = File(context.cacheDir, "nse_symbols.tsv")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < DAY_MS
        val list = if (fresh) {
            withContext(Dispatchers.IO) { file.readLines().mapNotNull { l -> l.split('\t').takeIf { it.size >= 2 }?.let { it[0] to it[1] } } }
        } else {
            val tree = nse.callTool(NSE_ALL_STOCKS_TOOL, emptyMap())
            NseQuoteParser.symbolList(tree).sortedBy { it.first }.also { l ->
                if (l.isNotEmpty()) withContext(Dispatchers.IO) { file.writeText(l.joinToString("\n") { "${it.first}\t${it.second.replace('\t', ' ')}" }) }
            }
        }
        directory = list.ifEmpty { null }
        list
    }

    // ------------------------------------------------------------------ BSE source

    private suspend fun bseClient(): McpClient? {
        val s = settings.current()
        val url = s.bseMcpUrl.trim()
        if (url.isEmpty()) return null
        val token = settings.bseMcpToken()
        bse?.let { if (it.endpoint == url) return it }
        return McpClient(http, url, token).also { bse = it }
    }

    /** The configured quote tool, or the first tool whose name mentions "quote" (BSE-flavoured first). */
    private suspend fun bseTool(client: McpClient): Pair<String, String> {
        val wanted = settings.current().bseQuoteTool.trim()
        val tools = client.listTools()
        val tool = tools.firstOrNull { it.name == wanted }
            ?: tools.firstOrNull { it.name.contains("bse", true) && it.name.contains("quote", true) }
            ?: tools.firstOrNull { it.name.contains("quote", true) }
            ?: throw McpException("No quote tool on the BSE data source")
        return tool.name to (tool.stringArgs.firstOrNull() ?: "symbol")
    }

    /** For Settings: checks the BSE source and returns its tool names. */
    suspend fun testBseSource(): String {
        bse = null
        val client = bseClient() ?: throw McpException("Enter the server URL first")
        val (tool, arg) = bseTool(client)
        return "Connected. Quote tool: $tool($arg)"
    }

    companion object {
        const val NSE_LIVE = "https://mcp.nseindia.in/cmmkt/mcp"
        const val INDEX = "INDEX"
        val INDEX_NAMES = listOf(
            "NIFTY 50", "NIFTY BANK", "NIFTY NEXT 50", "NIFTY 100", "NIFTY 200", "NIFTY 500", "NIFTY MIDCAP 100", "NIFTY MIDCAP 50",
            "NIFTY SMALLCAP 100", "NIFTY IT", "NIFTY AUTO", "NIFTY PHARMA", "NIFTY FMCG", "NIFTY METAL", "NIFTY REALTY", "NIFTY ENERGY",
            "NIFTY FINANCIAL SERVICES", "NIFTY PSU BANK", "NIFTY PRIVATE BANK", "NIFTY MEDIA", "NIFTY INFRA", "INDIA VIX",
        )
        const val GOLD_EGR = "GOLD1G99"
        const val XAUS_SPOT = "https://xaus.com/api/v1/spot?currency=INR&unit=gram"
        const val NSE_QUOTE_TOOL = "cm_get_stock_quote"
        const val NSE_INDEX_TOOL = "cm_get_live_market_data"
        const val MAX_INDEX_TRIES = 6
        const val NSE_ALL_STOCKS_TOOL = "cm_get_equity_stocks"
        const val CACHE_MS = 60_000L
        const val PARALLEL = 4
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
