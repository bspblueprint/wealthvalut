package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.ExpenseState
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.domain.sms.DebitSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExpenseTest {
    private val today = LocalDate.of(2026, 12, 1)

    private val emi = RecurringExpense(
        id = 1, name = "Home loan EMI", category = ExpenseCategory.HOME_LOAN, amount = 43_391.0,
        anchorDate = LocalDate.of(2026, 1, 5), keywords = parseKeywords("NACH, HOME LOAN"), createdOn = LocalDate.of(2026, 1, 1),
    )
    private val maintenance = RecurringExpense(
        id = 2, name = "Maintenance", category = ExpenseCategory.MAINTENANCE, amount = 3_500.0,
        anchorDate = LocalDate.of(2026, 1, 10), keywords = parseKeywords("MYGATE"), createdOn = LocalDate.of(2026, 1, 1),
    )
    private val insurance = RecurringExpense(
        id = 3, name = "Term insurance", category = ExpenseCategory.INSURANCE, amount = 18_000.0,
        frequency = ExpenseFrequency.YEARLY, anchorDate = LocalDate.of(2026, 3, 20), keywords = parseKeywords("TATA AIA"),
        createdOn = LocalDate.of(2026, 1, 1),
    )

    @Test fun schedule_handles_month_ends() {
        val e = emi.copy(anchorDate = LocalDate.of(2026, 1, 31))
        assertEquals(LocalDate.of(2026, 2, 28), ExpenseSchedule.nextDue(e, LocalDate.of(2026, 2, 1)))
        assertEquals(LocalDate.of(2026, 3, 31), ExpenseSchedule.nextDue(e, LocalDate.of(2026, 3, 1)))
        assertEquals(LocalDate.of(2026, 11, 5), ExpenseSchedule.previousDue(emi, today))
        assertEquals(LocalDate.of(2026, 12, 5), ExpenseSchedule.nextDue(emi, today))
    }

    @Test fun unpaid_previous_cycle_is_overdue() {
        val s = ExpenseSchedule.status(maintenance, emptyList(), today)
        assertEquals(ExpenseState.OVERDUE, s.state)
        assertEquals(LocalDate.of(2026, 11, 10), s.dueDate)
    }

    @Test fun paid_previous_cycle_and_next_due_within_week_is_due_soon() {
        val p = ExpensePayment(expenseId = 1, dueDate = LocalDate.of(2026, 11, 5), paidOn = LocalDate.of(2026, 11, 5), amount = 43_391.0, source = "SMS")
        val s = ExpenseSchedule.status(emi, listOf(p), today)
        assertEquals(ExpenseState.DUE_SOON, s.state)
        assertEquals(4, s.days)
    }

    @Test fun cycles_before_tracking_started_are_not_overdue() {
        val fresh = maintenance.copy(createdOn = today)
        assertEquals(ExpenseState.UPCOMING, ExpenseSchedule.status(fresh, emptyList(), today).state)
    }

    @Test fun yearly_paid_cycle_shows_paid() {
        val p = ExpensePayment(expenseId = 3, dueDate = LocalDate.of(2026, 3, 20), paidOn = LocalDate.of(2026, 3, 18), amount = 18_000.0, source = "SMS")
        val s = ExpenseSchedule.status(insurance, listOf(p), today)
        assertEquals(ExpenseState.PAID, s.state)
        assertEquals(LocalDate.of(2027, 3, 20), s.dueDate)
    }

    @Test fun nach_emi_sms_matches_home_loan() {
        val d = DebitSmsParser.parse(
            "Your A/c XX1234 has been debited with INR 43,391.00 on 05-Dec-26 towards NACH HDFC HOME LOAN. Avl Bal INR 1,02,345.00",
            "VM-HDFCBK", LocalDate.of(2026, 12, 5),
        )!!
        assertEquals(43_391.0, d.amount, 0.0)
        assertEquals("1234", d.accountLast4)
        val m = ExpenseSchedule.match(d, listOf(emi, maintenance, insurance))!!
        assertEquals(1L, m.expense.id)
        assertEquals(LocalDate.of(2026, 12, 5), m.dueDate)
        assertTrue(m.byKeyword)
    }

    @Test fun upi_mygate_payment_matches_maintenance_even_if_paid_early() {
        val d = DebitSmsParser.parse(
            "Sent Rs.3500.00 From HDFC Bank A/C *1234 To MYGATE On 03/12/26 Ref 512345678. Not You? Call 18002586161",
            "VM-HDFCBK", LocalDate.of(2026, 12, 3),
        )!!
        assertEquals("MYGATE", d.payee)
        val m = ExpenseSchedule.match(d, listOf(emi, maintenance))!!
        assertEquals(2L, m.expense.id)
        assertEquals(LocalDate.of(2026, 12, 10), m.dueDate)
    }

    @Test fun amount_only_match_needs_close_date_and_amount() {
        val milk = RecurringExpense(id = 4, name = "Milk card", amount = 1_350.0, anchorDate = LocalDate.of(2026, 1, 2), createdOn = LocalDate.of(2026, 1, 1))
        val upi = DebitSmsParser.parse("A/C X5678 debited by 1350.00 on date 02Dec26 trf to RAMESH K Refno 4321", "AD-SBIINB", LocalDate.of(2026, 12, 2))!!
        assertEquals("RAMESH K", upi.payee)
        assertNotNull(ExpenseSchedule.match(upi, listOf(milk)))
        val far = upi.copy(date = LocalDate.of(2026, 12, 20))
        assertNull(ExpenseSchedule.match(far, listOf(milk)))
    }

    @Test fun parser_ignores_balance_amount_and_rejects_non_debits() {
        val card = DebitSmsParser.parse("Rs.999.00 spent on HDFC Bank Credit Card ending 1111 at AMAZON on 2026-12-01. Avl Lmt: Rs.1,50,000", "VM-HDFCBK", today)!!
        assertEquals(999.0, card.amount, 0.0)
        assertEquals("AMAZON", card.payee)
        assertNull(DebitSmsParser.parse("Your A/c XX1234 is credited with Rs 1,00,000 salary. Avl Bal Rs 2,00,000", "VM-HDFCBK", today))
        assertNull(DebitSmsParser.parse("Rs 500 will be debited from your a/c on 05-Dec for SIP", "VM-HDFCBK", today))
        assertNull(DebitSmsParser.parse("Txn of Rs 500 failed. Amount debited will be refunded", "VM-HDFCBK", today))
    }

    @Test fun month_summary() {
        val p = ExpensePayment(expenseId = 1, dueDate = LocalDate.of(2026, 12, 5), paidOn = LocalDate.of(2026, 12, 5), amount = 43_391.0, source = "SMS")
        val s = ExpenseSchedule.summary(listOf(emi, maintenance, insurance), listOf(p), LocalDate.of(2026, 12, 6))
        assertEquals(43_391.0 + 3_500.0, s.dueThisMonth, 0.01)
        assertEquals(43_391.0, s.paidThisMonth, 0.01)
        assertEquals(43_391.0 + 3_500.0 + 1_500.0, s.monthlyCommitment, 0.01)
        assertEquals(2, s.overdueCount) // maintenance (Nov 10) and insurance (Mar 20) have no recorded payment
    }
}

class FamilyBillsTest {
    private val day = LocalDate.of(2026, 12, 8)
    private fun bill(id: Long, person: String, amount: Double, ref: String? = null) = RecurringExpense(
        id = id, name = "Mobile bill", category = ExpenseCategory.MOBILE, person = person, amount = amount, reference = ref,
        anchorDate = LocalDate.of(2026, 1, 8), keywords = parseKeywords(ExpenseCategory.MOBILE.keywords), createdOn = LocalDate.of(2026, 1, 1),
    )
    private val me = bill(1, "Self", 599.0)
    private val wife = bill(2, "Wife", 399.0)
    private val mother = bill(3, "Mother", 349.0, ref = "+91 98400 12345")

    @Test fun same_operator_bills_split_by_amount() {
        val d = DebitSmsParser.parse("Rs.399.00 debited from A/c XX1234 for AIRTEL postpaid bill payment on 08-12-26", "VM-HDFCBK", day)!!
        assertEquals(2L, ExpenseSchedule.match(d, listOf(me, wife, mother))!!.expense.id)
    }

    @Test fun reference_digits_win_over_amount() {
        val d = DebitSmsParser.parse("Rs.399.00 paid via BBPS to Airtel for 9840012345 from A/c XX1234", "VM-HDFCBK", day)!!
        val ranked = ExpenseSchedule.matches(d, listOf(me, wife, mother))
        assertEquals(3L, ranked.first().expense.id) // mother's number in SMS even though amount equals wife's bill
        assertEquals(2L, ranked[1].expense.id)      // next candidate if mother's cycle is already paid
    }

    @Test fun ai_subscription_and_dth_categories() {
        val ai = RecurringExpense(id = 9, name = "Claude Pro", category = ExpenseCategory.AI_SUBSCRIPTION, amount = 1_999.0,
            anchorDate = LocalDate.of(2026, 1, 3), keywords = parseKeywords(ExpenseCategory.AI_SUBSCRIPTION.keywords), createdOn = LocalDate.of(2026, 1, 1))
        val card = DebitSmsParser.parse("Rs.1,999.00 spent on HDFC Bank Card ending 1111 at ANTHROPIC on 2026-12-03", "VM-HDFCBK", LocalDate.of(2026, 12, 3))!!
        assertEquals(9L, ExpenseSchedule.match(card, listOf(ai, me))!!.expense.id)
    }
}
