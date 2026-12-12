package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.sms.DebitSms
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

enum class ExpenseState(val label: String) {
    OVERDUE("Overdue"), DUE_TODAY("Due today"), DUE_SOON("Due soon"), UPCOMING("Upcoming"), PAID("Paid")
}

data class ExpenseStatus(
    val state: ExpenseState,
    /** The due date the state refers to (overdue cycle, or the next due date). */
    val dueDate: LocalDate,
    /** Days until [dueDate] (negative when overdue). */
    val days: Long,
    val lastPayment: ExpensePayment?,
    val paidEarly: Boolean = false,
)

data class BillsSummary(
    val monthlyCommitment: Double,
    val dueThisMonth: Double,
    val paidThisMonth: Double,
    val overdueCount: Int,
    val overdueAmount: Double,
) {
    val pendingThisMonth: Double get() = (dueThisMonth - paidThisMonth).coerceAtLeast(0.0)
}

object ExpenseSchedule {

    fun occurrence(e: RecurringExpense, k: Long): LocalDate = e.shift(e.anchorDate, k)

    /** The due date one cycle after [d]. */
    fun after(e: RecurringExpense, d: LocalDate): LocalDate = occurrence(e, indexAtOrBefore(e, d) + 1)

    /** Index k of the latest occurrence on or before [date]. */
    private fun indexAtOrBefore(e: RecurringExpense, date: LocalDate): Long {
        e.stepDays?.let { n -> return Math.floorDiv(ChronoUnit.DAYS.between(e.anchorDate, date), n.toLong()) }
        val m = e.stepMonths.toLong().coerceAtLeast(1)
        var k = Math.floorDiv(ChronoUnit.MONTHS.between(e.anchorDate.withDayOfMonth(1), date.withDayOfMonth(1)), m)
        while (occurrence(e, k).isAfter(date)) k--
        while (!occurrence(e, k + 1).isAfter(date)) k++
        return k
    }

    fun previousDue(e: RecurringExpense, today: LocalDate): LocalDate = occurrence(e, indexAtOrBefore(e, today))
    fun nextDue(e: RecurringExpense, today: LocalDate): LocalDate = occurrence(e, indexAtOrBefore(e, today) + 1)

    /** The due date closest to [date] — the cycle a payment on [date] most likely settles. */
    fun nearestDue(e: RecurringExpense, date: LocalDate): LocalDate {
        val k = indexAtOrBefore(e, date)
        val before = occurrence(e, k)
        val after = occurrence(e, k + 1)
        return if (ChronoUnit.DAYS.between(before, date) <= ChronoUnit.DAYS.between(date, after)) before else after
    }

    fun status(e: RecurringExpense, payments: List<ExpensePayment>, today: LocalDate): ExpenseStatus {
        val mine = payments.filter { it.expenseId == e.id }
        val last = mine.maxByOrNull { it.paidOn }
        val k = indexAtOrBefore(e, today)
        val prev = occurrence(e, k)
        val next = occurrence(e, k + 1)
        val paidPrev = mine.any { it.dueDate == prev }
        val paidNext = mine.any { it.dueDate == next }
        // a family member's shared bill is theirs to pay: a passed due date isn't "overdue" for you
        val prevCounts = !prev.isBefore(e.createdOn) && e.sharedBy == null
        fun days(d: LocalDate) = ChronoUnit.DAYS.between(today, d)

        return when {
            paidNext -> ExpenseStatus(ExpenseState.PAID, occurrence(e, k + 2), days(occurrence(e, k + 2)), last, paidEarly = true)
            prevCounts && !paidPrev ->
                if (prev == today) ExpenseStatus(ExpenseState.DUE_TODAY, prev, 0, last)
                else ExpenseStatus(ExpenseState.OVERDUE, prev, days(prev), last)
            days(next) <= 7 -> ExpenseStatus(ExpenseState.DUE_SOON, next, days(next), last)
            paidPrev -> ExpenseStatus(ExpenseState.PAID, next, days(next), last)
            else -> ExpenseStatus(ExpenseState.UPCOMING, next, days(next), last)
        }
    }

    fun summary(expenses: List<RecurringExpense>, payments: List<ExpensePayment>, today: LocalDate): BillsSummary {
        // a family member's shared bills are theirs to pay: not in your monthly totals
        val active = expenses.filter { it.active && it.sharedBy == null }
        val month = YearMonth.from(today)
        var due = 0.0
        var paid = 0.0
        active.forEach { e ->
            // occurrences that fall in the current calendar month
            var k = indexAtOrBefore(e, month.atEndOfMonth())
            while (true) {
                val d = occurrence(e, k)
                if (YearMonth.from(d) != month) break
                due += e.amount
                payments.firstOrNull { it.expenseId == e.id && it.dueDate == d }?.let { paid += it.amount }
                k--
            }
        }
        val statuses = active.map { it to status(it, payments, today) }
        val overdue = statuses.filter { it.second.state == ExpenseState.OVERDUE }
        return BillsSummary(
            monthlyCommitment = active.sumOf { it.monthlyEquivalent },
            dueThisMonth = due,
            paidThisMonth = paid,
            overdueCount = overdue.size,
            overdueAmount = overdue.sumOf { it.first.amount },
        )
    }

    // ------------------------------------------------------------------ SMS matching

    /** [cycles] > 1: one payment covering several cycles in advance (e.g. 3 months of broadband). */
    data class Match(val expense: RecurringExpense, val dueDate: LocalDate, val byKeyword: Boolean, val cycles: Int = 1)

    private fun windowDays(e: RecurringExpense) = if (e.cycleInMonths <= 2.1) 12L else 30L

    /** The [n] due dates starting at [first]. */
    fun dueDates(e: RecurringExpense, first: LocalDate, n: Int): List<LocalDate> = (0 until n.coerceIn(1, 12)).map { e.shift(first, it.toLong()) }

    /** Best match first. */
    fun match(debit: DebitSms, expenses: List<RecurringExpense>): Match? = matches(debit, expenses).firstOrNull()

    /**
     * All expenses a debit SMS could be paying, best first:
     *  1. the bill's reference digits (mobile no. / customer ID) appear in the SMS,
     *  2. a keyword (payee word such as "MYGATE", "AIRTEL") appears,
     *  3. the same amount (±1%) within 7 days of the due date.
     * Ties are broken by the closest amount, so three Airtel bills of different amounts separate cleanly.
     */
    fun matches(debit: DebitSms, expenses: List<RecurringExpense>): List<Match> {
        val text = debit.text.lowercase()
        val digits = debit.text.filter(Char::isDigit)
        return expenses.filter { it.active && it.sharedBy == null }.mapNotNull { e ->
            if (e.accountLast4 != null && debit.accountLast4 != null && e.accountLast4 != debit.accountLast4) return@mapNotNull null
            val due = nearestDue(e, debit.date)
            val dist = abs(ChronoUnit.DAYS.between(due, debit.date))
            if (dist > windowDays(e)) return@mapNotNull null
            val inRange = debit.amount in (e.amount * 0.5)..(e.amount * 2.0)
            val ref = e.referenceDigits?.let { digits.contains(it) } == true
            val keyword = e.keywords.any { it.isNotBlank() && text.contains(it.lowercase()) }
            val amountClose = abs(debit.amount - e.amount) <= maxOf(5.0, e.amount * 0.01)
            // a whole number of cycles paid at once (2–12×), e.g. 3 months of broadband in advance
            val multiple = if (e.amount > 0) Math.round(debit.amount / e.amount).toInt() else 1
            val advance = multiple in 2..12 && abs(debit.amount - multiple * e.amount) <= maxOf(2.0, debit.amount * 0.01)
            val tier = when {
                ref && (inRange || advance) -> 0
                keyword && (inRange || advance) -> 1
                amountClose && dist <= 7 -> 2
                else -> return@mapNotNull null
            }
            val cycles = if (advance && tier <= 1) multiple else 1
            Quad(Match(e, due, tier <= 1, cycles), tier, abs(debit.amount - cycles * e.amount), dist)
        }.sortedWith(compareBy({ it.second }, { it.third }, { it.fourth })).map { it.first }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
