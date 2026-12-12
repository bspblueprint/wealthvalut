package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.calc.ExpenseState
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.domain.sms.BillPage
import com.wealthvault.app.domain.sms.BillPaySmsParser
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Made-up consumer and account numbers. */
class BillPayTest {
    private val zone = ZoneOffset.UTC
    private fun at(m: Int, d: Int, h: Int = 10) = LocalDate.of(2026, m, d).atTime(h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val now = at(12, 5)

    private fun npci(amount: String, consumer: String = "019990012345", acct: String = "1234") =
        "Tamil Nadu Power Distribution Corporation Limited (TNPDCL) bill of INR $amount paid for Consumer Number- $consumer " +
            "from your IDFC FIRST BANK LTD account (XX$acct) using BHIM. Refer txn history for further details. " +
            "For faster payments, access your billers from My Bills section. - NPCI"

    @Test fun parses_npci_bill_payment() {
        val b = BillPaySmsParser.parse(npci("3,250.00"))!!
        assertEquals("TNPDCL", b.short)
        assertEquals(3250.0, b.amount, 0.0)
        assertEquals("2345", b.refLast4)
        assertEquals("IDFC FIRST BANK LTD", b.bank)
        assertEquals("1234", b.accountLast4)
        assertEquals(ExpenseCategory.ELECTRICITY, BillPaySmsParser.category(b))
        assertNull(BillPaySmsParser.parse("Rs.1,200.00 debited from A/c XX1234 to AAVIN"))
    }

    @Test fun no_bill_yet_creates_one_and_marks_it_paid() {
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("AX-NPCIBP", npci("3250.00"), at(11, 20))), emptyList(), emptyList(), emptyMap(), emptySet(), zone, now)
        val p = plan.txns.single()
        assertTrue(p.fromBiller)
        assertEquals("TNPDCL", p.txn.merchant)
        assertEquals(TxnCategory.ELECTRICITY, p.txn.category) // EB bill, its own category now
        val bill = p.billUpsert!!
        assertTrue(bill.id < 0)
        assertEquals(ExpenseCategory.ELECTRICITY, bill.category)
        assertEquals(ExpenseFrequency.BI_MONTHLY, bill.frequency)
        assertEquals("2345", bill.reference) // last 4 only
        assertEquals(LocalDate.of(2026, 11, 20), p.bills.single().dueDate)
        assertTrue(plan.updated.any { it.startsWith("New bill") })
        assertEquals(LocalDate.of(2027, 1, 20), ExpenseSchedule.nextDue(bill, LocalDate.of(2026, 12, 5)))
    }

    @Test fun merges_with_bank_debit_and_pays_existing_bill() {
        val bill = RecurringExpense(
            id = 9, name = "Electricity", category = ExpenseCategory.ELECTRICITY, amount = 2_000.0, frequency = ExpenseFrequency.BI_MONTHLY,
            anchorDate = LocalDate.of(2026, 9, 22), keywords = parseKeywords(ExpenseCategory.ELECTRICITY.keywords), createdOn = LocalDate.of(2026, 1, 1),
        )
        val inbox = listOf(
            SmsMessage("VM-IDFCFB", "Your A/C XXXXXXX1234 is debited by INR 2,600.00 on 20/11/26 for UPI txn 6123. Avl Bal INR 10,000.00", at(11, 20, 9)),
            SmsMessage("AX-NPCIBP", npci("2600.00"), at(11, 20, 10)),
        )
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), listOf(bill), emptyMap(), emptySet(), zone, now)
        val p = plan.txns.single() // one payment, not two
        assertFalse(p.fromBiller)
        assertEquals("TNPDCL", p.txn.merchant)
        assertEquals(9L, p.bills.first().expense.id)
        assertEquals(LocalDate.of(2026, 11, 22), p.bills.first().dueDate)
        assertEquals(2600.0, p.billUpsert!!.amount, 0.0) // next bill estimated from this one
    }

    @Test fun known_bill_with_wrong_dates_moves_to_this_cycle() {
        val bill = RecurringExpense(
            id = 9, name = "EB", category = ExpenseCategory.ELECTRICITY, amount = 2_000.0, frequency = ExpenseFrequency.BI_MONTHLY,
            anchorDate = LocalDate.of(2026, 10, 15), reference = "2345", createdOn = LocalDate.of(2026, 1, 1),
        )
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("AX-NPCIBP", npci("2100.00"), at(11, 20))), emptyList(), listOf(bill), emptyMap(), emptySet(), zone, now)
        val u = plan.txns.single().billUpsert!!
        assertEquals(9L, u.id)
        assertEquals(LocalDate.of(2026, 11, 20), u.anchorDate)
        assertEquals(2100.0, u.amount, 0.0)
        val st = ExpenseSchedule.status(u, listOf(com.wealthvault.app.domain.model.ExpensePayment(expenseId = 9, dueDate = u.anchorDate, paidOn = u.anchorDate, amount = 2100.0, source = "SMS")), LocalDate.of(2026, 12, 5))
        assertEquals(ExpenseState.PAID, st.state)
    }

    @Test fun two_payments_in_one_sync_reuse_the_new_bill() {
        val inbox = listOf(SmsMessage("AX-NPCIBP", npci("3000.00"), at(9, 20)), SmsMessage("AX-NPCIBP", npci("3400.00"), at(11, 21)))
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), emptyList(), emptyMap(), emptySet(), zone, now)
        assertEquals(2, plan.txns.size)
        val ids = plan.txns.map { it.bills.first().expense.id }
        assertEquals(ids[0], ids[1])
        assertEquals(1, plan.updated.count { it.startsWith("New bill") })
    }

    @Test fun reads_bill_status_page() {
        val page = "Service Connection Number\t09-999-123\nBill Amount (Rs.)\t1,234.00\nDue Date\t18-12-2026\nStatus\tNot Paid"
        val f = BillPage.parse(page)
        assertEquals(1234.0, f.amount!!, 0.0)
        assertEquals(LocalDate.of(2026, 12, 18), f.dueDate)
        assertEquals(LocalDate.of(2026, 12, 5), BillPage.date("05-dec-2026"))
        assertTrue(BillPage.isTnpdcl("Electricity · TNPDCL", emptyList()))
        assertFalse(BillPage.isTnpdcl("Electricity", listOf("BESCOM")))
    }
}
