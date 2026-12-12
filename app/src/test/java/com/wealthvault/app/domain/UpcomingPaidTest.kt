package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.UpcomingKind
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A paid bill must leave the upcoming list (widget, Home, reminders). Made-up amounts. */
class UpcomingPaidTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val emiDue = LocalDate.of(2026, 12, 10)
    private val loanEmi = UpcomingEvent(emiDue, "EMI debit", "Home loan", 25_000.0, UpcomingKind.EMI)
    private val emiBill = RecurringExpense(
        id = 3, name = "Home loan EMI", category = ExpenseCategory.HOME_LOAN, amount = 25_000.0,
        anchorDate = LocalDate.of(2026, 1, 10), createdOn = LocalDate.of(2026, 1, 1),
    )

    @Test fun emi_bill_paid_by_sms_leaves_the_list() {
        val before = Upcoming.build(listOf(loanEmi), listOf(emiBill), emptyList(), today)
        assertEquals(1, before.count { it.date == emiDue }) // shown once, not twice
        val paid = listOf(ExpensePayment(expenseId = 3, dueDate = emiDue, paidOn = today, amount = 25_000.0, source = "SMS"))
        val after = Upcoming.build(listOf(loanEmi), listOf(emiBill), paid, today)
        assertTrue(after.none { it.date == emiDue }) // the loan's own EMI line doesn't linger either
        assertTrue(after.any { it.date == LocalDate.of(2027, 1, 10) }) // next month's is still there
    }

    @Test fun loan_emi_without_a_bill_goes_once_debited() {
        val debit = Transaction(id = 1, date = today, amount = 25_000.0, direction = TxnDirection.OUT, category = TxnCategory.OTHER, merchant = "ACH debit")
        assertEquals(1, Upcoming.build(listOf(loanEmi), emptyList(), emptyList(), today).size)
        assertEquals(0, Upcoming.build(listOf(loanEmi), emptyList(), emptyList(), today, txns = listOf(debit)).size)
        // a different amount, or a debit long before, doesn't count
        assertEquals(1, Upcoming.build(listOf(loanEmi), emptyList(), emptyList(), today, txns = listOf(debit.copy(amount = 12_000.0))).size)
        assertEquals(1, Upcoming.build(listOf(loanEmi), emptyList(), emptyList(), today, txns = listOf(debit.copy(date = today.minusDays(20)))).size)
    }
}
