package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A date range for analysis, inclusive. */
data class Period(val label: String, val from: LocalDate, val to: LocalDate) {
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(from) && !d.isAfter(to)

    /** Months in the range up to [today] (at least 1): the divisor for "per month". */
    fun months(today: LocalDate): Int {
        val end = minOf(to, today).let { if (it.isBefore(from)) from else it }
        return (ChronoUnit.MONTHS.between(YearMonth.from(from), YearMonth.from(end)) + 1).toInt().coerceAtLeast(1)
    }
}

object Periods {
    private val MON = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun fyStart(d: LocalDate): Int = if (d.monthValue >= 4) d.year else d.year - 1

    fun month(ym: YearMonth, label: String = "${MON[ym.monthValue - 1]} ${ym.year}") = Period(label, ym.atDay(1), ym.atEndOfMonth())
    fun lastMonths(n: Int, today: LocalDate) = Period("Last $n months", YearMonth.from(today).minusMonths(n - 1L).atDay(1), today)
    fun calendarYear(y: Int) = Period("$y", LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31))
    fun fy(y: Int) = Period(fyLabel(y), LocalDate.of(y, 4, 1), LocalDate.of(y + 1, 3, 31))
    fun fyLabel(y: Int) = "FY $y-${"%02d".format((y + 1) % 100)}"
    fun year(y: Int, fy: Boolean) = if (fy) fy(y) else calendarYear(y)

    /** Quarter [q] (1–4) of calendar year [year], or of the financial year starting April [year]. */
    fun quarter(year: Int, q: Int, fy: Boolean): Period {
        val start = if (fy) YearMonth.of(year, 4).plusMonths((q - 1) * 3L) else YearMonth.of(year, (q - 1) * 3 + 1)
        val end = start.plusMonths(2)
        val months = "${MON[start.monthValue - 1]}–${MON[end.monthValue - 1]}"
        val label = if (fy) "Q$q ${fyLabel(year)} · $months" else "Q$q $year · $months"
        return Period(label, start.atDay(1), end.atEndOfMonth())
    }

    fun presets(today: LocalDate): List<Period> {
        val ym = YearMonth.from(today)
        val fy = fyStart(today)
        return listOf(
            month(ym, "This month"), month(ym.minusMonths(1), "Last month"),
            lastMonths(3, today), lastMonths(6, today), lastMonths(12, today),
            calendarYear(today.year).copy(label = "This year (${today.year})"),
            calendarYear(today.year - 1).copy(label = "Last year (${today.year - 1})"),
            fy(fy).copy(label = "This FY (${fyLabel(fy).removePrefix("FY ")})"),
            fy(fy - 1).copy(label = "Last FY (${fyLabel(fy - 1).removePrefix("FY ")})"),
        )
    }
}

/** Account and category filters; null = everything. Accounts are keyed by last 4 digits, [NO_ACCOUNT] for cash/manual. */
data class TxnFilters(val accounts: Set<String>? = null, val categories: Set<String>? = null) {
    fun matches(t: Transaction): Boolean =
        (accounts == null || (t.accountLast4 ?: NO_ACCOUNT) in accounts) && (categories == null || t.cat.key in categories)

    companion object { const val NO_ACCOUNT = "-" }
}

/** Income, spending and investing over a period. Same rules as the monthly view: transfers count as neither. */
data class Totals(
    val income: Double,
    val spend: Double,
    val invested: Double,
    /** Money moved between your own accounts and card bills paid (shown, never counted). */
    val transferred: Double,
    val byCategory: List<Pair<Cat, Double>>,
    val incomeByCategory: List<Pair<Cat, Double>>,
    val count: Int,
    val months: Int,
) {
    val saved: Double get() = income - spend - invested
    val incomePerMonth: Double get() = income / months
    val spendPerMonth: Double get() = spend / months
    val investedPerMonth: Double get() = invested / months
    val investedPctOfIncome: Double? get() = if (income > 0) invested / income * 100 else null
    val savingsRate: Double? get() = if (income > 0) (income - spend) / income * 100 else null
}

/** A spending (or income) category's total over a period and its average per month. */
data class CatAverage(val cat: Cat, val perMonth: Double, val total: Double)

object Insights {
    /** From the first transaction to [today] ("All time"); null when there are none. */
    fun allTime(txns: List<Transaction>, today: LocalDate): Period? =
        txns.minOfOrNull { it.date }?.let { Period("All time", minOf(it, today), today) }

    /** Lifetime totals: everything since the first transaction that passes [filters]. */
    fun lifetime(txns: List<Transaction>, filters: TxnFilters, today: LocalDate): Pair<Period, Totals>? {
        val shown = txns.filter { filters.matches(it) && !it.date.isAfter(today) }
        val p = allTime(shown, today) ?: return null
        return p to aggregate(shown, p.months(today))
    }

    /** The [n] biggest single spends in [period] (refunds, transfers and investments aren't spends), largest first. */
    fun biggest(txns: List<Transaction>, period: Period, filters: TxnFilters, n: Int = 5): List<Transaction> =
        txns.filter { it.date in period && filters.matches(it) && it.kind == TxnKind.SPEND && it.direction == TxnDirection.OUT }
            .sortedWith(compareByDescending<Transaction> { it.amount }.thenByDescending { it.date })
            .take(n)

    /** Average per month for each category of [t], biggest first. */
    fun monthlyAverages(t: Totals, income: Boolean = false): List<CatAverage> =
        (if (income) t.incomeByCategory else t.byCategory).map { (c, v) -> CatAverage(c, v / t.months, v) }

    fun totals(txns: List<Transaction>, period: Period, filters: TxnFilters, today: LocalDate): Totals =
        aggregate(txns.filter { it.date in period && filters.matches(it) }, period.months(today))

    fun aggregate(list: List<Transaction>, months: Int): Totals {
        var income = 0.0; var spend = 0.0; var invested = 0.0; var moved = 0.0
        val byCat = HashMap<Cat, Double>()
        val inCat = HashMap<Cat, Double>()
        list.forEach { t ->
            val sign = if (t.direction == TxnDirection.IN) 1.0 else -1.0
            when (t.kind) {
                TxnKind.INCOME -> { income += t.amount * sign; inCat.merge(t.cat, t.amount * sign, Double::plus) }
                TxnKind.SPEND -> { val v = -t.amount * sign; spend += v; byCat.merge(t.cat, v, Double::plus) }
                TxnKind.REFUND -> spend -= t.amount * sign
                TxnKind.INVEST -> invested += -t.amount * sign
                TxnKind.TRANSFER -> if (t.direction == TxnDirection.OUT) moved += t.amount
                TxnKind.DEBT -> Unit // borrowed / repaid: owed money, not income or spending
            }
        }
        fun sorted(m: Map<Cat, Double>) = m.entries.filter { it.value > 0.5 }.sortedByDescending { it.value }.map { it.key to it.value }
        return Totals(income, maxOf(0.0, spend), invested, moved, sorted(byCat), sorted(inCat), list.size, months.coerceAtLeast(1))
    }

    /** Every year with transactions, newest first (calendar years, or financial years Apr–Mar). */
    fun years(txns: List<Transaction>, fy: Boolean, filters: TxnFilters, today: LocalDate): List<Pair<Period, Totals>> {
        if (txns.isEmpty()) return emptyList()
        val first = txns.minOf { it.date }
        val (a, b) = if (fy) Periods.fyStart(first) to Periods.fyStart(today) else first.year to today.year
        return (b downTo a).map { y -> Periods.year(y, fy).let { p -> p to totals(txns, p, filters, today) } }
    }

    /** The four quarters of a year (calendar or financial). Quarters that haven't started yet are included, empty. */
    fun quarters(txns: List<Transaction>, year: Int, fy: Boolean, filters: TxnFilters, today: LocalDate): List<Pair<Period, Totals>> =
        (1..4).map { q -> Periods.quarter(year, q, fy).let { p -> p to totals(txns, p, filters, today) } }

    /** Days since the last transaction of this [kind] (null if there's none). */
    fun daysSinceLast(txns: List<Transaction>, kinds: Set<TxnKind>, today: LocalDate): Long? =
        txns.filter { it.kind in kinds }.maxOfOrNull { it.date }?.let { ChronoUnit.DAYS.between(it, today) }

    /**
     * The other side of a transfer between your own accounts: opposite direction, same amount, within 3 days,
     * on a different account. Salary and investments are never picked.
     */
    fun counterpart(t: Transaction, txns: List<Transaction>): Transaction? =
        txns.filter { o ->
            o.id != t.id && o.direction != t.direction && abs(o.amount - t.amount) < 0.5 &&
                abs(ChronoUnit.DAYS.between(o.date, t.date)) <= 3 &&
                (o.accountLast4 == null || t.accountLast4 == null || o.accountLast4 != t.accountLast4) &&
                o.category !in setOf(TxnCategory.SALARY, TxnCategory.INVESTMENT, TxnCategory.DIGI_GOLD, TxnCategory.INVESTMENT_PROCEEDS)
        }.minByOrNull { abs(ChronoUnit.DAYS.between(it.date, t.date)) }
}

/** This period against the one before it and against the same period a year earlier. */
data class PeriodCompare(
    val current: Totals,
    val previousLabel: String,
    val previous: Totals,
    /** Same dates last year; null when "previous" already is last year (12-month periods). */
    val yearAgo: Totals?,
) {
    companion object {
        /** % change, or null when there's nothing to compare against. */
        fun change(now: Double, before: Double): Double? = if (before > 0.5) (now - before) / before * 100 else null
    }

    /** Spending categories with the biggest moves against [previous] (by rupees). */
    fun categoryMoves(limit: Int = 5): List<Triple<Cat, Double, Double>> {
        val before = previous.byCategory.toMap()
        val keys = (current.byCategory.map { it.first } + previous.byCategory.map { it.first }).distinct()
        return keys.map { c -> Triple(c, current.byCategory.firstOrNull { it.first == c }?.second ?: 0.0, before[c] ?: 0.0) }
            .filter { it.second > 0 || it.third > 0 }
            .sortedByDescending { abs(it.second - it.third) }.take(limit)
    }
}

object Compare {
    /**
     * For a period still running, the comparison uses the same number of days elapsed (1–5 Dec vs 1–5 Nov), so a
     * half-finished month isn't compared with a full one.
     */
    fun of(txns: List<Transaction>, period: Period, filters: TxnFilters, today: LocalDate): PeriodCompare {
        val end = minOf(period.to, today).let { if (it.isBefore(period.from)) period.from else it }
        val span = (ChronoUnit.MONTHS.between(YearMonth.from(period.from), YearMonth.from(period.to)) + 1).coerceAtLeast(1)
        val cur = Period(period.label, period.from, end)
        val prev = Period("previous", period.from.minusMonths(span), end.minusMonths(span))
        val ago = Period("last year", period.from.minusYears(1), end.minusYears(1))
        fun t(p: Period) = Insights.aggregate(txns.filter { it.date in p && filters.matches(it) }, p.months(today))
        return PeriodCompare(
            current = t(cur),
            previousLabel = if (span == 1L) "last month" else if (span >= 12) "last year" else "previous $span months",
            previous = t(prev),
            yearAgo = if (span >= 12) null else t(ago),
        )
    }
}

/** Transactions the app couldn't categorise ("Other spend" / "Other Income"), to review. */
object Review {
    const val DAYS = 90L
    val KEYS: Set<String> get() = setOf(Cat(TxnCategory.OTHER).key, Cat(TxnCategory.OTHER_INCOME).key)

    fun needs(t: Transaction): Boolean = t.custom == null && (t.category == TxnCategory.OTHER || t.category == TxnCategory.OTHER_INCOME)

    fun pending(all: List<Transaction>, today: LocalDate): List<Transaction> =
        all.filter { needs(it) && !it.date.isBefore(today.minusDays(DAYS)) }
}
