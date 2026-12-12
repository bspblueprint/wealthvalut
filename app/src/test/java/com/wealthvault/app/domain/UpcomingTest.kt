package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.InsuranceDates
import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.UpcomingKind
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.PremiumFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UpcomingTest {
    private val today = LocalDate.of(2026, 12, 5)
    private fun policy(next: LocalDate?, freq: PremiumFrequency = PremiumFrequency.YEARLY, lastPremium: LocalDate? = null, coverEnd: LocalDate? = null) =
        InsurancePolicy(1, InsuranceType.TERM_LIFE, "Test Life", "Term plan", 1e7, 12_000.0, freq, null, next, coverEnd, premiumEndDate = lastPremium)

    @Test fun past_due_date_rolls_forward() {
        assertEquals(LocalDate.of(2027, 3, 1), InsuranceDates.nextDue(policy(LocalDate.of(2025, 3, 1)), today))
        assertEquals(LocalDate.of(2026, 12, 20), InsuranceDates.nextDue(policy(LocalDate.of(2026, 9, 20), PremiumFrequency.QUARTERLY), today))
        assertEquals(today, InsuranceDates.nextDue(policy(today), today))
    }

    @Test fun no_premium_after_the_paying_term() {
        assertNull(InsuranceDates.nextDue(policy(LocalDate.of(2026, 3, 1), lastPremium = LocalDate.of(2026, 3, 1)), today))
        assertEquals(3, InsuranceDates.premiumsLeft(policy(LocalDate.of(2027, 3, 1), lastPremium = LocalDate.of(2029, 3, 1)), today))
        assertNull(InsuranceDates.premiumsLeft(policy(LocalDate.of(2027, 3, 1)), today))
        assertNull(InsuranceDates.nextDue(policy(LocalDate.of(2025, 1, 1), PremiumFrequency.SINGLE), today))
    }

    private fun bill(id: Long, name: String, cat: ExpenseCategory, amount: Double, anchor: LocalDate, freq: ExpenseFrequency = ExpenseFrequency.MONTHLY) =
        RecurringExpense(id = id, name = name, category = cat, amount = amount, frequency = freq, anchorDate = anchor, createdOn = LocalDate.of(2026, 1, 1))

    @Test fun next_45_days_mixes_bills_and_portfolio_events() {
        val dth = bill(1, "Tata Play", ExpenseCategory.DTH, 350.0, LocalDate.of(2026, 1, 10))
        val net = bill(2, "ACT Fibernet", ExpenseCategory.INTERNET_MOBILE, 999.0, LocalDate.of(2026, 1, 3))
        val ins = bill(3, "Health insurance", ExpenseCategory.INSURANCE, 25_000.0, LocalDate.of(2026, 1, 2), ExpenseFrequency.YEARLY)
        val emi = UpcomingEvent(LocalDate.of(2026, 12, 7), "EMI debit", "HDFC Home Loan", 18_219.0, UpcomingKind.EMI)
        val paidDth = ExpensePayment(expenseId = 1, dueDate = LocalDate.of(2026, 12, 10), paidOn = LocalDate.of(2026, 12, 4), amount = 350.0, source = "SMS")

        val list = Upcoming.build(listOf(emi), listOf(dth, net, ins), listOf(paidDth), today)
        // December DTH is paid, so the next one is 10 Jan; internet on 3 Jan; insurance on 2 Jan
        assertEquals(LocalDate.of(2026, 12, 7), list.first().date)
        assertTrue(list.any { it.title == "Tata Play" && it.date == LocalDate.of(2027, 1, 10) })
        assertTrue(list.none { it.title == "Tata Play" && it.date == LocalDate.of(2026, 12, 10) })
        assertTrue(list.any { it.title == "ACT Fibernet" && it.date == LocalDate.of(2027, 1, 3) && it.kind == UpcomingKind.INTERNET })
        assertTrue(list.any { it.title == "Health insurance" && it.kind == UpcomingKind.INSURANCE })
        assertTrue(list.all { !it.date.isAfter(today.plusDays(45)) })
        assertEquals(list.sortedBy { it.date }, list)
    }

    @Test fun a_bill_that_repeats_a_premium_is_shown_once() {
        val premium = UpcomingEvent(LocalDate.of(2026, 12, 20), "Premium · Term plan", "Test Life", 12_000.0, UpcomingKind.INSURANCE)
        val bill = bill(9, "Term insurance", ExpenseCategory.INSURANCE, 12_000.0, LocalDate.of(2025, 12, 21), ExpenseFrequency.YEARLY)
        val list = Upcoming.build(listOf(premium), listOf(bill), emptyList(), today)
        assertEquals(1, list.size)
        // the bill is kept: it's the one that knows when it's been paid
        assertEquals("Term insurance", list.single().title)
        assertEquals(9L, list.single().expenseId)
    }

    @Test fun when_labels() {
        assertEquals("Today", Upcoming.whenLabel(today, today))
        assertEquals("Tomorrow", Upcoming.whenLabel(today.plusDays(1), today))
        assertEquals("in 12 days", Upcoming.whenLabel(today.plusDays(12), today))
    }
}
