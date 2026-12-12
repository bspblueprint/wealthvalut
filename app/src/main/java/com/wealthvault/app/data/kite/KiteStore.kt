package com.wealthvault.app.data.kite

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

private val Context.kiteStore: DataStore<Preferences> by preferencesDataStore(name = "kite")

data class KiteState(
    val apiKey: String? = null,
    val hasSecret: Boolean = false,
    val userId: String? = null,
    val tokenAt: Long = 0,
    val lastSyncAt: Long = 0,
    val lastSyncSummary: String = "",
) {
    val configured: Boolean get() = !apiKey.isNullOrBlank() && hasSecret

    /** Kite access tokens expire at 6 AM IST the next day. */
    val tokenValid: Boolean
        get() {
            if (tokenAt == 0L) return false
            val ist = ZoneId.of("Asia/Kolkata")
            val issued = Instant.ofEpochMilli(tokenAt).atZone(ist)
            val sixAm = issued.toLocalDate().atTime(LocalTime.of(6, 0)).atZone(ist)
            val expiry = if (issued.isBefore(sixAm)) sixAm else sixAm.plusDays(1)
            return Instant.now().isBefore(expiry.toInstant())
        }
}

/** Kite credentials. The API secret and access token are encrypted with the Android Keystore. */
@Singleton
class KiteStore @Inject constructor(@ApplicationContext private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("api_key")
        val SECRET = stringPreferencesKey("api_secret_enc")
        val TOKEN = stringPreferencesKey("access_token_enc")
        val TOKEN_AT = longPreferencesKey("token_at")
        val USER = stringPreferencesKey("user_id")
        val LAST_SYNC = longPreferencesKey("last_sync")
        val LAST_SUMMARY = stringPreferencesKey("last_summary")
    }

    val state: Flow<KiteState> = context.kiteStore.data.map { p ->
        KiteState(p[Keys.API_KEY], p[Keys.SECRET] != null, p[Keys.USER], p[Keys.TOKEN_AT] ?: 0, p[Keys.LAST_SYNC] ?: 0, p[Keys.LAST_SUMMARY].orEmpty())
    }

    suspend fun current(): KiteState = state.first()

    suspend fun saveCredentials(apiKey: String, apiSecret: String) = context.kiteStore.edit {
        it[Keys.API_KEY] = apiKey.trim()
        it[Keys.SECRET] = KeystoreCipher.encrypt(apiSecret.trim())
        it.remove(Keys.TOKEN); it.remove(Keys.TOKEN_AT)
    }

    suspend fun apiSecret(): String? = KeystoreCipher.decrypt(context.kiteStore.data.first()[Keys.SECRET])
    suspend fun accessToken(): String? = KeystoreCipher.decrypt(context.kiteStore.data.first()[Keys.TOKEN])

    suspend fun saveToken(token: String, userId: String?) = context.kiteStore.edit {
        it[Keys.TOKEN] = KeystoreCipher.encrypt(token)
        it[Keys.TOKEN_AT] = System.currentTimeMillis()
        if (userId != null) it[Keys.USER] = userId
    }

    suspend fun clearToken() = context.kiteStore.edit { it.remove(Keys.TOKEN); it.remove(Keys.TOKEN_AT) }

    suspend fun recordSync(summary: String) = context.kiteStore.edit {
        it[Keys.LAST_SYNC] = System.currentTimeMillis()
        it[Keys.LAST_SUMMARY] = summary
    }

    suspend fun clearAll() = context.kiteStore.edit { it.clear() }
}
