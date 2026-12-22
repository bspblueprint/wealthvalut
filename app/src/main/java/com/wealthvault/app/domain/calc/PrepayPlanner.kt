package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.pow

/** A part payment you're thinking of making, in [month]; [yearly] repeats it every year in that month. */
data class PlannedPrepayment(
    val month: YearMonth,
    val amount: Double,
    val adjust: LoanAdjust = LoanAdjust.REDUCE_TENURE,
    val yearly: Boolean = false,
)

/** A what-if on a loan: part payments, a higher EMI from some month, and a yearly EMI step-up. */
data class PrepayPlan(
    val payments: List<PlannedPrepayment> = emptyList(),
    /** New EMI (null = keep the current one). */
    val newEmi: Double? = null,
    /** From which month the new EMI / step-up starts (null = next month). */
    val emiFrom: YearMonth? = null,
    /** Raise the EMI by this % every 12 months (0 = no step-up). */
    val stepUpPct: Double = 0.0,
) {
    val isEmpty: Boolean get() = payments.isEmpty() && newEmi == null && stepUpPct <= 0.0
}

/** A run of equal EMIs in a row, e.g. 2 × ₹35K from Jan to Feb. */
data class PayRun(val from: LocalDate, val to: LocalDate, val count: Int, val amount: Double)

/** How a loan ends from today on. */
data class LoanOutcome(
    val endDate: LocalDate?,
    /** EMIs still to pay after today. */
    val emisLeft: Int,
    val interestLeft: Double,
    /** EMIs + part payments from today on. */
    val paidFromNow: Double,
    val emiNow: Double,
    /** EMI in force at the end (after any step-ups or reduce-EMI part payments). */
    val emiLast: Double,
    val projection: LoanProjection,
    /** The EMIs still to pay, grouped into runs of the same amount (the last is usually a smaller remainder). */
    val runs: List<PayRun> = emptyList(),
    /** The EMI rows still to pay, month by month (payment, part payment, balance). */
    val emis: List<LoanRow> = emptyList(),
)

data class PrepayResult(
    val baseline: LoanOutcome,
    val plan: LoanOutcome,
    /** Extra money you'd put in (part payments + higher EMIs), roughly. */
    val extraPaid: Double,
) {
    val interestSaved: Double get() = (baseline.interestLeft - plan.interestLeft).coerceAtLeast(0.0)
    val monthsSaved: Int get() = (baseline.emisLeft - plan.emisLeft).coerceAtLeast(0)
    /** Interest saved per ₹1 of part payment. */
    val savedPerRupee: Double? get() = if (extraPaid > 0) interestSaved / extraPaid else null
}

/** One line of the month-by-month table. [change] is the EMI minus the previous month's EMI. */
data class ScheduleLine(
    val date: LocalDate, val emi: Double, val change: Double, val partPayment: Double, val balance: Double, val isLast: Boolean,
    /** Part of the EMI that went to principal. */
    val principal: Double = 0.0,
    /** Part of the EMI that went to interest. */
    val interest: Double = 0.0,
)

/** One line of the "what if I raise my EMI" ladder. */
data class EmiOption(val label: String, val emi: Double, val monthsSaved: Int, val interestSaved: Double, val endDate: LocalDate?)

/** Effect of each planned part payment on its own. */
data class PaymentImpact(val payment: PlannedPrepayment, val interestSaved: Double, val monthsSaved: Int)

object PrepayPlanner {

    /** The day in [month] the loan's EMI falls on. */
    fun dueIn(l: Liability, month: YearMonth): LocalDate {
        val day = LoanSimulator.firstEmiDate(l)?.dayOfMonth ?: l.emiDay ?: 5
        return month.atDay(minOf(day, month.lengthOfMonth()))
    }

    fun outcome(l: Liability, events: List<LoanEvent>, today: LocalDate): LoanOutcome {
        val p = LoanSimulator.simulate(l, events)
        val future = p.rows.filter { it.date.isAfter(today) }
        val emis = future.filter { it.kind == LoanRowKind.EMI }
        return LoanOutcome(
            endDate = emis.lastOrNull()?.date ?: p.rows.lastOrNull()?.date,
            emisLeft = emis.size,
            interestLeft = future.sumOf { it.interest },
            paidFromNow = future.sumOf { it.payment + it.prepayment },
            emiNow = emis.firstOrNull()?.payment ?: l.emi ?: 0.0,
            // the last EMI is usually a small remainder; the one before shows the EMI in force
            emiLast = emis.dropLast(1).lastOrNull()?.payment ?: emis.lastOrNull()?.payment ?: 0.0,
            projection = p,
            runs = payRuns(emis),
            emis = emis,
        )
    }

    /**
     * Joins part payments in the same month into one entry (amounts added). One-off and yearly payments stay
     * apart; the merged entry keeps the finish-sooner / lower-EMI choice of the payment added last.
     */
    fun mergeSameMonth(payments: List<PlannedPrepayment>): List<PlannedPrepayment> =
        payments.filter { it.amount > 0 }
            .groupBy { it.month to it.yearly }
            .map { (_, same) -> same.last().copy(amount = same.sumOf { it.amount }) }
            .sortedBy { it.month }

    /** Month-by-month lines for [o]; the first month's change is against [emiNow]. */
    fun schedule(o: LoanOutcome, emiNow: Double): List<ScheduleLine> {
        var prev = emiNow
        return o.emis.mapIndexed { i, row ->
            val line = ScheduleLine(
                row.date, row.payment, row.payment - prev, row.prepayment, row.balance, i == o.emis.lastIndex,
                principal = row.principal, interest = row.payment - row.principal,
            )
            prev = row.payment
            line
        }
    }

    /** Groups EMI rows into runs of the same amount (within ₹1). */
    fun payRuns(emis: List<LoanRow>): List<PayRun> {
        val out = ArrayList<PayRun>()
        for (row in emis) {
            val last = out.lastOrNull()
            if (last != null && kotlin.math.abs(last.amount - row.payment) < 1.0) {
                out[out.size - 1] = last.copy(to = row.date, count = last.count + 1)
            } else {
                out += PayRun(row.date, row.date, 1, row.payment)
            }
        }
        return out
    }

    /** The plan as dated loan events (future only), ending with the baseline's last EMI. */
    fun events(l: Liability, plan: PrepayPlan, baseline: LoanOutcome, today: LocalDate): List<LoanEvent> {
        val out = ArrayList<LoanEvent>()
        val thisMonth = YearMonth.from(today)
        val lastMonth = baseline.endDate?.let { YearMonth.from(it) } ?: thisMonth.plusYears(30)
        plan.payments.filter { it.amount > 0 }.forEach { p ->
            var m = if (p.month.isBefore(thisMonth)) thisMonth else p.month
            do {
                val d = dueIn(l, m)
                if (!d.isBefore(today)) out += LoanEvent(liabilityId = l.id, type = LoanEventType.PART_PAYMENT, date = d, value = p.amount, adjust = p.adjust, note = "plan")
                m = m.plusYears(1)
            } while (p.yearly && !m.isAfter(lastMonth))
        }
        val from = (plan.emiFrom ?: thisMonth.plusMonths(1)).let { if (it.isBefore(thisMonth)) thisMonth else it }
        val base = plan.newEmi?.takeIf { it > 0 } ?: if (plan.stepUpPct > 0) baseline.emiNow else null
        if (base != null) {
            var k = 0
            var m = from
            while (!m.isAfter(lastMonth) && k < 40) {
                val emi = Math.round(base * (1 + plan.stepUpPct / 100.0).pow(k)).toDouble()
                out += LoanEvent(liabilityId = l.id, type = LoanEventType.EMI_CHANGE, date = dueIn(l, m), value = emi, note = "plan")
                if (plan.stepUpPct <= 0) break
                k++
                m = m.plusYears(1)
            }
        }
        return out
    }

    fun run(l: Liability, actual: List<LoanEvent>, plan: PrepayPlan, today: LocalDate): PrepayResult {
        val baseline = outcome(l, actual, today)
        val withPlan = outcome(l, actual + events(l, plan, baseline, today), today)
        val prepaid = withPlan.projection.rows.filter { it.date.isAfter(today) }.sumOf { it.prepayment } -
            baseline.projection.rows.filter { it.date.isAfter(today) }.sumOf { it.prepayment }
        // extra = everything paid beyond the baseline's interest-free principal: compare total outgo
        val extra = maxOf(prepaid, 0.0)
        return PrepayResult(baseline, withPlan, extra)
    }

    /** "Raise the EMI by …" options, each on its own (no part payments). */
    fun emiLadder(l: Liability, actual: List<LoanEvent>, today: LocalDate): List<EmiOption> {
        val baseline = outcome(l, actual, today)
        val emi = baseline.emiNow
        if (emi <= 0 || baseline.emisLeft <= 1) return emptyList()
        fun option(label: String, plan: PrepayPlan, shownEmi: Double): EmiOption {
            val o = outcome(l, actual + events(l, plan, baseline, today), today)
            return EmiOption(label, shownEmi, (baseline.emisLeft - o.emisLeft).coerceAtLeast(0), (baseline.interestLeft - o.interestLeft).coerceAtLeast(0.0), o.endDate)
        }
        val next = YearMonth.from(today).plusMonths(1)
        return listOf(
            option("+5% EMI", PrepayPlan(newEmi = Math.round(emi * 1.05).toDouble(), emiFrom = next), Math.round(emi * 1.05).toDouble()),
            option("+10% EMI", PrepayPlan(newEmi = Math.round(emi * 1.10).toDouble(), emiFrom = next), Math.round(emi * 1.10).toDouble()),
            option("+20% EMI", PrepayPlan(newEmi = Math.round(emi * 1.20).toDouble(), emiFrom = next), Math.round(emi * 1.20).toDouble()),
            option("One extra EMI a year", PrepayPlan(payments = listOf(PlannedPrepayment(next.plusMonths(11), emi, yearly = true))), emi),
            option("EMI up 5% every year", PrepayPlan(stepUpPct = 5.0, emiFrom = next), emi),
        )
    }

    /** What each planned payment saves on its own (the first time it's made). */
    fun perPayment(l: Liability, actual: List<LoanEvent>, plan: PrepayPlan, today: LocalDate): List<PaymentImpact> {
        val baseline = outcome(l, actual, today)
        return plan.payments.filter { it.amount > 0 }.map { p ->
            val o = outcome(l, actual + events(l, PrepayPlan(payments = listOf(p)), baseline, today), today)
            PaymentImpact(p, (baseline.interestLeft - o.interestLeft).coerceAtLeast(0.0), (baseline.emisLeft - o.emisLeft).coerceAtLeast(0))
        }
    }

    /** The same plan with every part payment set to reduce tenure, and to reduce EMI. */
    fun tenureVsEmi(l: Liability, actual: List<LoanEvent>, plan: PrepayPlan, today: LocalDate): Pair<PrepayResult, PrepayResult>? {
        if (plan.payments.none { it.amount > 0 }) return null
        fun with(a: LoanAdjust) = run(l, actual, plan.copy(payments = plan.payments.map { it.copy(adjust = a) }), today)
        return with(LoanAdjust.REDUCE_TENURE) to with(LoanAdjust.REDUCE_EMI)
    }
}
