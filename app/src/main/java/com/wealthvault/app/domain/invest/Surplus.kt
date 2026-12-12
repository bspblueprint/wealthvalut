package com.wealthvault.app.domain.invest

import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.MonthFlow
import com.wealthvault.app.domain.model.Transaction
import java.time.LocalDate
import java.time.YearMonth

/**
 * Trial Invest tab: what's left each month after spending and the investing you already do.
 * Worked out from the Money tab's transactions (SMS + manual entries), over the last complete months.
 */
data class Surplus(
    /** The months used, oldest first (only months that have income). */
    val months: List<MonthFlow>,
    val avgIncome: Double,
    val avgSpend: Double,
    /** SIPs, Zerodha, NPS… already going out each month (the Money tab's "Invested"). */
    val avgInvested: Double,
) {
    /** Income − spending − what you already invest. Can be negative. */
    val monthly: Double get() = avgIncome - avgSpend - avgInvested
    val pctOfIncome: Double? get() = if (avgIncome > 0) monthly / avgIncome * 100 else null
}

object SurplusCalc {

    /** Average over up to [n] complete months before [today] that have income; null if there are none. */
    fun compute(txns: List<Transaction>, today: LocalDate, n: Int = 3): Surplus? {
        val current = YearMonth.from(today)
        val months = (n downTo 1).map { CashFlow.month(txns, current.minusMonths(it.toLong())) }.filter { it.income > 0 }
        if (months.isEmpty()) return null
        val k = months.size.toDouble()
        return Surplus(
            months = months,
            avgIncome = months.sumOf { it.income } / k,
            avgSpend = months.sumOf { it.spend } / k,
            avgInvested = months.sumOf { it.invested } / k,
        )
    }
}
