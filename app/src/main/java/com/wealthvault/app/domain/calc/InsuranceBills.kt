package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.PremiumFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import java.time.LocalDate
import kotlin.math.abs

/**
 * Keeps one regular bill per insurance policy, so premiums show in Bills and in Home → Upcoming at
 * their due dates, and can be ticked off from SMS like any bill. The policy is the source of truth:
 * premium, frequency and next due date are copied over; your own edits to keywords, account,
 * person and notes on the bill are kept.
 */
object InsuranceBills {

    data class Plan(val upserts: List<RecurringExpense>, val deleteIds: List<Long>) {
        val isEmpty: Boolean get() = upserts.isEmpty() && deleteIds.isEmpty()
    }

    fun frequency(f: PremiumFrequency): ExpenseFrequency? = when (f) {
        PremiumFrequency.MONTHLY -> ExpenseFrequency.MONTHLY
        PremiumFrequency.QUARTERLY -> ExpenseFrequency.QUARTERLY
        PremiumFrequency.HALF_YEARLY -> ExpenseFrequency.HALF_YEARLY
        PremiumFrequency.YEARLY -> ExpenseFrequency.YEARLY
        PremiumFrequency.SINGLE -> null
    }

    fun billName(p: InsurancePolicy) = (p.policyName.ifBlank { "${p.insurer} ${p.type.label}".trim() }) + " premium"

    fun plan(policies: List<InsurancePolicy>, expenses: List<RecurringExpense>, today: LocalDate): Plan {
        val upserts = ArrayList<RecurringExpense>()
        val claimed = HashSet<Long>()
        for (p in policies) {
            val freq = frequency(p.frequency)
            val next = InsuranceDates.nextDue(p, today)
            val linked = expenses.firstOrNull { it.policyId == p.id }
                // an insurance bill you added yourself for the same premium: link it rather than duplicate it
                ?: expenses.firstOrNull { e ->
                    e.policyId == null && e.id !in claimed && e.category == ExpenseCategory.INSURANCE &&
                        p.premium > 0 && abs(e.amount - p.premium) <= maxOf(1.0, p.premium * 0.02)
                }
            linked?.let { claimed += it.id }
            val wanted = p.premium > 0 && freq != null && next != null
            when {
                wanted && linked == null -> upserts += RecurringExpense(
                    name = billName(p), category = ExpenseCategory.INSURANCE, amount = p.premium, frequency = freq!!,
                    anchorDate = next!!, keywords = keywords(p), person = p.insured.ifBlank { "Self" },
                    createdOn = today, policyId = p.id, notes = "Kept in step with the policy in Insurance",
                )
                wanted && linked != null -> {
                    val updated = linked.copy(
                        name = billName(p), category = ExpenseCategory.INSURANCE, amount = p.premium, frequency = freq!!,
                        anchorDate = next!!, active = true, policyId = p.id,
                        keywords = linked.keywords.ifEmpty { keywords(p) },
                    )
                    if (updated != linked) upserts += updated
                }
                // premiums finished (or none): keep the bill and its history, just stop it
                !wanted && linked != null && linked.policyId == p.id && linked.active -> upserts += linked.copy(active = false)
            }
        }
        val policyIds = policies.map { it.id }.toSet()
        val orphans = expenses.filter { it.policyId != null && it.policyId !in policyIds }.map { it.id }
        return Plan(upserts, orphans)
    }

    /** Insurer name words to spot the premium debit in bank SMS (e.g. "LIC", "HDFC LIFE", "STAR HEALTH"). */
    private fun keywords(p: InsurancePolicy): List<String> {
        val ins = p.insurer.trim().uppercase()
        if (ins.isEmpty()) return emptyList()
        val short = ins.split(' ').filter { it.isNotBlank() }.take(2).joinToString(" ")
        return listOf(short).filter { it.length >= 3 }
    }
}
