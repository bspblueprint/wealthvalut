package com.wealthvault.app.data.loans

import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.calc.FriendLoans
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps "Loan from <friend>" liabilities in step with transactions marked Borrowed from friends /
 * Repaid to friends, whichever way they were added or changed (SMS, by hand, recategorised, deleted).
 */
@Singleton
class FriendLoanSync @Inject constructor(private val repo: FinanceRepository) {
    @OptIn(FlowPreview::class)
    suspend fun observe() {
        combine(repo.transactionsFlow, repo.liabilitiesFlow) { t, l -> t to l }
            .debounce(800)
            .collect { (txns, loans) ->
                val plan = FriendLoans.plan(txns, loans, System.currentTimeMillis())
                if (plan.isEmpty) return@collect
                plan.upserts.forEach { repo.save(it) }
                plan.deleteIds.forEach { repo.deleteLiability(it) }
            }
    }
}
