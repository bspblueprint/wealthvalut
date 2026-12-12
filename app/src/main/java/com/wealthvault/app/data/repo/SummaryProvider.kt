package com.wealthvault.app.data.repo

import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.domain.calc.PortfolioSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Live, fully valued view of the portfolio shared by Home, Portfolio and Loans screens. */
@Singleton
class SummaryProvider @Inject constructor(repo: FinanceRepository, settings: SettingsStore) {
    val summary: Flow<PortfolioSummary> = combine(
        repo.assetsFlow, repo.liabilitiesFlow, repo.insuranceFlow, settings.settings, repo.loanEventsFlow,
    ) { assets, loans, policies, s, events ->
        PortfolioSummary.build(assets, loans, policies, s.market.copy(today = LocalDate.now()), loanEvents = events)
    }.flowOn(Dispatchers.Default)
}

/** Emergency fund, cover, loan load and goals, for Wealth → Insights and the Home alert line. */
@Singleton
class HealthProvider @Inject constructor(summaryProvider: SummaryProvider, repo: FinanceRepository, settings: SettingsStore) {
    val report: Flow<com.wealthvault.app.domain.calc.HealthReport> = combine(
        summaryProvider.summary, settings.settings, repo.goalsFlow, repo.transactionsFlow,
    ) { s, st, goals, txns ->
        val today = LocalDate.now()
        val avgSpend = if (st.monthlyExpense > 0) null else com.wealthvault.app.domain.calc.CashFlow.averageMonthlySpend(txns, today)
        com.wealthvault.app.domain.calc.Health.report(
            s,
            monthlyExpense = if (st.monthlyExpense > 0) st.monthlyExpense else avgSpend ?: 0.0,
            expenseFromSms = avgSpend != null,
            monthlyIncome = com.wealthvault.app.domain.calc.CashFlow.averageMonthlyIncome(txns, today),
            goalsOnTrack = goals.count { com.wealthvault.app.domain.calc.GoalCalc.status(it, today, s.assets).onTrack },
            goalsTotal = goals.size,
        )
    }.flowOn(Dispatchers.Default)
}
