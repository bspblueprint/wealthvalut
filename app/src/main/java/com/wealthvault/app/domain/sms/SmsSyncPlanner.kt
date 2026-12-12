package com.wealthvault.app.domain.sms

import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.OwnAccounts
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** One inbox message. Held in memory only while syncing. */
data class SmsMessage(val sender: String?, val body: String, val at: Long)

/**
 * A transaction to import, plus the regular bills it could be paying (best first).
 * [billUpsert]: a bill to save first: new (negative temporary id) or updated (new cycle date / amount).
 * [fromBiller]: built from a biller "paid" SMS alone; the bank's own debit SMS may already be saved.
 */
data class PlannedTxn(
    val txn: Transaction,
    val bills: List<ExpenseSchedule.Match>,
    val billUpsert: RecurringExpense? = null,
    val fromBiller: Boolean = false,
)

data class SmsSyncPlan(
    val assetUpserts: List<Asset>,
    /** Short labels of what changed, e.g. "EPF ₹9.87 L". */
    val updated: List<String>,
    val txns: List<PlannedTxn>,
    val newestAt: Long,
    /** Bills moved to the date their plan runs out ("plan expires on …" SMS). Saved after [txns]' bills. */
    val billUpdates: List<RecurringExpense> = emptyList(),
    /** Every bank balance seen (for the balance check), not just the newest per account. */
    val balancePoints: List<com.wealthvault.app.domain.calc.BalancePoint> = emptyList(),
)

/**
 * Decides what new SMS change: EPF / NPS / bank balances and new transactions. Pure logic, so it
 * is unit-tested; the app layer only reads the inbox and writes the result.
 *
 * A balance is applied only when its SMS is newer than the entry's last update, so an SMS never
 * overwrites a value the user typed in later.
 */
object SmsSyncPlanner {

    fun plan(
        messages: List<SmsMessage>,
        assets: List<Asset>,
        expenses: List<RecurringExpense>,
        rules: Map<String, com.wealthvault.app.domain.model.Cat>,
        ignoredAccounts: Set<String>,
        zone: ZoneId,
        now: Long,
        /** Your own accounts (last 4); bank accounts the app tracks are added automatically. */
        ownAccounts: Set<String> = emptySet(),
        /** Metro / transit prepaid cards (last 4). */
        transitCards: Set<String> = emptySet(),
    ): SmsSyncPlan {
        val own = ownAccounts + transitCards +
            assets.filter { it.type == AssetType.BANK_ACCOUNT }.mapNotNull { it.extra(X.ACCOUNT_LAST4) } - ignoredAccounts
        val newestFirst = messages.sortedByDescending { it.at }
        val upserts = LinkedHashMap<Long, Asset>()   // existing ids
        val creates = ArrayList<Asset>()
        val updated = ArrayList<String>()

        // ---- EPF (newest EPFO message)
        newestFirst.firstNotNullOfOrNull { m -> EpfoSmsParser.parse(m.body)?.let { it to m.at } }?.let { (epf, at) ->
            val all = assets.filter { it.type == AssetType.EPF }
            val target = all.firstOrNull { epf.uanLast4 != null && it.extra(X.UAN)?.endsWith(epf.uanLast4) == true }
                ?: all.singleOrNull()
            val uan = epf.uanLast4?.let { mapOf(X.UAN to "XXXXXXXX$it") } ?: emptyMap()
            when {
                target != null && at > target.updatedAt -> {
                    upserts[target.id] = target.copy(
                        currentValue = epf.balance, updatedAt = now,
                        extras = if (target.extra(X.UAN) == null) target.extras + uan else target.extras,
                    )
                    updated += "EPF ${Money.compact(epf.balance)}"
                }
                all.isEmpty() -> {
                    creates += Asset(type = AssetType.EPF, name = "EPF", currentValue = epf.balance, interestRate = 8.25, extras = uan, updatedAt = now)
                    updated += "EPF ${Money.compact(epf.balance)}"
                }
            }
        }

        // ---- NPS (newest NPS message)
        newestFirst.firstNotNullOfOrNull { m -> NpsSmsParser.parse(m.body)?.let { it to m.at } }?.let { (nps, at) ->
            val all = assets.filter { it.type == AssetType.NPS }
            fun apply(value: Double?, tier2: Boolean, paid: Double?) {
                val group = all.filter { (it.extra(X.TIER) == "Tier II") == tier2 }
                val target = group.firstOrNull { nps.pranLast4 != null && it.extra(X.PRAN)?.endsWith(nps.pranLast4) == true }
                    ?: group.singleOrNull()
                val label = if (tier2) "NPS Tier II" else "NPS Tier I"
                val pran = nps.pranLast4?.let { mapOf(X.PRAN to "XXXXXXXX$it") } ?: emptyMap()
                if (target != null) {
                    if (at <= target.updatedAt) return
                    val q = target.quantity
                    var next = target.copy(updatedAt = now, extras = if (target.extra(X.PRAN) == null) target.extras + pran else target.extras)
                    if (value != null) next = if (q != null && q > 0) next.copy(currentPrice = value / q, currentValue = value) else next.copy(currentValue = value)
                    // a contribution adds to what you've put in, when you track that
                    val inv = target.investedAmount
                    if (paid != null && inv != null) next = next.copy(investedAmount = inv + paid)
                    upserts[target.id] = next
                    updated += buildString {
                        append(label)
                        if (value != null) append(" ").append(Money.compact(value))
                        if (paid != null) append(" (+").append(Money.compact(paid)).append(" contribution)")
                    }
                } else if (group.isEmpty() && value != null && value > 0) {
                    creates += Asset(
                        type = AssetType.NPS, name = label, currentValue = value, updatedAt = now,
                        extras = pran + (X.TIER to if (tier2) "Tier II" else "Tier I"),
                    )
                    updated += "$label ${Money.compact(value)}"
                }
            }
            for (tier2 in listOf(false, true)) {
                val value = if (tier2) nps.tier2 else nps.tier1
                val paid = nps.contribution?.takeIf { nps.contributionTier2 == tier2 }
                if (value != null || paid != null) apply(value, tier2, paid)
            }
        }

        // ---- Bank balances (newest per account)
        val latest = LinkedHashMap<String, Pair<BankBalanceSms, Long>>()
        val points = ArrayList<com.wealthvault.app.domain.calc.BalancePoint>()
        newestFirst.forEach { m ->
            val b = BankSmsParser.parse(m.body, m.sender) ?: return@forEach
            latest.putIfAbsent(b.key, b to m.at)
            b.accountLast4?.takeIf { it !in ignoredAccounts }?.let { points += com.wealthvault.app.domain.calc.BalancePoint(it, m.at, b.balance) }
        }
        val banks = assets.filter { it.type == AssetType.BANK_ACCOUNT }
        val used = HashSet<Long>()
        val unmatched = ArrayList<Pair<BankBalanceSms, Long>>()
        latest.values.forEach { (b, at) ->
            val t = banks.firstOrNull { it.id !in used && BankBalanceSms.sameAccount(it.extra(X.ACCOUNT_LAST4), b.accountLast4) }
            if (t != null) { used += t.id; applyBank(t, b, at, now, upserts, updated) } else unmatched += b to at
        }
        unmatched.forEach { (b, at) ->
            val word = b.bank?.substringBefore(' ')
            val t = banks.firstOrNull { it.id !in used && it.extra(X.ACCOUNT_LAST4) == null && word != null && it.institution.contains(word, true) }
            when {
                t != null -> { used += t.id; applyBank(t, b, at, now, upserts, updated) }
                b.accountLast4 != null && b.bank != null && b.accountLast4 !in ignoredAccounts -> {
                    creates += Asset(
                        type = AssetType.BANK_ACCOUNT,
                        name = when {
                            b.label != null -> "${b.label}${b.accountLast4?.let { " ••$it" } ?: ""}"
                            b.prepaidCard -> "${b.bank} prepaid card ••${b.accountLast4}"
                            else -> "${b.bank} ••${b.accountLast4}"
                        },
                        institution = b.bank, currentValue = b.balance, interestRate = if (b.prepaidCard || b.label != null) 0.0 else 3.0, updatedAt = now,
                        // meal / metro cards: not for emergencies
                        extras = mapOf(X.ACCOUNT_LAST4 to b.accountLast4, X.SOURCE to "SMS") +
                            (if (b.prepaidCard || b.label != null) mapOf(X.RESTRICTED to "1") else emptyMap()),
                    )
                    updated += "${b.bank} ••${b.accountLast4} ${Money.compact(b.balance)}"
                }
            }
        }

        // ---- Transactions
        val billPays = messages.sortedBy { it.at }.mapNotNull { m -> BillPaySmsParser.parse(m.body)?.let { m to it } }
        val billPayMsgs = billPays.map { it.first }.toSet()
        // the other own account an SMS names ("…and a/c ending XXX668 credited"), by fingerprint
        val counterparts = HashMap<String, String>()
        val txns = messages.sortedBy { it.at }.mapNotNull { m ->
            if (m in billPayMsgs) return@mapNotNull null
            if (EpfoSmsParser.parse(m.body) != null || NpsSmsParser.parse(m.body) != null) return@mapNotNull null
            val date = Instant.ofEpochMilli(m.at).atZone(zone).toLocalDate()
            val p = TxnSmsParser.parse(m.body, m.sender, date) ?: return@mapNotNull null
            // meal card: spends are food, loads are part of your pay
            val meal = MealCard.brand(m.body)
            // between your own accounts → transfer; on a metro card → Transport / transfer
            val transit = OwnAccounts.transitCategory(p.accountLast4, p.direction, transitCards)
            val selfTransfer = transit == null && OwnAccounts.isTransfer(p.accountLast4, m.body, own)
            val bills = if (p.direction == TxnDirection.OUT && transit == null && !selfTransfer && meal == null) ExpenseSchedule.matches(p.asDebit(), expenses) else emptyList()
            val cat = p.merchant?.let { rules[com.wealthvault.app.domain.model.merchantKey(it)] }
                ?: com.wealthvault.app.domain.model.Cat(
                    (if (meal != null) (if (p.direction == TxnDirection.OUT) TxnCategory.FOOD else TxnCategory.OTHER_INCOME) else null)
                        ?: transit ?: (if (selfTransfer) TxnCategory.SELF_TRANSFER else null)
                        ?: bills.firstOrNull()?.let { TxnCategorizer.fromBill(it.expense.category) }
                        ?: TxnCategorizer.categorize(p.direction, p.text, p.merchant),
                )
            val category = cat.base
            if (selfTransfer) OwnAccounts.counterpart(p.accountLast4, m.body, own)?.let { counterparts[fingerprint(m.at, p.amount, p.direction, p.accountLast4)] = it }
            PlannedTxn(
                Transaction(
                    date = date, amount = p.amount, direction = p.direction, category = category, custom = cat.custom,
                    merchant = (p.merchant ?: if (transit == TxnCategory.TRANSPORT) "Metro card" else null).orEmpty().take(40),
                    accountLast4 = p.accountLast4, bank = meal ?: p.bank,
                    source = Transaction.SOURCE_SMS, fingerprint = fingerprint(m.at, p.amount, p.direction, p.accountLast4), createdAt = now,
                    details = com.wealthvault.app.domain.model.TxnDetails.forSms(m.body, m.sender, m.at, zone),
                ),
                bills,
            )
        }

        val working = expenses.toMutableList()
        val all = billPayments(billPays, txns, working, rules, zone, now, updated)

        // ---- Balances moved by transactions whose SMS had no balance (e.g. IDFC's "debited … and a/c XXX668 credited")
        runningBalances(banks, points, all, counterparts, ignoredAccounts, now, upserts, updated)

        // ---- Prepaid / DTH plan expiry (newest message per bill wins)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val seen = HashSet<Long>()
        val billUpdates = ArrayList<RecurringExpense>()
        val created = HashSet<String>()
        newestFirst.forEach { m ->
            val x = PlanExpirySmsParser.parse(m.body, m.sender, today) ?: return@forEach
            val bill = PlanExpirySmsParser.billFor(x, working)
            if (bill == null) {
                // a recharge for a number not tracked yet: add it (once, from the newest SMS)
                val key = x.operator + "|" + x.numberLast4
                if (!created.add(key)) return@forEach
                val n = PlanExpirySmsParser.newBill(x, today) ?: return@forEach
                billUpdates += n
                updated += "${n.name} added, due ${com.wealthvault.app.core.format.Dates.short(x.date)}"
                return@forEach
            }
            if (!seen.add(bill.id)) return@forEach
            val u = PlanExpirySmsParser.apply(bill, x, today) ?: return@forEach
            billUpdates += u
            updated += "${bill.name}${if (bill.person != "Self") " (${bill.person})" else ""} due ${com.wealthvault.app.core.format.Dates.short(u.anchorDate)}" +
                (if (u.amount != bill.amount) " · ₹${u.amount.toLong()}" else "") +
                (if (u.stepDays != bill.stepDays) " · every ${u.stepDays} days" else "")
        }
        return SmsSyncPlan(upserts.values.toList() + creates, updated, all, messages.maxOfOrNull { it.at } ?: 0L, billUpdates, points.sortedBy { it.at })
    }

    /**
     * Biller "paid" SMS (NPCI / Bharat Connect): merged into the bank's debit SMS for the same payment
     * when both arrived, and tied to a regular bill: the matching bill is marked paid; a known bill whose
     * dates were off is moved to this cycle; otherwise a new bill is added (next due = one cycle later).
     */
    private fun billPayments(
        pays: List<Pair<SmsMessage, BillPaySms>>,
        bankTxns: List<PlannedTxn>,
        working: MutableList<RecurringExpense>,
        rules: Map<String, com.wealthvault.app.domain.model.Cat>,
        zone: ZoneId,
        now: Long,
        updated: MutableList<String>,
    ): List<PlannedTxn> {
        val out = bankTxns.toMutableList()
        val merged = HashSet<Int>()
        var tempId = -1L
        pays.forEach { (m, b) ->
            val date = Instant.ofEpochMilli(m.at).atZone(zone).toLocalDate()
            val guess = BillPaySmsParser.category(b)
            val digits = m.body.filter(Char::isDigit)
            val debit = DebitSms(b.amount, b.short, b.accountLast4, b.bank, date, m.body)
            val found = ExpenseSchedule.matches(debit, working).sortedBy { if (guess != null && it.expense.category == guess) 0 else 1 }
            fun variable(e: RecurringExpense) = e.category in BillPaySmsParser.VARIABLE && abs(e.amount - b.amount) > 0.5

            var upsert: RecurringExpense? = null
            val bills: List<ExpenseSchedule.Match> = if (found.isNotEmpty()) {
                val top = found.first().expense
                if (variable(top)) {
                    upsert = top.copy(amount = b.amount)
                    listOf(found.first().copy(expense = upsert)) + found.drop(1)
                } else found
            } else {
                val known = working.firstOrNull { e ->
                    e.active && (e.accountLast4 == null || b.accountLast4 == null || e.accountLast4 == b.accountLast4) && (
                        (e.referenceDigits != null && digits.contains(e.referenceDigits!!)) ||
                            (guess != null && e.category == guess && e.keywords.any { it.isNotBlank() && m.body.contains(it, ignoreCase = true) })
                        )
                }
                upsert = known?.copy(anchorDate = date, createdOn = date, amount = if (variable(known)) b.amount else known.amount)
                    ?: RecurringExpense(
                        id = tempId--,
                        name = "${guess?.label ?: "Bill"} · ${b.short}",
                        category = guess ?: ExpenseCategory.OTHER,
                        amount = b.amount,
                        frequency = guess?.defaultFrequency ?: ExpenseFrequency.MONTHLY,
                        anchorDate = date,
                        keywords = listOf(b.short),
                        reference = b.refLast4,
                        createdOn = date,
                        notes = "Added from a bill payment SMS",
                    ).also { updated += "New bill: ${it.name}" }
                listOf(ExpenseSchedule.Match(upsert!!, date, true))
            }
            upsert?.let { u -> working.removeAll { it.id == u.id }; working += u }

            val billCat = bills.firstOrNull()?.expense?.category
            val cat = rules[com.wealthvault.app.domain.model.merchantKey(b.short)]
                ?: com.wealthvault.app.domain.model.Cat(billCat?.let { TxnCategorizer.fromBill(it) } ?: TxnCategory.BILLS)
            // the bank's own debit SMS for this payment: same amount and account, within a day
            val i = out.indices.firstOrNull { j ->
                val t = out[j].txn
                j !in merged && t.direction == TxnDirection.OUT && abs(t.amount - b.amount) < 0.01 &&
                    abs(ChronoUnit.DAYS.between(t.date, date)) <= 1 &&
                    (t.accountLast4 == null || b.accountLast4 == null || t.accountLast4 == b.accountLast4)
            }
            if (i != null) {
                merged += i
                val t = out[i].txn
                out[i] = out[i].copy(
                    txn = t.copy(
                        merchant = b.short.take(40), category = cat.base, custom = cat.custom, accountLast4 = t.accountLast4 ?: b.accountLast4,
                        details = com.wealthvault.app.domain.model.TxnDetails.merge(t.details, com.wealthvault.app.domain.model.TxnDetails.forSms(m.body, m.sender, m.at, zone)),
                    ),
                    bills = bills, billUpsert = upsert,
                )
            } else {
                out += PlannedTxn(
                    Transaction(
                        date = date, amount = b.amount, direction = TxnDirection.OUT, category = cat.base, custom = cat.custom,
                        merchant = b.short.take(40), accountLast4 = b.accountLast4, bank = b.bank,
                        source = Transaction.SOURCE_SMS, fingerprint = fingerprint(m.at, b.amount, TxnDirection.OUT, b.accountLast4), createdAt = now,
                        details = com.wealthvault.app.domain.model.TxnDetails.forSms(m.body, m.sender, m.at, zone),
                    ),
                    bills, upsert, fromBiller = true,
                )
            }
        }
        return out.sortedBy { it.txn.date }
    }

    fun fingerprint(at: Long, amount: Double, direction: TxnDirection, last4: String?) =
        "$at|${"%.2f".format(java.util.Locale.ROOT, amount)}|${direction.name}|${last4.orEmpty()}"

    /**
     * Replays, per tracked account, what happened after its last update: a balance SMS sets the balance; a debit
     * or credit SMS without a balance moves it by the amount; a transfer to another of your accounts also
     * credits that account (unless its own SMS for the same money is here too). The result is marked as an
     * estimate until the next balance SMS.
     */
    private fun runningBalances(
        banks: List<Asset>,
        points: List<com.wealthvault.app.domain.calc.BalancePoint>,
        planned: List<PlannedTxn>,
        counterparts: Map<String, String>,
        ignored: Set<String>,
        now: Long,
        upserts: MutableMap<Long, Asset>,
        updated: MutableList<String>,
    ) {
        data class Ev(val at: Long, val abs: Double?, val delta: Double)
        fun timeOf(t: Transaction) = t.fingerprint?.substringBefore('|')?.toLongOrNull()
        val txns = planned.filter { !it.fromBiller }.mapNotNull { p -> timeOf(p.txn)?.let { it to p.txn } }
        fun hadBalance(at: Long, acct: String?) = points.any { it.at == at && OwnAccounts.same(it.accountLast4, acct) }
        banks.forEach { a ->
            val last4 = a.extra(X.ACCOUNT_LAST4) ?: return@forEach
            if (last4 in ignored) return@forEach
            val ev = ArrayList<Ev>()
            points.filter { it.at > a.updatedAt && OwnAccounts.same(it.accountLast4, last4) }.forEach { ev += Ev(it.at, it.balance, 0.0) }
            txns.forEach { (at, t) ->
                if (at <= a.updatedAt) return@forEach
                val sign = if (t.direction == TxnDirection.IN) 1.0 else -1.0
                if (OwnAccounts.same(t.accountLast4, last4)) {
                    if (!hadBalance(at, t.accountLast4)) ev += Ev(at, null, sign * t.amount)
                } else if (OwnAccounts.same(counterparts[t.fingerprint], last4)) {
                    // this account's own SMS for the same money (opposite side) is handled above
                    val ownSms = txns.any { (at2, o) ->
                        OwnAccounts.same(o.accountLast4, last4) && o.direction != t.direction && abs(o.amount - t.amount) < 0.01 && abs(at2 - at) <= 2 * 86_400_000L
                    }
                    if (!ownSms) ev += Ev(at, null, -sign * t.amount)
                }
            }
            if (ev.none { it.abs == null }) return@forEach
            var v = a.currentValue ?: 0.0
            var moved = false
            ev.sortedBy { it.at }.forEach { e -> if (e.abs != null) { v = e.abs; moved = false } else { v += e.delta; moved = true } }
            if (!moved) return@forEach
            val cur = upserts[a.id] ?: a
            upserts[a.id] = cur.copy(currentValue = v, updatedAt = now, extras = cur.extras + (X.BALANCE_EST to "1"))
            updated.removeAll { it.startsWith("${a.name} ") }
            updated += "${a.name} ≈ ${Money.compact(v)} (from transactions)"
        }
    }

    private fun applyBank(t: Asset, b: BankBalanceSms, at: Long, now: Long, upserts: MutableMap<Long, Asset>, updated: MutableList<String>) {
        if (at <= t.updatedAt) return
        // a real balance replaces any estimate
        val base = t.extras - X.BALANCE_EST
        val extras = if (t.extra(X.ACCOUNT_LAST4) == null && b.accountLast4 != null) base + (X.ACCOUNT_LAST4 to b.accountLast4) else base
        upserts[t.id] = t.copy(currentValue = b.balance, extras = extras, updatedAt = now)
        updated += "${t.name} ${Money.compact(b.balance)}"
    }
}
