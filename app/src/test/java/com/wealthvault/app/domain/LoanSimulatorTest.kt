package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.LiabilityCalc
import com.wealthvault.app.domain.calc.LoanRowKind
import com.wealthvault.app.domain.calc.LoanSimulator
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanSimulatorTest {
    private val loan = Liability(
        id = 1, type = LiabilityType.HOME_LOAN, name = "Home", principal = 5_000_000.0, interestRate = 8.5,
        tenureMonths = 240, startDate = LocalDate.of(2024, 1, 5),
    )
    private val emi = FinanceMath.emi(5_000_000.0, 8.5, 240)

    private fun ev(type: LoanEventType, date: LocalDate, v: Double, adjust: LoanAdjust = LoanAdjust.REDUCE_TENURE) =
        LoanEvent(liabilityId = 1, type = type, date = date, value = v, adjust = adjust)

    @Test fun no_events_matches_standard_amortisation() {
        val p = LoanSimulator.simulate(loan, emptyList())
        val emis = p.emiRows()
        assertEquals(240, emis.size)
        assertEquals(emi, emis.first().payment, 0.01)
        assertEquals(LocalDate.of(2024, 2, 5), emis.first().date)
        assertEquals(FinanceMath.outstandingAfter(5_000_000.0, 8.5, emi, 60), emis[59].balance, 1.0)
        assertEquals(0.0, emis.last().balance, 1.0)
    }

    @Test fun part_payment_reducing_tenure_saves_months_and_interest() {
        val pp = ev(LoanEventType.PART_PAYMENT, LocalDate.of(2026, 3, 20), 500_000.0)
        val p = LoanSimulator.simulate(loan, listOf(pp))
        assertEquals(emi, p.emiRows().first { it.date.isAfter(LocalDate.of(2026, 4, 1)) }.payment, 0.01) // EMI unchanged
        val (saved, months) = LiabilityCalc.partPaymentSavings(loan, listOf(pp))!!
        // cross-check with the closed-form prepayment maths on the balance after 26 EMIs
        val closed = FinanceMath.prepaymentImpact(FinanceMath.outstandingAfter(5_000_000.0, 8.5, emi, 26), 8.5, emi, 500_000.0)!!
        assertTrue("months saved $months vs ${closed.monthsSaved}", kotlin.math.abs(months - closed.monthsSaved) <= 1)
        assertTrue("interest saved $saved vs ${closed.interestSaved}", kotlin.math.abs(saved - closed.interestSaved) / closed.interestSaved < 0.03)
        val row = p.rows.first { it.date == LocalDate.of(2026, 4, 5) }
        assertEquals(500_000.0, row.prepayment, 0.0)
        assertTrue(LoanEventType.PART_PAYMENT in row.events)
    }

    @Test fun part_payment_reducing_emi_keeps_tenure() {
        val pp = ev(LoanEventType.PART_PAYMENT, LocalDate.of(2026, 3, 20), 500_000.0, LoanAdjust.REDUCE_EMI)
        val p = LoanSimulator.simulate(loan, listOf(pp))
        assertEquals(240, p.emiRows().size)
        assertTrue(p.emiRows().last().payment < emi)
    }

    @Test fun rate_rise_extends_tenure_or_raises_emi() {
        val keepEmi = LoanSimulator.simulate(loan, listOf(ev(LoanEventType.RATE_CHANGE, LocalDate.of(2025, 1, 1), 9.5)))
        assertTrue(keepEmi.emiRows().size > 260)
        val changeEmi = LoanSimulator.simulate(loan, listOf(ev(LoanEventType.RATE_CHANGE, LocalDate.of(2025, 1, 1), 9.5, LoanAdjust.REDUCE_EMI)))
        assertEquals(240, changeEmi.emiRows().size)
        assertTrue(changeEmi.emiRows()[20].payment > emi)
        // interest for the period is split pro-rata around the change date (Dec 5 → Jan 5, change on Jan 1)
        val jan = keepEmi.rows.first { it.date == LocalDate.of(2025, 1, 5) }
        val prevBal = keepEmi.rows.first { it.date == LocalDate.of(2024, 12, 5) }.balance
        val expected = prevBal * 8.5 / 1200 * 27 / 31 + prevBal * 9.5 / 1200 * 4 / 31
        assertEquals(expected, jan.interest, 1.0)
    }

    @Test fun staged_disbursement_with_pre_emi() {
        val construction = loan.copy(startDate = LocalDate.of(2025, 1, 10), emiStartDate = LocalDate.of(2026, 1, 10))
        val events = listOf(
            ev(LoanEventType.DISBURSEMENT, LocalDate.of(2025, 1, 10), 2_000_000.0),
            ev(LoanEventType.DISBURSEMENT, LocalDate.of(2025, 7, 25), 3_000_000.0),
        )
        val p = LoanSimulator.simulate(construction, events)
        val pre = p.rows.filter { it.kind == LoanRowKind.PRE_EMI }
        assertEquals(11, pre.size) // Feb–Dec 2025 interest-only; first full EMI 10 Jan 2026
        assertEquals(2_000_000.0 * 8.5 / 1200, pre.first().interest, 1.0)
        assertEquals(0.0, pre.sumOf { it.principal }, 0.0)
        assertEquals(5_000_000.0, pre.last().balance, 0.01)
        assertEquals(emi, p.emiRows().first().payment, 0.01) // EMI on full 50L over 240 months
        assertEquals(5_000_000.0, p.totalDisbursed, 0.01)

        val st = LiabilityCalc.status(construction, LocalDate.of(2025, 5, 1), events)
        assertEquals(2_000_000.0, st.disbursed, 0.01)
        assertEquals(2_000_000.0, st.outstanding, 0.01)
        assertEquals(0, st.paidMonths)
    }

    @Test fun status_reflects_recent_part_payment_and_rate() {
        val events = listOf(
            ev(LoanEventType.PART_PAYMENT, LocalDate.of(2026, 11, 20), 200_000.0),
            ev(LoanEventType.RATE_CHANGE, LocalDate.of(2026, 6, 1), 8.0),
        )
        val today = LocalDate.of(2026, 11, 25)
        val st = LiabilityCalc.status(loan, today, events)
        val nov5 = LoanSimulator.simulate(loan, events).rows.first { it.date == LocalDate.of(2026, 11, 5) }.balance
        assertEquals(nov5 - 200_000.0, st.outstanding, 1.0)
        assertEquals(8.0, st.currentRate, 0.0)
        assertEquals(34, st.paidMonths)
    }
}
