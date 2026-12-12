package com.wealthvault.app.backup

import android.content.Context
import android.net.Uri
import com.wealthvault.app.core.crypto.BackupCrypto
import com.wealthvault.app.data.db.AssetEntity
import com.wealthvault.app.data.db.ExpenseEntity
import com.wealthvault.app.data.db.ExpensePaymentEntity
import com.wealthvault.app.data.db.GoalEntity
import com.wealthvault.app.data.db.InsuranceEntity
import com.wealthvault.app.data.db.LiabilityEntity
import com.wealthvault.app.data.db.LoanEventEntity
import com.wealthvault.app.data.db.SnapshotEntity
import com.wealthvault.app.data.db.TransactionEntity
import com.wealthvault.app.data.db.TxnRuleEntity
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Everything needed to rebuild the app on a new phone. */
@Serializable
data class BackupPayload(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAt: Long,
    val assets: List<AssetEntity>,
    val liabilities: List<LiabilityEntity>,
    val insurance: List<InsuranceEntity>,
    val goals: List<GoalEntity>,
    val snapshots: List<SnapshotEntity>,
    val usdInr: Double,
    val gold24kPerGram: Double,
    val monthlyExpense: Double,
    val userName: String? = null,
    val expenses: List<ExpenseEntity> = emptyList(),
    val expensePayments: List<ExpensePaymentEntity> = emptyList(),
    val loanEvents: List<LoanEventEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val txnRules: List<TxnRuleEntity> = emptyList(),
    val remittances: List<com.wealthvault.app.data.db.RemittanceEntity> = emptyList(),
) {
    /** v2 expenses, v3 loan events, v4 income/spending, v5 watchlist (removed in v7), v6 remittances; older files still restore (new lists default to empty, unknown ones are skipped). */
    companion object { const val SCHEMA_VERSION = 7 }
}

/**
 * Offline backup: an AES-256 encrypted file the user saves wherever they like through the
 * system file picker (phone storage, a USB drive, or a cloud app of their choice).
 * Nothing leaves the phone unless the user moves the file.
 */
@Singleton
class LocalBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: FinanceRepository,
    private val settings: SettingsStore,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun suggestedFileName(): String = "wealthvault-backup-${LocalDate.now()}.wvb"

    /** Encrypts all data with [password] and writes it to [uri] (from ACTION_CREATE_DOCUMENT). */
    suspend fun export(uri: Uri, password: CharArray): Result<Int> = runCatching {
        val payload = repository.exportPayload()
        val bytes = withContext(Dispatchers.Default) {
            BackupCrypto.encrypt(json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8), password)
        }
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException("Couldn't open the chosen file")
        }
        settings.recordBackup(System.currentTimeMillis())
        payload.assets.size + payload.liabilities.size + payload.insurance.size + payload.goals.size + payload.expenses.size
    }

    /** Reads, decrypts and restores a backup file. Replaces everything currently on the phone. */
    suspend fun import(uri: Uri, password: CharArray): Result<BackupPayload> = runCatching {
        val bytes = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Couldn't open the chosen file")
        }
        val plain = withContext(Dispatchers.Default) { BackupCrypto.decrypt(bytes, password) }
        val payload = json.decodeFromString(BackupPayload.serializer(), plain.toString(Charsets.UTF_8))
        require(payload.schemaVersion <= BackupPayload.SCHEMA_VERSION) { "This backup was made by a newer version of the app. Please update first." }
        repository.restore(payload)
        payload
    }
}
