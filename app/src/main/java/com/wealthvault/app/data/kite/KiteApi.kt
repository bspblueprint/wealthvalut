package com.wealthvault.app.data.kite

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class KiteEnvelope<T>(
    val status: String = "",
    val data: T? = null,
    val message: String? = null,
    @SerialName("error_type") val errorType: String? = null,
)

@Serializable
data class KiteSessionDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("user_id") val userId: String? = null,
)

@Serializable
data class KiteHoldingDto(
    val tradingsymbol: String,
    val exchange: String = "NSE",
    val isin: String = "",
    val quantity: Double = 0.0,
    @SerialName("t1_quantity") val t1Quantity: Double = 0.0,
    @SerialName("average_price") val averagePrice: Double = 0.0,
    @SerialName("last_price") val lastPrice: Double = 0.0,
    @SerialName("close_price") val closePrice: Double = 0.0,
)

@Serializable
data class KiteMfHoldingDto(
    val folio: String? = null,
    val fund: String = "",
    val tradingsymbol: String = "",
    @SerialName("average_price") val averagePrice: Double = 0.0,
    @SerialName("last_price") val lastPrice: Double = 0.0,
    val quantity: Double = 0.0,
)

/** The access token is missing, expired or revoked — the user must log in to Kite again. */
class KiteAuthException(message: String) : IOException(message)

/** Minimal Kite Connect v3 client (session + portfolio only; no trading). */
@Singleton
class KiteApi @Inject constructor(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    fun loginUrl(apiKey: String) = "https://kite.zerodha.com/connect/login?v=3&api_key=$apiKey"

    /** Exchanges the one-time request_token for an access token. checksum = SHA-256(api_key + request_token + api_secret). */
    suspend fun createSession(apiKey: String, requestToken: String, apiSecret: String): KiteSessionDto {
        val checksum = MessageDigest.getInstance("SHA-256").digest((apiKey + requestToken + apiSecret).toByteArray())
            .joinToString("") { "%02x".format(it) }
        val body = FormBody.Builder().add("api_key", apiKey).add("request_token", requestToken).add("checksum", checksum).build()
        val req = Request.Builder().url("$BASE/session/token").header("X-Kite-Version", "3").post(body).build()
        return call(req, KiteSessionDto.serializer())
    }

    suspend fun holdings(apiKey: String, token: String): List<KiteHoldingDto> =
        call(authed("$BASE/portfolio/holdings", apiKey, token), ListSerializer(KiteHoldingDto.serializer()))

    suspend fun mfHoldings(apiKey: String, token: String): List<KiteMfHoldingDto> =
        call(authed("$BASE/mf/holdings", apiKey, token), ListSerializer(KiteMfHoldingDto.serializer()))

    private fun authed(url: String, apiKey: String, token: String) =
        Request.Builder().url(url).header("X-Kite-Version", "3").header("Authorization", "token $apiKey:$token").get().build()

    private suspend fun <T> call(request: Request, ser: KSerializer<T>): T = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val env = runCatching { json.decodeFromString(KiteEnvelope.serializer(ser), text) }.getOrNull()
            if (r.code == 403 || env?.errorType == "TokenException") throw KiteAuthException(env?.message ?: "Kite session expired")
            if (env == null || !r.isSuccessful || env.status != "success") throw IOException(env?.message ?: "Kite error HTTP ${r.code}")
            env.data ?: throw IOException("Empty response from Kite")
        }
    }

    private companion object { const val BASE = "https://api.kite.trade" }
}
