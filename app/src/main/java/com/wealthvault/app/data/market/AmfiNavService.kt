package com.wealthvault.app.data.market

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class AmfiScheme(val code: String, val name: String, val nav: Double, val date: String, val isins: List<String> = emptyList())

/**
 * Mutual-fund NAVs from AMFI's official daily file (all schemes, one request, no API key).
 * The file is cached for 6 hours so searches and refreshes stay fast and offline-friendly.
 */
@Singleton
class AmfiNavService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
) {
    private val cacheFile get() = File(context.cacheDir, "amfi_nav_all.txt")
    private val mutex = Mutex()
    @Volatile private var memory: Map<String, AmfiScheme>? = null

    suspend fun schemes(forceRefresh: Boolean = false): Map<String, AmfiScheme> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val fresh = cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < CACHE_MS
            if (!forceRefresh && fresh) memory?.let { return@withContext it }
            val text = if (!forceRefresh && fresh) cacheFile.readText() else download().also { cacheFile.writeText(it) }
            parse(text).also { memory = it }
        }
    }

    suspend fun search(query: String, limit: Int = 30): List<AmfiScheme> {
        val terms = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (terms.isEmpty()) return emptyList()
        return schemes().values.asSequence()
            .filter { s -> val n = s.name.lowercase(); terms.all { n.contains(it) } || s.code == query.trim() }
            .sortedWith(compareByDescending<AmfiScheme> { it.name.contains("Direct", true) }.thenBy { it.name.length })
            .take(limit).toList()
    }

    /** ISIN → AMFI scheme code (growth and IDCW ISINs both map to the scheme). */
    suspend fun schemeCodesByIsin(): Map<String, String> =
        schemes().values.flatMap { s -> s.isins.map { it to s.code } }.toMap()

    private fun download(): String {
        var last: IOException? = null
        for (url in URLS) {
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.isSuccessful) return r.body?.string() ?: throw IOException("Empty AMFI response")
                    last = IOException("AMFI HTTP ${r.code}")
                }
            } catch (e: IOException) { last = e }
        }
        throw last ?: IOException("AMFI unavailable")
    }

    companion object {
        private const val CACHE_MS = 6 * 60 * 60 * 1000L
        private val URLS = listOf(
            "https://www.amfiindia.com/spages/NAVAll.txt",
            "https://portal.amfiindia.com/spages/NAVAll.txt",
        )

        /** Format: Scheme Code;ISIN Div Payout/Growth;ISIN Div Reinvestment;Scheme Name;Net Asset Value;Date */
        fun parse(text: String): Map<String, AmfiScheme> {
            val out = HashMap<String, AmfiScheme>(16_000)
            text.lineSequence().forEach { line ->
                val p = line.split(';')
                if (p.size >= 6 && p[0].trim().all(Char::isDigit) && p[0].isNotBlank()) {
                    val nav = p[4].trim().toDoubleOrNull() ?: return@forEach
                    val isins = listOf(p[1], p[2]).map { it.trim() }.filter { it.length == 12 }
                    out[p[0].trim()] = AmfiScheme(p[0].trim(), p[3].trim(), nav, p[5].trim(), isins)
                }
            }
            return out
        }
    }
}
