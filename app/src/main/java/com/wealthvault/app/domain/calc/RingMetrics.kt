package com.wealthvault.app.domain.calc

/**
 * The three activity-style rings shown on the home-screen widget.
 *
 *  • Outer (green) – **Owned**: net worth as a share of total assets.
 *  • Middle (red)  – **Owed**: liabilities as a share of total assets.
 *  • Inner (cyan)  – **Loans repaid** (principal repaid across EMI loans); with no EMI loans it shows
 *                    **Emergency fund** progress towards 6 months of expenses, or is hidden.
 */
data class Ring(val label: String, val fraction: Double, val caption: String)

data class RingMetrics(
    val netWorth: Double,
    val totalAssets: Double,
    val totalLiabilities: Double,
    val rings: List<Ring>,
) {
    companion object {
        fun from(s: PortfolioSummary, monthlyExpense: Double): RingMetrics {
            val assets = s.totalAssets
            fun share(v: Double) = if (assets > 0) (v / assets).coerceIn(0.0, 1.0) else 0.0
            val owned = share(s.netWorth.coerceAtLeast(0.0))
            val owed = if (assets > 0) (s.totalLiabilities / assets).coerceIn(0.0, 1.0) else if (s.totalLiabilities > 0) 1.0 else 0.0

            val rings = mutableListOf(
                Ring("Owned", owned, pct(owned)),
                Ring("Owed", owed, pct(owed)),
            )
            val emiLoans = s.liabilities.filter { !it.liability.type.isRevolving && it.liability.tenureMonths > 0 && it.liability.principal > 0 }
            if (emiLoans.isNotEmpty()) {
                val principal = emiLoans.sumOf { it.liability.principal }
                val repaid = emiLoans.sumOf { (it.liability.principal - it.status.outstanding).coerceAtLeast(0.0) }
                val f = (repaid / principal).coerceIn(0.0, 1.0)
                rings += Ring("Loans repaid", f, pct(f))
            } else {
                s.emergencyMonths(monthlyExpense)?.let { months ->
                    rings += Ring("Emergency fund", (months / 6.0).coerceIn(0.0, 1.0), String.format(java.util.Locale.US, "%.1f mo", months))
                }
            }
            return RingMetrics(s.netWorth, s.totalAssets, s.totalLiabilities, rings)
        }

        private fun pct(f: Double) = "${Math.round(f * 100)}%"
    }
}
