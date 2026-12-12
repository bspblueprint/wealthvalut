package com.wealthvault.app.data.invest

import android.content.Context
import com.wealthvault.app.domain.invest.InvestData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trial Invest tab: watchlist, price alerts, quiz answers and saved daily prices, in one JSON file
 * in the app's private storage (invest.json). Kept apart from the main database so the trial can be
 * removed without a database change.
 */
@Singleton
class InvestStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file get() = File(context.filesDir, FILE)
    private val lock = Mutex()
    private val state = MutableStateFlow<InvestData?>(null)

    /** Null until first loaded. */
    val data: StateFlow<InvestData?> = state

    suspend fun current(): InvestData = lock.withLock { loadLocked() }

    suspend fun update(change: (InvestData) -> InvestData): InvestData = lock.withLock {
        val next = change(loadLocked())
        withContext(Dispatchers.IO) {
            val tmp = File(context.filesDir, "$FILE.tmp")
            tmp.writeText(json.encodeToString(InvestData.serializer(), next))
            if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
        }
        state.value = next
        next
    }

    private suspend fun loadLocked(): InvestData {
        state.value?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching { if (file.exists()) json.decodeFromString(InvestData.serializer(), file.readText()) else null }.getOrNull()
        } ?: InvestData()
        state.value = loaded
        return loaded
    }

    private companion object { const val FILE = "invest.json" }
}
