package com.wealthvault.app.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.PlannedTxn
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import com.wealthvault.app.domain.sms.SmsWindow
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

data class SmsSyncReport(val messages: Int, val updated: List<String>, val newTxns: Int, val billsPaid: Int) {
    val changed: Boolean get() = updated.isNotEmpty() || newTxns > 0 || billsPaid > 0
    val summary: String
        get() = buildList {
            if (updated.isNotEmpty()) add("Updated " + updated.joinToString(", "))
            if (newTxns > 0) add("$newTxns new transaction" + if (newTxns == 1) "" else "s")
            if (billsPaid > 0) add("$billsPaid bill" + (if (billsPaid == 1) "" else "s") + " marked paid")
        }.joinToString(" · ")
}

/**
 * Each time the app opens, reads only the SMS that arrived since the last run and updates EPF, NPS,
 * bank balances, the income / spending ledger and regular-bill payments. Nothing older than the SMS window
 * (Settings › SMS, default 3 months) is read, so the first run looks back that far. Older entries stay until you
 * choose to delete them ([deleteOlder]). SMS text is processed in memory and never stored.
 */
@Singleton
class SmsAutoSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
    /** Lazy: widgets read the same repository; only needed after a sync that changed something. */
    private val widgets: dagger.Lazy<com.wealthvault.app.widget.WidgetRenderer>,
) {
    private val mutex = Mutex()

    /** Redraws the widgets right away, so a bill paid by SMS drops off the widget even if the app closes next. */
    private suspend fun refreshWidgets() {
        try { widgets.get().updateAll() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
    }
    private var lastRunAt = 0L

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val _reports = MutableSharedFlow<SmsSyncReport>(extraBufferCapacity = 1)
    /** Emitted after a run that changed something. */
    val reports: SharedFlow<SmsSyncReport> = _reports

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Deletes the entries the app added from SMS that are older than the SMS window, when you choose to. Never
     * touches the phone's messages, entries you added yourself, statement rows or loans from friends.
     * Returns how many were deleted.
     */
    suspend fun deleteOlder(): Int {
        val months = settings.current().smsMonths
        val n = mutex.withLock { repo.deleteSmsTransactionsBefore(SmsWindow.startDay(months, LocalDate.now())) }
        if (n > 0) refreshWidgets()
        return n
    }

    data class WindowChange(val months: Int, val added: SmsSyncReport?) {
        val summary: String
            get() = buildList {
                add("Reading SMS from the last ${SmsWindow.label(months)}")
                if (added?.changed == true) add(added.summary)
            }.joinToString(" · ")
    }

    /**
     * Sets how many months of SMS are read. When the window grows, SMS from the extra months are read from the
     * phone; already-saved entries and ones you deleted one by one are skipped. Nothing is deleted here.
     */
    suspend fun setWindow(months: Int): WindowChange {
        val m = SmsWindow.clamp(months)
        val before = settings.current().smsMonths
        settings.setSmsMonths(m)
        val added = if (m > before && hasPermission()) rescan(m) else null
        return WindowChange(m, added)
    }

    /** [force] = user tapped "Sync now": ignores the auto-sync switch and the 30-second throttle. */
    suspend fun run(force: Boolean = false): SmsSyncReport? {
        if (!hasPermission()) return null
        val s = settings.current()
        if (!force && (!s.smsAutoSync || !s.onboardingComplete)) return null
        if (!force && System.currentTimeMillis() - lastRunAt < THROTTLE_MS) return null
        if (!mutex.tryLock()) return null
        _running.value = true
        try {
            lastRunAt = System.currentTimeMillis()
            val windowStart = SmsWindow.startMillis(s.smsMonths)
            val since = maxOf(if (s.lastSmsSyncAt > 0) s.lastSmsSyncAt else windowStart, windowStart)
            val messages = readInbox(since)
            if (messages.isEmpty()) return SmsSyncReport(0, emptyList(), 0, 0)
            val report = apply(messages)
            settings.recordSmsSync(messages.maxOf { it.at }, if (report.changed) report.summary else "")
            if (report.changed && !force) _reports.tryEmit(report)
            if (report.changed) refreshWidgets()
            return report
        } finally {
            _running.value = false
            mutex.unlock()
        }
    }

    /**
     * Reads SMS from the last [months] months again (never beyond the SMS window), e.g. after the window grew.
     * Already-saved and deleted entries are skipped; balances only move forward; bills aren't moved by old payments.
     */
    suspend fun rescan(months: Int): SmsSyncReport? {
        if (!hasPermission()) return null
        mutex.lock()
        _running.value = true
        try {
            val since = SmsWindow.startMillis(minOf(months, settings.current().smsMonths))
            val messages = readInbox(since)
            if (messages.isEmpty()) return SmsSyncReport(0, emptyList(), 0, 0)
            val report = apply(messages, rescan = true)
            if (report.changed) refreshWidgets()
            val s = settings.current()
            settings.recordSmsSync(maxOf(s.lastSmsSyncAt, messages.maxOf { it.at }), if (report.changed) report.summary else s.lastSmsSyncSummary)
            return report
        } finally {
            _running.value = false
            mutex.unlock()
        }
    }

    private suspend fun apply(messages: List<SmsMessage>, rescan: Boolean = false): SmsSyncReport {
        // payments older than this don't add or move bills when re-reading old SMS
        val billCutoff = java.time.LocalDate.now().minusDays(60)
        val deleted = settings.current().deletedFingerprints
        collectFamilyShares(messages)
        val assets = repo.assetsFlow.first()
        val expenses = repo.expensesFlow.first()
        val plan = SmsSyncPlanner.plan(
            // family shares are read separately (above)
            messages.filterNot { com.wealthvault.app.domain.family.FamilyShare.looksShared(it.body) }, assets, expenses, repo.txnRules(), settings.current().ignoredAccounts,
            ZoneId.systemDefault(), System.currentTimeMillis(),
            ownAccounts = settings.current().ownAccounts, transitCards = settings.current().transitCards,
        )
        // ---- what changed, and how to put it back
        val lines = ArrayList<ChangeLine>()
        val assetsBefore = ArrayList<com.wealthvault.app.domain.model.Asset>()
        val assetsCreated = ArrayList<Long>()
        val txnIds = ArrayList<Pair<Long, String?>>()
        val paymentIds = ArrayList<Long>()
        val billsBefore = LinkedHashMap<Long, com.wealthvault.app.domain.model.RecurringExpense>()
        val billsCreated = ArrayList<Long>()
        val recats = ArrayList<Pair<Long, com.wealthvault.app.domain.model.Cat>>()
        fun billBefore(id: Long) { if (id > 0 && id !in billsBefore && id !in billsCreated) expenses.firstOrNull { it.id == id }?.let { billsBefore[id] = it } }

        plan.assetUpserts.forEach { a ->
            if (a.id == 0L) assetsCreated += repo.save(a)
            else { assets.firstOrNull { it.id == a.id }?.let { assetsBefore += it }; repo.save(a) }
        }
        plan.updated.forEach { lines += ChangeLine(ChangeLine.Kind.BALANCE, it) }
        runCatching { repo.addBalancePoints(plan.balancePoints) }

        // bills added or moved by biller "paid" SMS; new ones carry a temporary negative id
        val ids = HashMap<Long, Long>()
        val txns = plan.txns.filter { it.txn.fingerprint == null || it.txn.fingerprint !in deleted }
        fun billsAllowed(p: PlannedTxn) = !rescan || !p.txn.date.isBefore(billCutoff)
        txns.forEach { p ->
            if (!billsAllowed(p)) return@forEach
            p.billUpsert?.let { e ->
                val real = ids[e.id] ?: e.id
                if (real <= 0) {
                    val id = repo.save(e.copy(id = 0))
                    ids[e.id] = id; billsCreated += id
                    lines += ChangeLine(ChangeLine.Kind.BILL, "New bill: ${e.name}")
                } else {
                    billBefore(real); repo.save(e.copy(id = real)); ids[e.id] = real
                }
            }
        }

        var newTxns = 0
        var billsPaid = 0
        // payments first seen in a UPI app's notification: the bank's SMS replaces them (it has the account)
        val notifs = repo.transactionsFlow.first().filter { it.source == com.wealthvault.app.domain.sms.NotificationTwins.SOURCE }.toMutableList()
        suspend fun replaceTwin(t: com.wealthvault.app.domain.model.Transaction, id: Long) {
            val at = com.wealthvault.app.domain.sms.NotificationTwins.timeOf(t) ?: return
            val twin = com.wealthvault.app.domain.sms.NotificationTwins.twin(t.direction, t.amount, at, notifs) ?: return
            notifs.remove(twin)
            // keep a category the notification already had (or you gave it)
            if (t.custom == null && (t.category == TxnCategory.OTHER || t.category == TxnCategory.OTHER_INCOME) && twin.cat != t.cat) repo.setCategories(listOf(id), twin.cat)
            repo.deleteTransaction(twin.id)
        }
        // rows from an uploaded bank statement: the statement has priority, so a new SMS for the same payment
        // isn't added again; the statement row only learns the SMS's time and payee
        val stmtRows = repo.transactionsFlow.first().filter { it.source == com.wealthvault.app.domain.statement.StatementImport.SOURCE_STATEMENT }.toMutableList()
        var matchedStatement = 0
        suspend fun statementHas(t: com.wealthvault.app.domain.model.Transaction): Boolean {
            val twin = com.wealthvault.app.domain.statement.StatementImport.statementTwin(t, stmtRows) ?: return false
            stmtRows.remove(twin)
            val merged = com.wealthvault.app.domain.statement.StatementImport.withSms(twin, t)
            if (merged != twin) repo.save(merged)
            matchedStatement++
            return true
        }
        txns.forEach { p ->
            if (statementHas(p.txn)) {
                // already in from the statement; bills are still ticked off below
            } else if (p.fromBiller) {
                // the bank's own debit SMS for this payment may have been saved by an earlier sync
                val same = repo.similarDebit(p.txn)
                if (same != null) {
                    if (same.custom == null && same.category == TxnCategory.OTHER) {
                        repo.setCategories(listOf(same.id), p.txn.cat)
                        recats += same.id to same.cat
                        lines += ChangeLine(ChangeLine.Kind.CATEGORY, "${Money.inr(same.amount)} ${same.merchant.ifBlank { "payment" }} → ${p.txn.cat.label}")
                    }
                } else {
                    val id = repo.importTransactionId(p.txn) ?: return@forEach
                    replaceTwin(p.txn, id)
                    newTxns++; txnIds += id to p.txn.fingerprint; lines += txnLine(p)
                }
            } else {
                val id = repo.importTransactionId(p.txn) ?: return@forEach
                replaceTwin(p.txn, id)
                newTxns++; txnIds += id to p.txn.fingerprint; lines += txnLine(p)
            }
            if (!billsAllowed(p) && p.billUpsert != null) return@forEach
            for (m in p.bills) {
                val id = ids[m.expense.id] ?: m.expense.id
                if (id <= 0) continue
                // one payment can cover several cycles in advance (e.g. 3 months of broadband)
                var paid = false
                ExpenseSchedule.dueDates(m.expense, m.dueDate, m.cycles).forEach { due ->
                    repo.addPaymentId(
                        ExpensePayment(
                            expenseId = id, dueDate = due, paidOn = p.txn.date, amount = p.txn.amount / m.cycles, source = "SMS",
                            note = p.txn.merchant + if (m.cycles > 1) " (${m.cycles} cycles in advance)" else "",
                        ),
                    )?.let { paymentIds += it; paid = true }
                }
                if (paid) {
                    billsPaid++
                    lines += ChangeLine(ChangeLine.Kind.BILL, "Paid: ${m.expense.name} (due ${Dates.dayMonth(m.dueDate)})" + if (m.cycles > 1) " × ${m.cycles}" else "")
                    break
                }
            }
        }
        // prepaid / DTH bills moved to the date their plan runs out
        plan.billUpdates.forEach { e ->
            if (e.id == 0L) {
                billsCreated += repo.save(e)
                lines += ChangeLine(ChangeLine.Kind.BILL, "New bill: ${e.name}, due ${Dates.dayMonth(e.anchorDate)}")
            } else {
                billBefore(e.id); repo.save(e)
                lines += ChangeLine(ChangeLine.Kind.BILL, "${e.name}: next due ${Dates.dayMonth(e.anchorDate)} · ${Money.inr(e.amount)}")
            }
        }

        if (matchedStatement > 0) lines += ChangeLine(ChangeLine.Kind.TXN, "$matchedStatement SMS matched your bank statement, not added again")
        if (newTxns > 0) repo.applyAccountFixes(settings.current().ownAccounts, settings.current().transitCards)
        if (lines.isNotEmpty()) {
            _lastChanges.value = SyncChangeSet(
                at = System.currentTimeMillis(), lines = lines, assetsBefore = assetsBefore, assetsCreated = assetsCreated,
                txns = txnIds, paymentIds = paymentIds, billsBefore = billsBefore.values.toList(), billsCreated = billsCreated, recategorized = recats,
            )
        }
        return SmsSyncReport(messages.size, plan.updated, newTxns, billsPaid)
    }

    /**
     * Bills shared by your family group: only from a member's number and with your group's check. They wait on
     * Home for you to review; nothing is added by itself.
     */
    private suspend fun collectFamilyShares(messages: List<SmsMessage>) {
        val st = settings.current()
        if (st.familyCode.isBlank() || st.familyMembers.isEmpty()) return
        val waiting = st.familyPending.map { it.body }.toSet()
        messages.forEach { m ->
            if (!com.wealthvault.app.domain.family.FamilyShare.looksShared(m.body)) return@forEach
            val hash = com.wealthvault.app.domain.family.FamilyShare.phoneHash(m.sender) ?: return@forEach
            val member = st.familyMembers.firstOrNull { it.numberHash == hash } ?: return@forEach
            val p = com.wealthvault.app.domain.family.FamilyShare.decode(m.body, st.familyCode) ?: return@forEach
            if (p.tag in st.familyHandled || m.body in waiting) return@forEach
            settings.addFamilyPending(com.wealthvault.app.domain.family.PendingShare(member.label, m.at, m.body))
        }
    }

    private fun txnLine(p: PlannedTxn): ChangeLine {
        val t = p.txn
        val sign = if (t.direction == com.wealthvault.app.domain.model.TxnDirection.IN) "+" else "−"
        return ChangeLine(ChangeLine.Kind.TXN, "$sign${Money.inr(t.amount)} · ${t.merchant.ifBlank { t.cat.label }} · ${t.cat.label}")
    }

    private val _lastChanges = MutableStateFlow<SyncChangeSet?>(null)
    /** What the last sync changed (for "What changed" and Undo); null before the first change this session. */
    val lastChanges: StateFlow<SyncChangeSet?> = _lastChanges

    /** Shows another change set (a statement import, notifications) in "What changed", with Undo. */
    fun publish(c: SyncChangeSet) { _lastChanges.value = c }

    /** Puts back everything the last sync changed. Undone SMS transactions are remembered so they aren't imported again. */
    suspend fun undoLast(): Boolean {
        val c = _lastChanges.value?.takeIf { it.canUndo } ?: return false
        mutex.lock()
        try {
            c.recategorized.forEach { (id, cat) -> repo.setCategories(listOf(id), cat) }
            c.paymentIds.forEach { repo.deletePayment(it) }
            c.txns.forEach { (id, fp) -> repo.deleteTransaction(id); fp?.let { settings.addDeletedFingerprint(it) } }
            c.billsCreated.forEach { repo.deleteExpense(it) }
            c.billsBefore.forEach { repo.save(it) }
            c.assetsCreated.forEach { repo.removeAssetQuietly(it) }
            c.assetsBefore.forEach { repo.save(it) }
            _lastChanges.value = c.copy(undone = true)
            return true
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun readInbox(since: Long): List<SmsMessage> = withContext(Dispatchers.IO) {
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?",
            arrayOf(since.toString()),
            "${Telephony.Sms.DATE} DESC",
        ) ?: return@withContext emptyList()
        val out = ArrayList<SmsMessage>()
        cursor.use { c ->
            val addr = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext() && out.size < MAX_MESSAGES) {
                val b = c.getString(body) ?: continue
                // cheap pre-filter: amounts, PRAN/UAN, balances, plan validity / recharge words (English and Tamil)
                if (!com.wealthvault.app.domain.sms.SmsPrefilter.relevant(b)) continue
                out += SmsMessage(c.getString(addr), b, c.getLong(date))
            }
        }
        out
    }

    private companion object {
        const val THROTTLE_MS = 30_000L
        const val MAX_MESSAGES = 8000
    }
}
