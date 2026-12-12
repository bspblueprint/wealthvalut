package com.wealthvault.app.data.statement

import android.content.Context
import android.net.Uri
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.sms.ChangeLine
import com.wealthvault.app.data.sms.SmsAutoSync
import com.wealthvault.app.data.sms.SyncChangeSet
import com.wealthvault.app.domain.calc.BalancePoint
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.statement.Statement
import com.wealthvault.app.domain.statement.StatementException
import com.wealthvault.app.domain.statement.StatementImport
import com.wealthvault.app.domain.statement.StatementParser
import com.wealthvault.app.domain.statement.StatementPlan
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bank statement import: the file is read on the phone, never kept or uploaded. Rows the bank's SMS
 * already added are skipped; the rest are added; the closing balance is set when it's newer.
 * The import shows up in "What changed" on Home and can be undone like an SMS sync.
 */
@Singleton
class StatementImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
    private val autoSync: SmsAutoSync,
) {
    suspend fun read(uri: Uri): Statement = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_BYTES) throw StatementException("The file is too big (over 10 MB). Download a shorter period.")
            }
            out.toByteArray()
        } ?: throw StatementException("Couldn't open the file.")
        StatementParser.parse(bytes)
    }

    suspend fun accounts(): List<Asset> = repo.assetsFlow.first().filter { it.type == AssetType.BANK_ACCOUNT }.sortedBy { it.name.lowercase() }

    suspend fun plan(s: Statement, account: Asset): StatementPlan {
        val st = settings.current()
        val own = st.ownAccounts + st.transitCards + accounts().mapNotNull { it.extra(X.ACCOUNT_LAST4) }
        val p = StatementImport.plan(s, account, repo.transactionsFlow.first(), repo.txnRules(), own, System.currentTimeMillis(), ZoneId.systemDefault())
        // rows you undid / deleted before stay out; so does a row whose exact key is already saved (same file again)
        val known = repo.transactionsFlow.first().mapNotNull { it.fingerprint }.toHashSet()
        return p.copy(newTxns = p.newTxns.filter { it.fingerprint !in st.deletedFingerprints && it.fingerprint !in known })
    }

    /** Imports and returns what changed (also shown on Home with Undo). */
    suspend fun import(s: Statement, account: Asset): SyncChangeSet {
        val p = plan(s, account)
        val lines = ArrayList<ChangeLine>()
        val ids = ArrayList<Pair<Long, String?>>()
        p.newTxns.forEach { t ->
            val id = repo.importTransactionId(t) ?: return@forEach
            ids += id to t.fingerprint
            lines += ChangeLine(
                ChangeLine.Kind.TXN,
                (if (t.direction == TxnDirection.IN) "+" else "−") + Money.inr(t.amount) + " · ${t.merchant.ifBlank { t.cat.label }} · ${Dates.dayMonth(t.date)}",
            )
        }
        val before = ArrayList<Asset>()
        p.balanceUpdate?.let { u ->
            before += account
            repo.save(u)
            lines += ChangeLine(ChangeLine.Kind.BALANCE, "${account.name} ${Money.inr(u.currentValue ?: 0.0)} (statement)")
            (u.extra(X.ACCOUNT_LAST4) ?: s.accountLast4)?.let { l4 -> runCatching { repo.addBalancePoints(listOf(BalancePoint(l4, u.updatedAt, u.currentValue ?: 0.0))) } }
        }
        // the account learns its number from the statement
        if (account.extra(X.ACCOUNT_LAST4) == null && s.accountLast4 != null) {
            val cur = p.balanceUpdate ?: account
            if (before.isEmpty()) before += account
            repo.save(cur.copy(extras = cur.extras + (X.ACCOUNT_LAST4 to s.accountLast4)))
        }
        if (ids.isNotEmpty()) {
            val st = settings.current()
            repo.applyAccountFixes(st.ownAccounts, st.transitCards)
        }
        // entries already here (from SMS / notifications) get the statement's reference, mode, balance, payee and account
        p.enriched.forEach { repo.save(it) }
        if (p.alreadyThere > 0) {
            lines += ChangeLine(
                ChangeLine.Kind.TXN,
                "${p.alreadyThere} row(s) already in the app, not added again" + if (p.enriched.isNotEmpty()) " · ${p.enriched.size} got the statement's details" else "",
            )
        }
        val c = SyncChangeSet(at = System.currentTimeMillis(), lines = lines, assetsBefore = before, txns = ids, title = "Statement import")
        if (lines.isNotEmpty()) autoSync.publish(c)
        return c
    }

    private companion object {
        const val MAX_BYTES = 10 * 1024 * 1024
    }
}
