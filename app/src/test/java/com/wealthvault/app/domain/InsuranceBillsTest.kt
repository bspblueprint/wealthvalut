package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.InsuranceBills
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Made-up policies. */
class InsuranceBillsTest {
    private val today = LocalDate.of(2026, 12, 5)
    private val term = InsurancePolicy(7, InsuranceType.TERM_LIFE, "Test Life", "Term plan", 1e7, 12_000.0, PremiumFrequency.YEARLY, null, LocalDate.of(2025, 12, 20), null)
    private val health = InsurancePolicy(8, InsuranceType.HEALTH, "Star Health", "Family floater", 1e6, 6_250.0, PremiumFrequency.QUARTERLY, null, LocalDate.of(2026, 10, 15), null)

    @Test fun each_premium_gets_a_bill_at_its_due_date() {
        val plan = InsuranceBills.plan(listOf(term, health), emptyList(), today)
        assertEquals(2, plan.upserts.size)
        val t = plan.upserts.first { it.policyId == 7L }
        assertEquals("Term plan premium", t.name)
        assertEquals(ExpenseCategory.INSURANCE, t.category)
        assertEquals(ExpenseFrequency.YEARLY, t.frequency)
        assertEquals(LocalDate.of(2026, 12, 20), t.anchorDate) // rolled forward from last year
        assertEquals(12_000.0, t.amount, 0.0)
        assertEquals(listOf("TEST LIFE"), t.keywords)
        val h = plan.upserts.first { it.policyId == 8L }
        assertEquals(ExpenseFrequency.QUARTERLY, h.frequency)
        assertEquals(LocalDate.of(2027, 1, 15), h.anchorDate)
    }

    @Test fun existing_bill_is_linked_updated_and_not_duplicated() {
        val mine = RecurringExpense(id = 3, name = "LIC term", category = ExpenseCategory.INSURANCE, amount = 12_000.0,
            frequency = ExpenseFrequency.YEARLY, anchorDate = LocalDate.of(2026, 12, 18), keywords = listOf("LIC"), accountLast4 = "4321")
        val plan = InsuranceBills.plan(listOf(term), listOf(mine), today)
        val e = plan.upserts.single()
        assertEquals(3L, e.id)
        assertEquals(7L, e.policyId)
        assertEquals(LocalDate.of(2026, 12, 20), e.anchorDate)
        assertEquals(listOf("LIC"), e.keywords) // your SMS words are kept
        assertEquals("4321", e.accountLast4)
        // already in step: nothing to do
        assertTrue(InsuranceBills.plan(listOf(term), listOf(e), today).isEmpty)
    }

    @Test fun premium_change_flows_to_the_bill_and_finished_or_deleted_policies_stop() {
        val linked = InsuranceBills.plan(listOf(term), emptyList(), today).upserts.single().copy(id = 11)
        val raised = InsuranceBills.plan(listOf(term.copy(premium = 13_500.0)), listOf(linked), today).upserts.single()
        assertEquals(13_500.0, raised.amount, 0.0)
        val done = InsuranceBills.plan(listOf(term.copy(premiumEndDate = LocalDate.of(2025, 12, 20))), listOf(linked), today).upserts.single()
        assertFalse(done.active)
        assertEquals(listOf(11L), InsuranceBills.plan(emptyList(), listOf(linked), today).deleteIds)
    }

    @Test fun upcoming_shows_the_premium_once_from_the_bill_and_hides_it_once_paid() {
        val bill = InsuranceBills.plan(listOf(term), emptyList(), today).upserts.single().copy(id = 11)
        val premiumEvent = UpcomingEvent(LocalDate.of(2026, 12, 20), "Premium · Term plan", "Test Life · Yearly", 12_000.0, UpcomingKind.INSURANCE, 7)
        val list = Upcoming.build(listOf(premiumEvent), listOf(bill), emptyList(), today)
        assertEquals(listOf("Term plan premium"), list.map { it.title })
        assertEquals(LocalDate.of(2026, 12, 20), list.single().date)
        assertEquals(UpcomingKind.INSURANCE, list.single().kind)
        val paid = ExpensePayment(expenseId = 11, dueDate = LocalDate.of(2026, 12, 20), paidOn = LocalDate.of(2026, 12, 6), amount = 12_000.0, source = "SMS")
        assertTrue(Upcoming.build(listOf(premiumEvent), listOf(bill), listOf(paid), today).isEmpty())
    }
}
