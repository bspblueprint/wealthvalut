package com.wealthvault.app.domain.calc

import com.wealthvault.app.core.format.Money
import java.util.Locale

enum class HealthArea { EMERGENCY, LIFE_COVER, HEALTH_COVER, LOANS, GOALS }

data class HealthAlert(val area: HealthArea, val message: String)

/** The slow-moving "am I safe?" numbers: shown in Wealth → Insights, and on Home only when something needs attention. */
data class HealthReport(
    val emergencyMonths: Double? = null,
    /** True when the monthly expense behind [emergencyMonths] is your average SMS spend, not a figure you set. */
    val expenseFromSms: Boolean = false,
    /** Average monthly income over the last 3 complete months, from transactions; null if none. */
    val monthlyIncome: Double? = null,
    val lifeCover: Double = 0.0,
    val healthCover: Double = 0.0,
    val monthlyEmi: Double = 0.0,
    val debtToAssetPct: Double = 0.0,
    val retirementCorpus: Double = 0.0,
    val monthlySip: Double = 0.0,
    val invested: Double = 0.0,
    val gain: Double = 0.0,
    val goalsOnTrack: Int = 0,
    val goalsTotal: Int = 0,
    val unvestedEsop: Double = 0.0,
    val hasAssets: Boolean = false,
) {
    val emiToIncomePct: Double? get() = monthlyIncome?.takeIf { it > 0 }?.let { monthlyEmi / it * 100 }
    val lifeCoverMultiple: Double? get() = monthlyIncome?.takeIf { it > 0 }?.let { lifeCover / (it * 12) }
    val alerts: List<HealthAlert> get() = Health.alerts(this)
}

object Health {
    const val EMERGENCY_MONTHS = 6.0
    const val LIFE_COVER_MULTIPLE = 10.0
    const val MIN_HEALTH_COVER = 500_000.0
    const val MAX_EMI_PCT = 40.0
    const val MAX_DEBT_TO_ASSET_PCT = 40.0

    fun report(s: PortfolioSummary, monthlyExpense: Double, expenseFromSms: Boolean, monthlyIncome: Double?, goalsOnTrack: Int, goalsTotal: Int) =
        HealthReport(
            emergencyMonths = s.emergencyMonths(monthlyExpense), expenseFromSms = expenseFromSms, monthlyIncome = monthlyIncome,
            lifeCover = s.lifeCover, healthCover = s.healthCover, monthlyEmi = s.monthlyEmi, debtToAssetPct = s.debtToAssetPct,
            retirementCorpus = s.retirementCorpus, monthlySip = s.monthlySip, invested = s.invested, gain = s.gain,
            goalsOnTrack = goalsOnTrack, goalsTotal = goalsTotal, unvestedEsop = s.unvestedEsop, hasAssets = s.assets.isNotEmpty(),
        )

    /** Things worth acting on, most important first. Nothing until there's some data to judge by. */
    fun alerts(r: HealthReport): List<HealthAlert> = buildList {
        if (!r.hasAssets) return@buildList
        r.emergencyMonths?.takeIf { it < EMERGENCY_MONTHS }?.let {
            add(HealthAlert(HealthArea.EMERGENCY, "Emergency fund covers only ${fmt(it)} months of expenses (aim for 6)"))
        }
        when {
            r.lifeCover <= 0 -> add(HealthAlert(HealthArea.LIFE_COVER, "No life cover recorded"))
            (r.lifeCoverMultiple ?: Double.MAX_VALUE) < LIFE_COVER_MULTIPLE ->
                add(HealthAlert(HealthArea.LIFE_COVER, "Life cover is ${fmt(r.lifeCoverMultiple!!)}× your yearly income (aim for 10×)"))
        }
        when {
            r.healthCover <= 0 -> add(HealthAlert(HealthArea.HEALTH_COVER, "No health insurance recorded"))
            r.healthCover < MIN_HEALTH_COVER -> add(HealthAlert(HealthArea.HEALTH_COVER, "Health cover is below ${Money.compact(MIN_HEALTH_COVER)}"))
        }
        val emiPct = r.emiToIncomePct
        when {
            emiPct != null && emiPct > MAX_EMI_PCT -> add(HealthAlert(HealthArea.LOANS, "EMIs take ${emiPct.toInt()}% of your monthly income (keep under 40%)"))
            r.debtToAssetPct > MAX_DEBT_TO_ASSET_PCT -> add(HealthAlert(HealthArea.LOANS, "Loans are ${r.debtToAssetPct.toInt()}% of your assets"))
        }
        if (r.goalsTotal > 0 && r.goalsOnTrack < r.goalsTotal) {
            val behind = r.goalsTotal - r.goalsOnTrack
            add(HealthAlert(HealthArea.GOALS, "$behind of ${r.goalsTotal} goals ${if (behind == 1) "is" else "are"} behind"))
        }
    }

    private fun fmt(v: Double) = String.format(Locale.ENGLISH, "%.1f", v)
}
