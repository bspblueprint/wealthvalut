package com.wealthvault.app.data.invest

import com.wealthvault.app.data.kite.KiteAuthException
import com.wealthvault.app.data.kite.KiteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** What the Invest tab shows from the Zerodha account. */
data class KiteAccount(
    val userId: String,
    val userName: String?,
    /** Equity segment: cash you can use now (live balance), opening cash, and margin already used. */
    val available: Double?,
    val openingBalance: Double?,
    val used: Double?,
)

/**
 * Trial Invest tab: reads the Kite profile and funds (GET /user/profile and GET /user/margins) with the
 * session you log in to on the Kite screen. Read-only: it makes only these two GET calls and never
 * places, changes or cancels orders. The access token stays encrypted on the phone (Android Keystore).
 */
@Singleton
class KiteAccountReader @Inject constructor(private val http: OkHttpClient, private val store: KiteStore) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Null when Kite isn't set up or the day's login has expired (Zerodha ends sessions at 6 AM). */
    suspend fun read(): KiteAccount? {
        val s = store.current()
        val key = s.apiKey ?: return null
        if (!s.tokenValid) return null
        val token = store.accessToken() ?: return null
        val profile = try { get("/user/profile", key, token) } catch (e: KiteAuthException) { store.clearToken(); return null }
        val margins = runCatching { get("/user/margins", key, token) }.getOrNull()
        val equity = margins?.get("equity") as? JsonObject
        val avail = equity?.get("available") as? JsonObject
        fun num(o: JsonObject?, k: String) = o?.get(k)?.jsonPrimitive?.doubleOrNull
        return KiteAccount(
            userId = profile["user_id"]?.jsonPrimitive?.contentOrNull ?: s.userId.orEmpty(),
            userName = profile["user_shortname"]?.jsonPrimitive?.contentOrNull ?: profile["user_name"]?.jsonPrimitive?.contentOrNull,
            available = num(avail, "live_balance") ?: num(equity, "net"),
            openingBalance = num(avail, "opening_balance") ?: num(avail, "cash"),
            used = num(equity?.get("utilised") as? JsonObject, "debits"),
        )
    }

    private suspend fun get(path: String, apiKey: String, token: String): JsonObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(BASE + path)
            .header("X-Kite-Version", "3").header("Authorization", "token $apiKey:$token").get().build()
        http.newCall(req).execute().use { r ->
            val body = runCatching { json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject }.getOrNull()
            val errorType = body?.get("error_type")?.jsonPrimitive?.contentOrNull
            if (r.code == 403 || errorType == "TokenException") throw KiteAuthException("Kite session expired")
            if (!r.isSuccessful || body == null) throw IOException(body?.get("message")?.jsonPrimitive?.contentOrNull ?: "Kite error HTTP ${r.code}")
            body["data"] as? JsonObject ?: throw IOException("Empty response from Kite")
        }
    }

    private companion object { const val BASE = "https://api.kite.trade" }
}
