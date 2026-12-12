package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class LoanRowKind { PRE_EMI, EMI }

/** One instalment date in the loan's life. */
data class LoanRow(
    val date: LocalDate,
    val kind: LoanRowKind,
    /** Rate in force at the end of the period (% p.a.). */
    val rate: Double,
    /** Amount paid on this date (EMI, or interest only during pre-EMI). */
    val payment: Double,
    val interest: Double,
    val principal: Double,
    /** Part payments made during the period. */
    val prepayment: Double,
    /** Amount disbursed during the period. */
    val disbursed: Double,
    /** Outstanding after this date's payment. */
    val balance: Double,
    /** Events that happened during the period, for display. */
    val events: List<LoanEventType> = emptyList(),
    /** Interest of this period already paid outside the EMI (pre-EMI on a new tranche, interest on a prepayment). */
    val separateInterest: Double = 0.0,
)

data class LoanProjection(
    val rows: List<LoanRow>,
    val totalInterest: Double,
    val totalDisbursed: Double,
) {
    fun emiRows() = rows.filter { it.kind == LoanRowKind.EMI }
}

/**
 * Month-by-month simulation of an Indian reducing-balance loan with dated events:
 *  • staged disbursements (pre-EMI interest is charged until the first full EMI). With
 *    "EMI on disbursed amount" (adjust = REDUCE_EMI) the EMI is recalculated on the new outstanding
 *    over the full tenure, from the first EMI in the month after the disbursement — as HDFC does,
 *  • interest paid outside the EMI (pre-EMI on a new tranche, "simple interest on prepayment"),
 *  • floating-rate changes,
 *  • part payments (reduce tenure or reduce EMI),
 *  • EMI changes (bank-announced or chosen by the borrower),
 *  • the bank's own outstanding on a date, which resets the balance.
 *
 * Interest for each instalment period is balance × rate ÷ 12, split pro-rata by days whenever the
 * balance or rate changes mid-period. With no events this equals the standard EMI amortisation.
 */
object LoanSimulator {

    private const val MAX_ROWS = 720

    /**
     * EMI that, paid now on [dueNow] (balance + this period's interest) and for the next n−1 months,
     * clears the loan exactly: E = dueNow ÷ (1 + a(n−1)), where a(m) is the annuity factor.
     * For a full month with no events this equals the standard EMI formula.
     */
    fun emiClearing(dueNow: Double, annualRatePct: Double, n: Int): Double {
        val r = annualRatePct / 1200.0
        val m = (n - 1).coerceAtLeast(0)
        val annuity = if (r == 0.0) m.toDouble() else (1 - Math.pow(1 + r, -m.toDouble())) / r
        return dueNow / (1 + annuity)
    }

    fun firstEmiDate(l: Liability): LocalDate? {
        val start = l.startDate ?: return null
        val base = l.emiStartDate ?: start.plusMonths(1)
        val day = l.emiDay ?: return base
        return base.withDayOfMonth(minOf(day, base.lengthOfMonth()))
    }

    fun simulate(l: Liability, events: List<LoanEvent>, includePartPayments: Boolean = true): LoanProjection {
        val start = l.startDate ?: return LoanProjection(emptyList(), 0.0, 0.0)
        val firstEmi = firstEmiDate(l) ?: return LoanProjection(emptyList(), 0.0, 0.0)
        val mine = events.filter { it.liabilityId == l.id || it.liabilityId == 0L }
            .filter { includePartPayments || it.type != LoanEventType.PART_PAYMENT }
        val disbursements = mine.filter { it.type == LoanEventType.DISBURSEMENT }.sortedBy { it.date }
            .ifEmpty { listOf(LoanEvent(liabilityId = l.id, type = LoanEventType.DISBURSEMENT, date = start, value = l.principal)) }
        val periodStart = minOf(start, disbursements.first().date)
        val timeline = (disbursements + mine.filter { it.type != LoanEventType.DISBURSEMENT })
            .filter { it.date.isAfter(periodStart) }
            .sortedWith(compareBy({ it.date }, { it.type.ordinal }))

        var balance = disbursements.filter { !it.date.isAfter(periodStart) }.sumOf { it.value }
        var totalDisbursed = balance
        var rate = l.interestRate
        var emi: Double? = l.emi?.takeIf { it > 0 }
        var remaining = l.tenureMonths.coerceAtLeast(1)
        var recompute = false
        /** Month of a disbursement after which the EMI is recalculated over the full tenure. */
        var recalcAfter: YearMonth? = null
        /** Interest paid outside the EMI, not yet set against accrued interest. */
        var interestCredit = 0.0
        val rows = ArrayList<LoanRow>()
        var totalInterest = 0.0

        // Instalment dates are firstEmi ± whole months; pre-EMI dates fall before firstEmi.
        // Interest period of each instalment:
        //  • calendar mode (bank style): the calendar month of the instalment. Days before the first
        //    such month are broken-period interest, usually collected separately as pre-EMI.
        //  • otherwise: from the previous instalment date to this one.
        val calendar = l.calendarInterest
        var k = 0L
        if (calendar) {
            while (!YearMonth.from(firstEmi.plusMonths(k - 1)).isBefore(YearMonth.from(periodStart))) k--
        } else {
            while (firstEmi.plusMonths(k - 1).isAfter(periodStart)) k--
        }
        var prev = periodStart
        var cursor = 0

        while (rows.size < MAX_ROWS) {
            val due = firstEmi.plusMonths(k)
            val month = YearMonth.from(due)
            val periodEnd = if (calendar) month.plusMonths(1).atDay(1) else due
            val fullMonth = if (calendar) month.lengthOfMonth().toDouble() else ChronoUnit.DAYS.between(due.minusMonths(1), due).toDouble()
            var segStart = prev
            var interest = 0.0
            var prepaid = 0.0
            var disbursedNow = 0.0
            val happened = mutableListOf<LoanEventType>()
            val emiStarted = !due.isBefore(firstEmi)

            fun accrue(until: LocalDate) {
                val days = ChronoUnit.DAYS.between(segStart, until).coerceAtLeast(0)
                interest += balance * rate / 1200.0 * (days / fullMonth)
                segStart = until
            }

            val checkpointsAfterPayment = ArrayList<LoanEvent>()
            while (cursor < timeline.size && (if (calendar) timeline[cursor].date.isBefore(periodEnd) else !timeline[cursor].date.isAfter(due))) {
                val ev = timeline[cursor++]
                // a bank balance dated on/after the instalment day is the balance after that instalment
                if (ev.type == LoanEventType.BALANCE && !ev.date.isBefore(due)) { checkpointsAfterPayment += ev; continue }
                accrue(ev.date)
                happened += ev.type
                when (ev.type) {
                    LoanEventType.DISBURSEMENT -> {
                        balance += ev.value; disbursedNow += ev.value; totalDisbursed += ev.value
                        if (ev.adjust == LoanAdjust.REDUCE_EMI && !ev.date.isBefore(firstEmi.minusMonths(1))) recalcAfter = YearMonth.from(ev.date)
                    }
                    LoanEventType.PART_PAYMENT -> {
                        val pay = minOf(ev.value, balance)
                        balance -= pay; prepaid += pay
                        if (ev.adjust == LoanAdjust.REDUCE_EMI) recompute = true
                    }
                    LoanEventType.RATE_CHANGE -> {
                        rate = ev.value
                        if (ev.adjust == LoanAdjust.REDUCE_EMI) recompute = true
                    }
                    LoanEventType.EMI_CHANGE -> { emi = ev.value; recompute = false; recalcAfter = null }
                    LoanEventType.INTEREST_PAID -> interestCredit += ev.value
                    LoanEventType.BALANCE -> balance = ev.value.coerceAtLeast(0.0)
                }
            }
            accrue(periodEnd)
            totalInterest += interest
            val separate = minOf(interestCredit, interest)
            interestCredit -= separate
            val interestDue = interest - separate

            if (!emiStarted) {
                checkpointsAfterPayment.forEach { balance = it.value.coerceAtLeast(0.0); happened += it.type }
                // bank-style pre-EMI is charged at the end of the month
                val rowDate = if (calendar) month.atEndOfMonth() else due
                rows += LoanRow(rowDate, LoanRowKind.PRE_EMI, rate, interestDue, interest, 0.0, prepaid, disbursedNow, balance, happened, separate)
            } else {
                val ra = recalcAfter
                if (ra != null && YearMonth.from(due).isAfter(ra)) {
                    // EMI on disbursed amount: new EMI on the whole outstanding over the full tenure
                    remaining = l.tenureMonths.coerceAtLeast(1)
                    emi = Math.round(FinanceMath.emi(balance, rate, remaining)).toDouble()
                    recalcAfter = null; recompute = false
                }
                if (emi == null || recompute) {
                    emi = emiClearing(balance + interestDue, rate, remaining)
                    recompute = false
                }
                val pay = minOf(emi!!, balance + interestDue)
                val principal = pay - interestDue
                balance = (balance - principal).coerceAtLeast(0.0)
                remaining = (remaining - 1).coerceAtLeast(1)
                checkpointsAfterPayment.forEach { balance = it.value.coerceAtLeast(0.0); happened += it.type }
                rows += LoanRow(due, LoanRowKind.EMI, rate, pay, interest, principal, prepaid, disbursedNow, balance, happened, separate)
                val pendingDisbursements = cursor < timeline.size && timeline.drop(cursor).any { it.type == LoanEventType.DISBURSEMENT }
                if (balance <= 0.5 && !pendingDisbursements) break
            }
            prev = periodEnd
            k++
        }
        return LoanProjection(rows, totalInterest, totalDisbursed)
    }
}
