package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class MonthFlow(
    val month: YearMonth,
    val income: Double,
    val spend: Double,
    val invested: Double,
    val byCategory: List<Pair<com.wealthvault.app.domain.model.Cat, Double>>,
    val count: Int,
) {
    val saved: Double get() = income - spend
    /** Share of income not spent (null without income). */
    val savingsRate: Double? get() = if (income > 0) saved / income * 100 else null
}

object CashFlow {

    /** Signed contribution of one transaction to income / spend / invested. */
    private fun Transaction.sign() = if (direction == TxnDirection.IN) 1.0 else -1.0

    fun month(txns: List<Transaction>, ym: YearMonth): MonthFlow {
        val inMonth = txns.filter { YearMonth.from(it.date) == ym }
        var income = 0.0; var spend = 0.0; var invested = 0.0
        val byCat = HashMap<com.wealthvault.app.domain.model.Cat, Double>()
        inMonth.forEach { t ->
            when (t.kind) {
                TxnKind.INCOME -> income += t.amount * t.sign()
                TxnKind.SPEND -> { val v = -t.amount * t.sign(); spend += v; byCat.merge(t.cat, v, Double::plus) }
                TxnKind.REFUND -> spend -= t.amount * t.sign()
                TxnKind.INVEST -> invested += -t.amount * t.sign()
                TxnKind.TRANSFER, TxnKind.DEBT -> Unit
            }
        }
        return MonthFlow(
            ym, income, maxOf(0.0, spend), invested,
            byCat.entries.filter { it.value > 0.5 }.sortedByDescending { it.value }.map { it.key to it.value },
            inMonth.size,
        )
    }

    /** The last [n] months, oldest first, ending with [end]. */
    fun trend(txns: List<Transaction>, end: YearMonth, n: Int = 6): List<MonthFlow> =
        (n - 1 downTo 0).map { month(txns, end.minusMonths(it.toLong())) }

    /** Average monthly spend over the last 3 complete months that have data; null if none. */
    fun averageMonthlySpend(txns: List<Transaction>, today: LocalDate): Double? {
        val months = (1..3).map { month(txns, YearMonth.from(today).minusMonths(it.toLong())) }.filter { it.count > 0 && it.spend > 0 }
        return if (months.isEmpty()) null else months.sumOf { it.spend } / months.size
    }

    /** Average monthly income over the last 3 complete months that have income; null if none. */
    fun averageMonthlyIncome(txns: List<Transaction>, today: LocalDate): Double? {
        val months = (1..3).map { month(txns, YearMonth.from(today).minusMonths(it.toLong())) }.filter { it.income > 0 }
        return if (months.isEmpty()) null else months.sumOf { it.income } / months.size
    }

    /**
     * Money moved between two of the user's own accounts shows up as one debit and one credit of the
     * same amount within two days on different accounts. Returns ids of both sides.
     */
    fun selfTransferIds(txns: List<Transaction>, ownAccounts: Set<String>): Set<Long> {
        if (ownAccounts.size < 2) return emptySet()
        val outs = txns.filter { it.direction == TxnDirection.OUT && OwnAccounts.inSet(it.accountLast4, ownAccounts) && it.kind != TxnKind.TRANSFER }
        // a credit already marked as a transfer (e.g. a metro-card top-up) can still pair with the debit that paid for it
        val ins = txns.filter { it.direction == TxnDirection.IN && OwnAccounts.inSet(it.accountLast4, ownAccounts) }.toMutableList()
        val ids = HashSet<Long>()
        outs.forEach { o ->
            val match = ins.firstOrNull {
                !OwnAccounts.same(it.accountLast4, o.accountLast4) && abs(it.amount - o.amount) < 0.01 && abs(ChronoUnit.DAYS.between(o.date, it.date)) <= 2
            } ?: return@forEach
            ins.remove(match); ids += o.id; ids += match.id
        }
        return ids
    }
}
