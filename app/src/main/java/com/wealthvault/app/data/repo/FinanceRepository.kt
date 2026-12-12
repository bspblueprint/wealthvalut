package com.wealthvault.app.data.repo

import androidx.room.withTransaction
import com.wealthvault.app.backup.BackupPayload
import com.wealthvault.app.data.db.AppDatabase
import com.wealthvault.app.data.db.AssetEntity
import com.wealthvault.app.data.db.ExpenseEntity
import com.wealthvault.app.data.db.RemittanceEntity
import com.wealthvault.app.data.db.BalancePointEntity
import com.wealthvault.app.data.db.ExpensePaymentEntity
import com.wealthvault.app.data.db.GoalEntity
import com.wealthvault.app.data.db.InsuranceEntity
import com.wealthvault.app.data.db.LiabilityEntity
import com.wealthvault.app.data.db.LoanEventEntity
import com.wealthvault.app.data.db.SnapshotEntity
import com.wealthvault.app.data.db.TransactionEntity
import com.wealthvault.app.data.db.TxnRuleEntity
import com.wealthvault.app.data.market.Listing
import com.wealthvault.app.data.market.MarketData
import com.wealthvault.app.data.market.AmfiNavService
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.kite.KiteSyncPlan
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.NetWorthSnapshot
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.merchantKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for all financial data, stored only on this device.
 */
@Singleton
class FinanceRepository @Inject constructor(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val amfi: AmfiNavService,
    private val market: MarketData,
) {
    private val assets = db.assetDao()
    private val liabilities = db.liabilityDao()
    private val insurance = db.insuranceDao()
    private val goals = db.goalDao()
    private val snapshots = db.snapshotDao()
    private val expenses = db.expenseDao()
    private val loanEvents = db.loanEventDao()
    private val txns = db.transactionDao()
    private val remits = db.remittanceDao()
    private val balancePoints = db.balancePointDao()

    /** Balances seen in bank SMS in the last ~13 months. */
    val balancePointsFlow: Flow<List<com.wealthvault.app.domain.calc.BalancePoint>> =
        balancePoints.observeSince(System.currentTimeMillis() - 400L * 86_400_000).map { l -> l.map { it.toDomain() } }

    suspend fun addBalancePoints(list: List<com.wealthvault.app.domain.calc.BalancePoint>) {
        if (list.isEmpty()) return
        balancePoints.insertAll(list.map(BalancePointEntity::from))
        balancePoints.prune(System.currentTimeMillis() - 400L * 86_400_000)
    }

    // ---------------------------------------------------------------- remittances (LRS)
    val remittancesFlow: Flow<List<com.wealthvault.app.domain.calc.Remittance>> = remits.observeAll().map { l -> l.map { it.toDomain() } }
    suspend fun save(r: com.wealthvault.app.domain.calc.Remittance): Long = remits.upsert(RemittanceEntity.from(r))
    suspend fun deleteRemittance(id: Long) = remits.delete(id)

    // ------------------------------------------------------------------ reads

    val assetsFlow: Flow<List<Asset>> = assets.observeAll().map { list -> list.mapNotNull { it.toDomain() } }
    val liabilitiesFlow: Flow<List<Liability>> = liabilities.observeAll().map { list -> list.map { it.toDomain() } }
    val insuranceFlow: Flow<List<InsurancePolicy>> = insurance.observeAll().map { list -> list.map { it.toDomain() } }
    val goalsFlow: Flow<List<Goal>> = goals.observeAll().map { list -> list.map { it.toDomain() } }

    val loanEventsFlow: Flow<List<LoanEvent>> = loanEvents.observeAll().map { list -> list.mapNotNull { it.toDomain() } }
    fun loanEventsFor(liabilityId: Long): Flow<List<LoanEvent>> = loanEvents.observeFor(liabilityId).map { list -> list.mapNotNull { it.toDomain() } }

    val transactionsFlow: Flow<List<Transaction>> = txns.observeAll().map { list -> list.map { it.toDomain() } }

    val expensesFlow: Flow<List<RecurringExpense>> = expenses.observeAll().map { list -> list.map { it.toDomain() } }
    val expensePaymentsFlow: Flow<List<ExpensePayment>> = expenses.observePayments().map { list -> list.map { it.toDomain() } }

    fun snapshotsSince(from: LocalDate): Flow<List<NetWorthSnapshot>> =
        snapshots.observeSince(from.toEpochDay()).map { list -> list.map { it.toDomain() } }

    fun observeAsset(id: Long): Flow<Asset?> = assets.observe(id).map { it?.toDomain() }
    fun observeLiability(id: Long): Flow<Liability?> = liabilities.observe(id).map { it?.toDomain() }

    suspend fun asset(id: Long): Asset? = assets.get(id)?.toDomain()
    suspend fun liability(id: Long): Liability? = liabilities.get(id)?.toDomain()
    suspend fun policy(id: Long): InsurancePolicy? = insurance.get(id)?.toDomain()
    suspend fun goal(id: Long): Goal? = goals.get(id)?.toDomain()
    suspend fun expense(id: Long): RecurringExpense? = expenses.get(id)?.toDomain()

    // ------------------------------------------------------------------ writes

    suspend fun save(a: Asset): Long {
        // Adding an account back by hand lets auto-sync update it again.
        if (a.id == 0L && a.type == AssetType.BANK_ACCOUNT) a.extra(X.ACCOUNT_LAST4)?.let { settings.unignoreAccount(it) }
        return assets.upsert(AssetEntity.from(a))
    }
    suspend fun save(l: Liability): Long = liabilities.upsert(LiabilityEntity.from(l))
    suspend fun save(p: InsurancePolicy): Long = insurance.upsert(InsuranceEntity.from(p)).also { syncInsuranceBills() }
    suspend fun save(g: Goal): Long = goals.upsert(GoalEntity.from(g))

    suspend fun deleteAsset(id: Long) {
        // A deleted bank account isn't re-created by SMS auto-sync.
        assets.get(id)?.toDomain()?.let { a ->
            if (a.type == AssetType.BANK_ACCOUNT) a.extra(X.ACCOUNT_LAST4)?.let { settings.ignoreAccount(it) }
        }
        assets.delete(id)
    }
    /** Removes an account without blocking it from SMS sync (used by "Undo" of a sync). */
    suspend fun removeAssetQuietly(id: Long) = assets.delete(id)

    suspend fun deleteLiability(id: Long) {
        db.withTransaction { loanEvents.deleteFor(id); liabilities.delete(id) }
    }

    suspend fun save(e: LoanEvent): Long = loanEvents.upsert(LoanEventEntity.from(e))
    suspend fun deleteLoanEvent(id: Long) = loanEvents.delete(id)

    /** Imported history: updates the loan's settings and replaces its whole timeline in one go. */
    suspend fun replaceLoanHistory(l: Liability, events: List<LoanEvent>) = db.withTransaction {
        liabilities.upsert(LiabilityEntity.from(l))
        loanEvents.deleteFor(l.id)
        loanEvents.upsertAll(events.map { LoanEventEntity.from(it.copy(id = 0, liabilityId = l.id)) })
    }
    /** A new loan straight from a history file: the loan and its timeline together. Returns its id. */
    suspend fun createLoanWithHistory(l: Liability, events: List<LoanEvent>): Long = db.withTransaction {
        val id = liabilities.upsert(LiabilityEntity.from(l.copy(id = 0)))
        loanEvents.upsertAll(events.map { LoanEventEntity.from(it.copy(id = 0, liabilityId = id)) })
        id
    }
    suspend fun deletePolicy(id: Long) { insurance.delete(id); syncInsuranceBills() }

    /**
     * Adds digital gold bought by SIP on each SIP date since the last run, at [ratePerGram] (today's
     * 24K rate excl. GST). Returns what was bought, for a message.
     */
    suspend fun applyGoldSips(ratePerGram: Double, today: java.time.LocalDate = java.time.LocalDate.now()): List<Pair<String, com.wealthvault.app.domain.calc.GoldSip.Buy>> {
        val out = ArrayList<Pair<String, com.wealthvault.app.domain.calc.GoldSip.Buy>>()
        assets.getAll().mapNotNull { it.toDomain() }.filter { com.wealthvault.app.domain.calc.GoldSip.isDigitalGoldSip(it) }.forEach { a ->
            if (com.wealthvault.app.domain.calc.GoldSip.needsStart(a)) {
                save(com.wealthvault.app.domain.calc.GoldSip.markStart(a, today)); return@forEach
            }
            val due = com.wealthvault.app.domain.calc.GoldSip.due(a, today)
            if (due.isEmpty() || ratePerGram <= 0) return@forEach
            val (updated, buys) = com.wealthvault.app.domain.calc.GoldSip.apply(a, due, ratePerGram)
            save(updated.copy(updatedAt = System.currentTimeMillis()))
            buys.forEach { out += a.name to it }
        }
        return out
    }

    /** One regular bill per policy premium (see [com.wealthvault.app.domain.calc.InsuranceBills]). Safe to call any time. */
    suspend fun syncInsuranceBills() {
        val plan = com.wealthvault.app.domain.calc.InsuranceBills.plan(
            insurance.getAll().map { it.toDomain() }, expenses.getAll().map { it.toDomain() }, java.time.LocalDate.now(),
        )
        if (plan.isEmpty) return
        db.withTransaction {
            plan.deleteIds.forEach { id -> expenses.deletePaymentsFor(id); expenses.delete(id) }
            plan.upserts.forEach { e -> expenses.upsert(ExpenseEntity.from(e.copy(updatedAt = System.currentTimeMillis()))) }
        }
    }
    suspend fun deleteGoal(id: Long) { goals.delete(id) }

    suspend fun save(e: RecurringExpense): Long = expenses.upsert(ExpenseEntity.from(e))
    suspend fun deleteExpense(id: Long) {
        db.withTransaction { expenses.deletePaymentsFor(id); expenses.delete(id) }
    }

    /** Returns false if that cycle was already recorded as paid. */
    suspend fun addPayment(p: ExpensePayment): Boolean = expenses.insertPayment(ExpensePaymentEntity.from(p)) != -1L
    suspend fun deletePayment(id: Long) = expenses.deletePayment(id)
    /** Like [addPayment], returning the new payment id (null if that cycle was already paid). */
    suspend fun addPaymentId(p: ExpensePayment): Long? = expenses.insertPayment(ExpensePaymentEntity.from(p)).takeIf { it != -1L }

    // ------------------------------------------------------------------ income & spending

    suspend fun transaction(id: Long): Transaction? = txns.get(id)?.toDomain()
    suspend fun transactionsSince(from: LocalDate): List<Transaction> = txns.since(from.toEpochDay()).map { it.toDomain() }
    suspend fun save(t: Transaction): Long = txns.upsert(TransactionEntity.from(t))
    suspend fun deleteTransaction(id: Long) = txns.delete(id)

    /**
     * Removes entries the app added from SMS dated before [day]. Entries you added yourself, statement and
     * notification entries, and loans from friends (their balance is worked out from these) are kept.
     */
    suspend fun deleteSmsTransactionsBefore(day: java.time.LocalDate): Int = txns.deleteSourceBefore(
        Transaction.SOURCE_SMS, day.toEpochDay(),
        listOf(com.wealthvault.app.domain.model.TxnCategory.FRIEND_BORROW.name, com.wealthvault.app.domain.model.TxnCategory.FRIEND_REPAY.name),
    )

    /** Inserts an SMS transaction; false if that SMS was imported before. */
    suspend fun importTransaction(t: Transaction): Boolean = txns.insert(TransactionEntity.from(t)) != -1L
    /** Like [importTransaction], returning the new row id (null if it was imported before). */
    suspend fun importTransactionId(t: Transaction): Long? = txns.insert(TransactionEntity.from(t)).takeIf { it != -1L }

    /**
     * Recategorise the last ~13 months for your own accounts and metro cards: debit + same-amount credit
     * between them → Self Transfer; metro-card spends → Transport, top-ups → transfer. Your own edits stay.
     * Returns how many transactions changed.
     */
    suspend fun applyAccountFixes(ownAccounts: Set<String>, transitCards: Set<String>): Int {
        val own = ownAccounts + assets.getAll().mapNotNull { it.toDomain() }
            .filter { it.type == com.wealthvault.app.domain.model.AssetType.BANK_ACCOUNT }
            .mapNotNull { it.extra(com.wealthvault.app.domain.model.X.ACCOUNT_LAST4) }
        val recent = transactionsSince(java.time.LocalDate.now().minusDays(400))
        val fixes = com.wealthvault.app.domain.calc.OwnAccounts.fixes(recent, own, transitCards)
        fixes.forEach { (cat, ids) -> if (ids.isNotEmpty()) setCategories(ids, cat) }
        return fixes.values.sumOf { it.size }
    }

    /** An already-saved debit that looks like [t]: same amount and account, within a day. */
    suspend fun similarDebit(t: Transaction): Transaction? =
        txns.since(t.date.minusDays(1).toEpochDay()).map { it.toDomain() }.firstOrNull {
            it.direction == TxnDirection.OUT && kotlin.math.abs(it.amount - t.amount) < 0.01 &&
                kotlin.math.abs(it.date.toEpochDay() - t.date.toEpochDay()) <= 1 &&
                (it.accountLast4 == null || t.accountLast4 == null || it.accountLast4 == t.accountLast4)
        }

    suspend fun txnRules(): Map<String, com.wealthvault.app.domain.model.Cat> =
        txns.rules().mapNotNull { r -> com.wealthvault.app.domain.model.Cat.parse(r.category)?.let { r.merchantKey to it } }.toMap()

    /**
     * Marks [t] as money moved between your own accounts, plus the matching entry on the other account
     * (opposite direction, same amount, within 3 days). Returns that other entry, if one was found.
     */
    suspend fun markOwnTransfer(t: Transaction): Transaction? {
        save(t.withCat(com.wealthvault.app.domain.model.Cat(TxnCategory.SELF_TRANSFER)))
        val near = transactionsSince(t.date.minusDays(3)).filter { !it.date.isAfter(t.date.plusDays(3)) }
        val other = com.wealthvault.app.domain.calc.Insights.counterpart(t, near) ?: return null
        if (other.category != TxnCategory.SELF_TRANSFER) setCategories(listOf(other.id), TxnCategory.SELF_TRANSFER)
        return other
    }

    suspend fun setCategories(ids: Collection<Long>, category: TxnCategory) = setCategories(ids, com.wealthvault.app.domain.model.Cat(category))

    suspend fun setCategories(ids: Collection<Long>, category: com.wealthvault.app.domain.model.Cat) {
        if (ids.isNotEmpty()) txns.setCategory(ids.toList(), category.key)
    }

    /**
     * Changes one transaction's category. With [applyToPayee], also remembers the payee so future SMS
     * land in the same category, and moves this payee's other SMS transactions in the same direction.
     * Returns how many other transactions were moved.
     */
    suspend fun recategorize(t: Transaction, category: com.wealthvault.app.domain.model.Cat, applyToPayee: Boolean): Int {
        save(t.withCat(category))
        val key = merchantKey(t.merchant)
        if (!applyToPayee || key.isEmpty()) return 0
        txns.upsertRule(TxnRuleEntity(key, category.key))
        val others = txns.getAll().filter {
            it.id != t.id && it.source == Transaction.SOURCE_SMS && it.direction == t.direction.name && merchantKey(it.merchant) == key
        }.map { it.id }
        setCategories(others, category)
        return others.size
    }

    /** Applies a Kite holdings sync atomically. */
    suspend fun applyKitePlan(plan: KiteSyncPlan) {
        db.withTransaction {
            plan.upserts.forEach { assets.upsert(AssetEntity.from(it)) }
            plan.deleteIds.forEach { assets.delete(it) }
        }
    }

    /** Called by the dashboard whenever totals are recomputed. One row per day. */
    suspend fun recordSnapshot(totalAssets: Double, totalLiabilities: Double, day: LocalDate = LocalDate.now()) {
        snapshots.upsert(SnapshotEntity(day.toEpochDay(), totalAssets, totalLiabilities))
    }

    /** Pulls latest NAVs from AMFI for every fund that has a scheme code. Returns funds updated. */
    suspend fun refreshMutualFundNavs(): Int {
        val funds = assets.getAll().mapNotNull { it.toDomain() }
            .filter { it.type == AssetType.MUTUAL_FUND && it.extra(X.SCHEME_CODE) != null }
        if (funds.isEmpty()) return 0
        val navs = amfi.schemes(forceRefresh = true)
        var updated = 0
        funds.forEach { f ->
            val s = navs[f.extra(X.SCHEME_CODE)] ?: return@forEach
            // a new NAV date: yesterday's NAV becomes the previous close (for the day's change)
            val prev = if (f.extra(X.NAV_DATE) != s.date && f.currentPrice != null) mapOf(X.PREV_CLOSE to f.currentPrice.toString()) else emptyMap()
            assets.upsert(AssetEntity.from(f.copy(currentPrice = s.nav, extras = f.extras + prev + (X.NAV_DATE to s.date), updatedAt = System.currentTimeMillis())))
            updated++
        }
        return updated
    }

    // ------------------------------------------------------------------ NSE prices

    /**
     * Market-priced holdings: Indian stocks / ETFs (and SGBs, gold ETFs, bonds) with a symbol.
     * Holdings bought on BSE are included too: most are listed on both exchanges under the same
     * symbol, so they're priced from NSE, falling back to your BSE source (if set) when NSE
     * doesn't know the symbol, e.g. a BSE-only scrip code.
     */
    private fun Asset.nseSymbol(): String? {
        if (type !in setOf(AssetType.INDIAN_STOCK, AssetType.SGB, AssetType.GOLD_ETF, AssetType.BOND)) return null
        val ex = extra(X.EXCHANGE)
        if (ex != null && !ex.equals("NSE", true) && !ex.equals("BSE", true)) return null
        return extra(X.SYMBOL)?.trim()?.uppercase()?.removeSuffix("-EQ")?.takeIf { it.isNotEmpty() }
    }

    private fun Asset.boughtOnBse() = extra(X.EXCHANGE).equals("BSE", true)

    /** Updates the current price of every NSE-listed holding. Returns (updated, failed symbols). */
    suspend fun refreshNsePrices(maxAgeMs: Long = MarketData.CACHE_MS): Pair<Int, List<String>> {
        val held = assets.getAll().mapNotNull { it.toDomain() }.filter { it.nseSymbol() != null && (it.quantity ?: 0.0) > 0 }
        if (held.isEmpty()) return 0 to emptyList()
        // numeric BSE scrip codes can only be priced on BSE; everything else tries NSE first
        fun listing(a: Asset): Listing {
            val sym = a.nseSymbol()!!
            return if (a.boughtOnBse() && sym.all { it.isDigit() }) Listing(sym, "BSE") else Listing(sym)
        }
        val quotes = HashMap(market.quotes(held.map { listing(it) }, maxAgeMs))
        if (market.bseConfigured()) {
            val retry = held.filter { it.boughtOnBse() && quotes[listing(it).key]?.isFailure == true }.map { Listing(it.nseSymbol()!!, "BSE") }
            if (retry.isNotEmpty()) market.quotes(retry, maxAgeMs).forEach { (k, r) -> if (r.isSuccess) quotes[k.replaceFirst("BSE:", "NSE:")] = r }
        }
        var updated = 0
        val now = System.currentTimeMillis()
        held.forEach { a ->
            val q = quotes[listing(a).key]?.getOrNull() ?: return@forEach
            if (q.lastPrice == a.currentPrice && q.prevClose?.toString() == a.extra(X.PREV_CLOSE)) return@forEach
            val prev = q.prevClose?.let { mapOf(X.PREV_CLOSE to it.toString()) } ?: emptyMap()
            assets.upsert(AssetEntity.from(a.copy(currentPrice = q.lastPrice, extras = a.extras + prev + (X.PRICE_AT to (q.asOf ?: "NSE")), updatedAt = now)))
            updated++
        }
        return updated to quotes.filterValues { it.isFailure }.keys.map { it.substringAfter(':') }
    }

    /** NSE symbols you hold, with quantities. */
    val heldNseFlow: Flow<Map<String, Double>> = assetsFlow.map { list ->
        list.mapNotNull { a -> a.nseSymbol()?.let { it to (a.quantity ?: 0.0) } }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    }

    suspend fun searchSymbols(query: String) = market.search(query)
    fun indexNames() = market.indexNames()
    suspend fun bseConfigured() = market.bseConfigured()
    suspend fun quote(l: Listing) = market.quote(l)
    suspend fun gold(maxAgeMs: Long = MarketData.CACHE_MS) = market.gold(maxAgeMs)
    suspend fun index(name: String, maxAgeMs: Long = MarketData.CACHE_MS) = market.index(name, maxAgeMs)

    // ------------------------------------------------------------------ backup / restore

    suspend fun exportPayload(): BackupPayload {
        val s = settings.current()
        return BackupPayload(
            exportedAt = System.currentTimeMillis(),
            userName = s.userName,
            expenses = expenses.getAll(),
            expensePayments = expenses.getPayments(),
            loanEvents = loanEvents.getAll(),
            transactions = txns.getAll(),
            txnRules = txns.rules(),
            remittances = remits.getAll(),
            assets = assets.getAll(),
            liabilities = liabilities.getAll(),
            insurance = insurance.getAll(),
            goals = goals.getAll(),
            snapshots = snapshots.getAll(),
            usdInr = s.usdInr,
            gold24kPerGram = s.gold24kPerGram,
            monthlyExpense = s.monthlyExpense,
        )
    }

    suspend fun restore(p: BackupPayload) {
        db.withTransaction {
            assets.clear(); liabilities.clear(); insurance.clear(); goals.clear(); snapshots.clear()
            expenses.clearPayments(); expenses.clear(); loanEvents.clear(); txns.clear(); txns.clearRules(); remits.clear(); balancePoints.clear()
            assets.upsertAll(p.assets)
            liabilities.upsertAll(p.liabilities)
            insurance.upsertAll(p.insurance)
            goals.upsertAll(p.goals)
            snapshots.upsertAll(p.snapshots)
            expenses.upsertAll(p.expenses)
            expenses.upsertPayments(p.expensePayments)
            loanEvents.upsertAll(p.loanEvents)
            txns.upsertAll(p.transactions)
            txns.upsertRules(p.txnRules)
            remits.upsertAll(p.remittances)
        }
        settings.setRates(p.usdInr, p.gold24kPerGram)
        settings.setMonthlyExpense(p.monthlyExpense)
        if (p.userName != null) settings.setUserName(p.userName)
    }

    suspend fun wipeLocalData() {
        db.withTransaction {
            assets.clear(); liabilities.clear(); insurance.clear(); goals.clear(); snapshots.clear()
            expenses.clearPayments(); expenses.clear(); loanEvents.clear(); txns.clear(); txns.clearRules(); remits.clear(); balancePoints.clear()
        }
    }
}

const val MAX_PER_GROUP = 250
