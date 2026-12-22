package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.PlannedPrepayment
import com.wealthvault.app.domain.calc.PrepayPlan
import com.wealthvault.app.domain.calc.PrepayPlanner
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanAdjust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** A made-up ₹30L, 8.5%, 20-year home loan. */
class PrepayPlannerTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val loan = Liability(
        id = 1, type = LiabilityType.HOME_LOAN, name = "Home loan", principal = 3_000_000.0, interestRate = 8.5,
        tenureMonths = 240, startDate = LocalDate.of(2025, 1, 1), emiDay = 5,
        emi = Math.round(FinanceMath.emi(3_000_000.0, 8.5, 240)).toDouble(),
    )

    @Test fun nothing_planned_changes_nothing() {
        val r = PrepayPlanner.run(loan, emptyList(), PrepayPlan(), today)
        assertEquals(0, r.monthsSaved)
        assertEquals(0.0, r.interestSaved, 1.0)
        assertTrue(r.baseline.emisLeft in 215..218)
    }

    @Test fun lump_sum_reduce_tenure_vs_reduce_emi() {
        val p = PrepayPlan(payments = listOf(PlannedPrepayment(YearMonth.of(2027, 1), 200_000.0)))
        val tenure = PrepayPlanner.run(loan, emptyList(), p, today)
        assertTrue(tenure.monthsSaved > 12)
        assertTrue(tenure.interestSaved > 200_000) // ₹2L early in a 20-year loan saves more than itself
        assertEquals(200_000.0, tenure.extraPaid, 1.0)

        val (t, e) = PrepayPlanner.tenureVsEmi(loan, emptyList(), p, today)!!
        assertEquals(tenure.interestSaved, t.interestSaved, 1.0)
        assertTrue(e.monthsSaved <= 1)                          // same end date
        assertTrue(e.plan.emiLast < e.baseline.emiNow - 1_000)  // lower EMI
        assertTrue(t.interestSaved > e.interestSaved)           // keeping the EMI saves more
    }

    @Test fun several_payments_and_higher_emi_add_up() {
        val one = PrepayPlan(payments = listOf(PlannedPrepayment(YearMonth.of(2027, 3), 100_000.0)))
        val yearly = PrepayPlan(payments = listOf(PlannedPrepayment(YearMonth.of(2027, 3), 100_000.0, yearly = true)))
        val a = PrepayPlanner.run(loan, emptyList(), one, today)
        val b = PrepayPlanner.run(loan, emptyList(), yearly, today)
        assertTrue(b.monthsSaved > a.monthsSaved * 3)
        assertTrue(b.plan.projection.rows.count { it.prepayment > 0 } > 5)

        val emi = PrepayPlanner.run(loan, emptyList(), PrepayPlan(newEmi = loan.emi!! * 1.1), today)
        assertTrue(emi.monthsSaved > 20)
        val ladder = PrepayPlanner.emiLadder(loan, emptyList(), today)
        assertEquals(5, ladder.size)
        assertTrue(ladder[2].monthsSaved > ladder[1].monthsSaved && ladder[1].monthsSaved > ladder[0].monthsSaved)

        val mixed = PrepayPlan(
            payments = listOf(PlannedPrepayment(YearMonth.of(2027, 1), 50_000.0), PlannedPrepayment(YearMonth.of(2028, 6), 150_000.0, LoanAdjust.REDUCE_EMI)),
        )
        val each = PrepayPlanner.perPayment(loan, emptyList(), mixed, today)
        assertEquals(2, each.size)
        assertTrue(each.all { it.interestSaved > 0 })
    }

    /** A huge EMI from a later month: old EMIs until then, the big one, then a small remainder. */
    @Test fun big_emi_from_later_month_shows_as_runs() {
        val small = Liability(
            id = 2, type = LiabilityType.HOME_LOAN, name = "Home loan", principal = 730_000.0, interestRate = 8.5,
            tenureMonths = 23, startDate = LocalDate.of(2026, 12, 1), emiDay = 5,
            emi = Math.round(FinanceMath.emi(730_000.0, 8.5, 23)).toDouble(),
        )
        val r = PrepayPlanner.run(small, emptyList(), PrepayPlan(newEmi = 550_000.0, emiFrom = YearMonth.of(2027, 3)), LocalDate.of(2026, 12, 21))
        val runs = r.plan.runs
        assertEquals(r.plan.emisLeft, runs.sumOf { it.count })
        assertEquals(2, runs[0].count)                 // Jan, Feb at the old EMI
        assertEquals(550_000.0, runs[1].amount, 1.0)   // Mar
        assertTrue(runs.last().amount < 550_000.0)     // last one is the remainder

        val lines = PrepayPlanner.schedule(r.plan, r.baseline.emiNow)
        assertEquals(r.plan.emisLeft, lines.size)
        assertEquals(0.0, lines[0].change, 1.0)                              // Jan: same EMI
        assertEquals(550_000.0 - lines[1].emi, lines[2].change, 1.0)         // Mar: the jump
        assertTrue(lines.last().isLast && lines.last().balance < 1.0)
        lines.forEach { assertEquals(it.emi, it.principal + it.interest, 1.0) }   // EMI = principal + interest
    }

    @Test fun part_payment_shows_in_its_month() {
        val p = PrepayPlan(payments = listOf(PlannedPrepayment(YearMonth.of(2027, 3), 100_000.0)))
        val r = PrepayPlanner.run(loan, emptyList(), p, today)
        val lines = PrepayPlanner.schedule(r.plan, r.baseline.emiNow)
        val march = lines.first { YearMonth.from(it.date) == YearMonth.of(2027, 3) }
        assertEquals(100_000.0, march.partPayment, 1.0)
        assertEquals(1, lines.count { it.partPayment > 0 })
    }

    @Test fun same_month_part_payments_merge_into_one() {
        val mar = YearMonth.of(2027, 3)
        val merged = PrepayPlanner.mergeSameMonth(listOf(
            PlannedPrepayment(mar, 100_000.0),
            PlannedPrepayment(YearMonth.of(2027, 6), 20_000.0),
            PlannedPrepayment(mar, 50_000.0),
            PlannedPrepayment(mar, 10_000.0, yearly = true),   // yearly stays its own entry
        ))
        assertEquals(3, merged.size)
        assertEquals(150_000.0, merged.first { it.month == mar && !it.yearly }.amount, 0.01)
        // merging doesn't change the result
        val apart = PrepayPlanner.run(loan, emptyList(), PrepayPlan(payments = listOf(PlannedPrepayment(mar, 100_000.0), PlannedPrepayment(mar, 50_000.0))), today)
        val one = PrepayPlanner.run(loan, emptyList(), PrepayPlan(payments = listOf(PlannedPrepayment(mar, 150_000.0))), today)
        assertEquals(apart.interestSaved, one.interestSaved, 1.0)
    }
}
