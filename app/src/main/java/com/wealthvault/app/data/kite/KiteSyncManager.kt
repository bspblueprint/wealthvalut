package com.wealthvault.app.data.kite

import com.wealthvault.app.data.market.AmfiNavService
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.kite.KiteHolding
import com.wealthvault.app.domain.kite.KiteMapping
import com.wealthvault.app.domain.kite.KiteMfHolding
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class KiteSyncResult(val added: Int, val updated: Int, val removed: Int, val equities: Int, val funds: Int, val mfError: String?) {
    val summary: String
        get() = buildString {
            append("$equities stocks/ETFs/SGBs, $funds mutual funds · $added added, $updated updated")
            if (removed > 0) append(", $removed sold removed")
            mfError?.let { append(" · MF: $it") }
        }
}

/** Login → token → holdings → assets. Only reads your portfolio; it can't place orders. */
@Singleton
class KiteSyncManager @Inject constructor(
    private val api: KiteApi,
    private val store: KiteStore,
    private val repo: FinanceRepository,
    private val amfi: AmfiNavService,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) {
    /**
     * Holdings from a file downloaded from Kite Console (.xlsx / CSV) or Kite (CSV): no API key or login needed.
     * Same matching as the API sync; holdings no longer in the file are removed only for the kinds it covers.
     */
    suspend fun importFile(uri: android.net.Uri): KiteSyncResult {
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: throw IOException("Couldn't open the file")
        if (bytes.size > 5 * 1024 * 1024) throw IOException("The file is too big for a holdings file")
        val f = com.wealthvault.app.domain.kite.KiteHoldingsFile.parse(bytes)
        if (f.stocks.isEmpty() && f.funds.isEmpty()) throw IOException("No holdings with a quantity in this file")
        val isinMap = if (f.funds.isEmpty()) emptyMap() else runCatching { amfi.schemeCodesByIsin() }.getOrDefault(emptyMap())
        val plan = KiteMapping.plan(
            existing = repo.assetsFlow.first(), holdings = f.stocks, mfHoldings = f.funds, schemeCodeByIsin = isinMap,
            now = System.currentTimeMillis(), coversStocks = f.hasStocks, coversFunds = f.hasFunds,
        )
        repo.applyKitePlan(plan)
        val result = KiteSyncResult(plan.added, plan.updated, plan.deleteIds.size, f.stocks.size, f.funds.size, null)
        store.recordSync("File" + (f.asOn?.let { " as on $it" } ?: "") + ": " + result.summary)
        return result
    }

    suspend fun loginUrl(): String? = store.current().apiKey?.let(api::loginUrl)

    suspend fun completeLogin(requestToken: String) {
        val s = store.current()
        val key = s.apiKey ?: throw IOException("Add your Kite API key first")
        val secret = store.apiSecret() ?: throw IOException("Add your Kite API secret first")
        val session = api.createSession(key, requestToken, secret)
        store.saveToken(session.accessToken, session.userId)
    }

    /** Throws [KiteAuthException] when a (re)login is needed. */
    suspend fun sync(): KiteSyncResult {
        val s = store.current()
        val key = s.apiKey ?: throw IOException("Add your Kite API key first")
        val token = store.accessToken()?.takeIf { s.tokenValid } ?: throw KiteAuthException("Log in to Kite to continue")
        val holdings = try {
            api.holdings(key, token)
        } catch (e: KiteAuthException) {
            store.clearToken(); throw e
        }
        var mfError: String? = null
        val funds = try { api.mfHoldings(key, token) } catch (e: KiteAuthException) { store.clearToken(); throw e } catch (e: Exception) {
            mfError = e.message; emptyList()
        }
        val isinMap = if (funds.isEmpty()) emptyMap() else runCatching { amfi.schemeCodesByIsin() }.getOrDefault(emptyMap())

        val plan = KiteMapping.plan(
            existing = repo.assetsFlow.first(),
            holdings = holdings.map {
                KiteHolding(it.tradingsymbol, it.exchange, it.isin, it.quantity + it.t1Quantity, it.averagePrice, it.lastPrice, it.closePrice)
            },
            mfHoldings = funds.map { KiteMfHolding(it.tradingsymbol, it.fund, it.folio, it.quantity, it.averagePrice, it.lastPrice) },
            schemeCodeByIsin = isinMap,
            now = System.currentTimeMillis(),
        )
        repo.applyKitePlan(plan)
        val result = KiteSyncResult(plan.added, plan.updated, plan.deleteIds.size, holdings.count { it.quantity + it.t1Quantity > 0 }, funds.count { it.quantity > 0 }, mfError)
        store.recordSync(result.summary)
        return result
    }

    suspend fun disconnect() = store.clearAll()
}
