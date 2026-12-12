package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.LiabilityCalc
import com.wealthvault.app.domain.calc.LoanHistoryCsv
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

/** Under-construction home loan, bank style: tranches, pre-EMI, EMI on disbursed amount. */
class BankStyleLoanTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val loan = Liability(
        id = 9, type = LiabilityType.HOME_LOAN, name = "Home", principal = 2_000_000.0, interestRate = 8.0, tenureMonths = 240,
        startDate = d("2024-01-20"), emiStartDate = d("2024-02-10"), emiDay = 10, calendarInterest = true,
    )
    private fun ev(type: LoanEventType, date: String, v: Double, adjust: LoanAdjust = LoanAdjust.REDUCE_TENURE) =
        LoanEvent(liabilityId = 9, type = type, date = d(date), value = v, adjust = adjust)

    private val events = listOf(
        ev(LoanEventType.DISBURSEMENT, "2024-01-20", 1_000_000.0, LoanAdjust.REDUCE_EMI),
        ev(LoanEventType.DISBURSEMENT, "2024-06-05", 500_000.0, LoanAdjust.REDUCE_EMI),
        ev(LoanEventType.INTEREST_PAID, "2024-06-05", 2_850.0),
    )

    @Test fun broken_month_is_pre_emi_then_calendar_month_emis() {
        val rows = LoanSimulator.simulate(loan, events).rows
        val pre = rows.first()
        assertEquals(LoanRowKind.PRE_EMI, pre.kind)
        assertEquals(d("2024-01-31"), pre.date)
        assertEquals(1_000_000 * 0.08 / 12 * 12 / 31, pre.interest, 0.01)   // 20–31 Jan
        val feb = rows[1]
        assertEquals(d("2024-02-10"), feb.date)
        assertEquals(1_000_000 * 0.08 / 12, feb.interest, 0.01)              // full February
    }

    @Test fun tranche_recalculates_emi_from_next_month_and_pre_emi_is_paid_separately() {
        val rows = LoanSimulator.simulate(loan, events).rows
        val june = rows.first { it.date == d("2024-06-10") }
        val july = rows.first { it.date == d("2024-07-10") }
        assertEquals(rows.first { it.date == d("2024-05-10") }.payment, june.payment, 0.0)   // June still on the old EMI
        assertEquals(Math.round(FinanceMath.emi(june.balance, 8.0, 240)).toDouble(), july.payment, 0.0)
        assertEquals(2_850.0, june.separateInterest, 0.01)
        // interest in June: whole month on the old balance + 26 days on the tranche
        val opening = rows.first { it.date == d("2024-05-10") }.balance
        assertEquals(opening * 0.08 / 12 + 500_000 * 0.08 / 12 * 26 / 30, june.interest, 0.01)
    }

    @Test fun bank_balance_resets_the_schedule() {
        val withBank = events + ev(LoanEventType.BALANCE, "2025-03-31", 1_400_000.0)
        val rows = LoanSimulator.simulate(loan, withBank).rows
        assertEquals(1_400_000.0, rows.first { it.date == d("2025-03-10") }.balance, 0.001)
        val st = LiabilityCalc.status(loan, d("2025-04-01"), withBank)
        assertEquals(1_400_000.0, st.outstanding, 0.001)
    }

    @Test fun emi_change_overrides_and_part_payment_keeps_emi() {
        val more = events + ev(LoanEventType.EMI_CHANGE, "2025-01-10", 20_000.0) + ev(LoanEventType.PART_PAYMENT, "2025-02-13", 300_000.0)
        val rows = LoanSimulator.simulate(loan, more).rows
        assertEquals(20_000.0, rows.first { it.date == d("2025-03-10") }.payment, 0.0)
        assertTrue(rows.size < 120)
    }

    @Test fun csv_round_trip() {
        val text = LoanHistoryCsv.export(loan.copy(emi = 8_364.0), events)
        val back = LoanHistoryCsv.parse(text, 9)
        assertTrue(back.errors.toString(), back.errors.isEmpty())
        assertEquals(events.map { Triple(it.type, it.date, it.value) }, back.events.map { Triple(it.type, it.date, it.value) })
        assertEquals(LoanAdjust.REDUCE_EMI, back.events[1].adjust)
        val l = back.settings.applyTo(Liability(id = 9, type = LiabilityType.HOME_LOAN, name = "x", principal = 0.0))
        assertEquals(2_000_000.0, l.principal, 0.0); assertEquals(8_364.0, l.emi!!, 0.0)
        assertTrue(l.calendarInterest); assertEquals(d("2024-02-10"), l.emiStartDate)
    }

    @Test fun csv_accepts_statement_style_dates_and_reports_bad_lines() {
        val h = LoanHistoryCsv.parse("10-MAR-2023,EMI,30000\n13-FEB-2025,PREPAYMENT,\"5,00,000\",KEEP_EMI\nnonsense line", 1)
        assertEquals(2, h.events.size)
        assertEquals(500_000.0, h.events[1].value, 0.0)
        assertEquals(1, h.errors.size)
    }
}
