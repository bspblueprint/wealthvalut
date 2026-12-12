package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.X
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/**
 * Tax estimates for the financial year (Apr–Mar), under the Income-tax Act, 2025, in force from 1 April 2026.
 * Section numbers changed under the new Act but the amounts didn't:
 *  • equity LTCG (held over 12 months) 12.5% above ₹1.25 lakh a year; STCG 20%,
 *  • old regime only: Sec 123 (was 80C) up to ₹1.5 lakh, Sec 126 (was 80D) health premiums,
 *    home-loan interest on a self-occupied home up to ₹2 lakh.
 * These are estimates to plan with, not a tax computation.
 */
object Tax {
    const val LTCG_EXEMPT = 125_000.0
    const val LTCG_RATE = 0.125
    const val STCG_RATE = 0.20
    const val SEC123_LIMIT = 150_000.0
    const val SEC126_SELF = 25_000.0
    const val SEC126_SENIOR = 50_000.0
    const val HOME_INTEREST_LIMIT = 200_000.0
    const val LONG_TERM_MONTHS = 12L

    fun fy(today: LocalDate): Period = Periods.fy(Periods.fyStart(today))

    // ------------------------------------------------------------------ capital gains

    data class EquityGain(val name: String, val gain: Double, val longTerm: Boolean?, val since: LocalDate?)

    data class GainsSummary(
        val rows: List<EquityGain>,
        val longTerm: Double,
        val shortTerm: Double,
        /** Holdings without a purchase date (can't tell long from short term). */
        val unknown: Double,
    ) {
        /** Long-term gain you could book this FY without tax (₹1.25 lakh a year, before gains already booked). */
        val taxFreeRoom: Double get() = min(max(longTerm, 0.0), LTCG_EXEMPT)
        /** Tax if everything were sold today (losses set off within each kind; approximate). */
        val taxIfSoldNow: Double get() = max(longTerm - LTCG_EXEMPT, 0.0) * LTCG_RATE + max(shortTerm, 0.0) * STCG_RATE
    }

    /** Equity shares and equity-oriented funds count as "equity" for these rates (debt funds are taxed at slab). */
    fun isEquity(v: ValuedAsset): Boolean {
        val a = v.asset
        return when (a.type) {
            AssetType.INDIAN_STOCK -> true
            AssetType.MUTUAL_FUND -> a.extra(X.MF_CATEGORY) in setOf(null, "Equity", "ELSS", "Index") && a.assetClass == AssetClass.EQUITY
            else -> false
        }
    }

    fun unrealisedGains(assets: List<ValuedAsset>, today: LocalDate): GainsSummary {
        val rows = assets.filter(::isEquity).filter { it.valuation.invested > 0 }.map { v ->
            val since = v.asset.startDate
            EquityGain(v.asset.name, v.valuation.gain, since?.let { !it.isAfter(today.minusMonths(LONG_TERM_MONTHS)) }, since)
        }.sortedByDescending { it.gain }
        return GainsSummary(
            rows,
            longTerm = rows.filter { it.longTerm == true }.sumOf { it.gain },
            shortTerm = rows.filter { it.longTerm == false }.sumOf { it.gain },
            unknown = rows.filter { it.longTerm == null }.sumOf { it.gain },
        )
    }

    // ------------------------------------------------------------------ old-regime deductions

    data class Item(val label: String, val amount: Double)

    data class Deductions(
        val sec123: List<Item>,
        val sec126: List<Item>,
        val homeInterest: Double,
        val homePrincipal: Double,
    ) {
        val sec123Total: Double get() = sec123.sumOf { it.amount }
        val sec123Used: Double get() = min(sec123Total, SEC123_LIMIT)
        val sec123Room: Double get() = max(SEC123_LIMIT - sec123Total, 0.0)
        val sec126Total: Double get() = sec126.sumOf { it.amount }
        val homeInterestAllowed: Double get() = min(homeInterest, HOME_INTEREST_LIMIT)
    }

    /**
     * Estimated for the FY from what's in the app: life premiums, PPF / ELSS / EPF contributions, home-loan principal
     * (Sec 123); health premiums you pay yourself (Sec 126, ₹25k limit, ₹50k for senior citizens); home-loan interest.
     */
    fun deductions(
        assets: List<ValuedAsset>,
        policies: List<InsurancePolicy>,
        homeLoanFy: Pair<Double, Double>?,
    ): Deductions {
        val s123 = ArrayList<Item>()
        val life = policies.filter { it.type.isLifeCover }.sumOf { it.annualPremium }
        if (life > 0) s123 += Item("Life insurance premiums", life)
        assets.filter { it.asset.type == AssetType.PPF }.sumOf { it.asset.extraDouble(X.YEARLY_CONTRIBUTION) ?: 0.0 }
            .takeIf { it > 0 }?.let { s123 += Item("PPF deposits (planned)", min(it, SEC123_LIMIT)) }
        assets.filter { it.asset.type == AssetType.MUTUAL_FUND && it.asset.extra(X.MF_CATEGORY) == "ELSS" }
            .sumOf { (it.asset.extraDouble(X.SIP_AMOUNT) ?: 0.0) * 12 }.takeIf { it > 0 }?.let { s123 += Item("ELSS SIPs (12 months)", it) }
        assets.filter { it.asset.type == AssetType.EPF }.sumOf { v ->
            val basic = v.asset.extraDouble(X.MONTHLY_BASIC) ?: 0.0
            basic * ((v.asset.extraDouble(X.EMPLOYEE_PCT) ?: 12.0) + (v.asset.extraDouble(X.VPF_PCT) ?: 0.0)) / 100 * 12
        }.takeIf { it > 0 }?.let { s123 += Item("EPF + VPF (your share)", it) }
        homeLoanFy?.second?.takeIf { it > 0 }?.let { s123 += Item("Home-loan principal", it) }

        val s126 = policies.filter {
            it.type.isHealthCover && it.type != InsuranceType.CORPORATE_HEALTH
        }.sumOf { it.annualPremium }.takeIf { it > 0 }?.let { listOf(Item("Health insurance premiums", it)) } ?: emptyList()

        return Deductions(s123, s126, homeLoanFy?.first ?: 0.0, homeLoanFy?.second ?: 0.0)
    }

    /** Interest and principal (incl. part payments) of a loan's rows falling in [fy]. */
    fun loanSplit(rows: List<LoanRow>, fy: Period): Pair<Double, Double> {
        val inFy = rows.filter { it.date in fy }
        return inFy.sumOf { it.interest + it.separateInterest } to inFy.sumOf { it.principal + it.prepayment }
    }
}

/**
 * Prepay the home loan, or invest the same lump sum? Compared at the loan's original end date:
 *  • prepay: the loan closes earlier; the EMIs you no longer pay are invested each month until then,
 *  • invest: the lump sum grows at the expected return for the whole remaining tenure.
 * Gains are taxed as equity LTCG (12.5%). In the old regime the extra interest you'd pay by not prepaying
 * is partly deductible (up to ₹2 lakh a year), which is credited to "invest".
 */
object PrepayVsInvest {
    data class Result(
        val months: Int,
        val monthsSaved: Int,
        val interestSaved: Double,
        val prepayValue: Double,
        val investValue: Double,
        /** Loan rate after the tax benefit, % p.a. */
        val effectiveLoanRate: Double,
        /** Expected return at which both come out equal; null if it can't be found below 30%. */
        val breakEvenReturn: Double?,
    ) {
        val prepayWins: Boolean get() = prepayValue >= investValue
        val difference: Double get() = kotlin.math.abs(prepayValue - investValue)
    }

    fun compare(
        outstanding: Double, ratePct: Double, emi: Double, lumpSum: Double, expectedReturnPct: Double,
        oldRegime: Boolean, slabPct: Double, yearlyInterest: Double,
    ): Result? {
        if (lumpSum <= 0 || outstanding <= 0 || emi <= 0) return null
        val impact = FinanceMath.prepaymentImpact(outstanding, ratePct, emi, min(lumpSum, outstanding)) ?: return null
        val months = impact.newMonths + impact.monthsSaved
        // the deduction only helps while yearly interest stays under the ₹2 lakh cap
        val deductibleShare = if (!oldRegime) 0.0 else if (yearlyInterest <= 0) 1.0 else min(1.0, Tax.HOME_INTEREST_LIMIT / yearlyInterest)
        val taxBack = slabPct / 100 * deductibleShare
        fun values(ret: Double): Pair<Double, Double> {
            val freed = impact.monthsSaved
            val sipFv = FinanceMath.sipFutureValue(emi, ret, freed)
            val sipPaid = emi * freed
            val prepay = sipPaid + max(sipFv - sipPaid, 0.0) * (1 - Tax.LTCG_RATE)
            val fv = FinanceMath.futureValue(lumpSum, ret, months / 12.0)
            val invest = lumpSum + max(fv - lumpSum, 0.0) * (1 - Tax.LTCG_RATE) + impact.interestSaved * taxBack
            return prepay to invest
        }
        val (p, i) = values(expectedReturnPct)
        var lo = 0.0; var hi = 30.0
        val breakEven = if (values(hi).let { it.second < it.first }) null else {
            repeat(50) { val mid = (lo + hi) / 2; val (a, b) = values(mid); if (b < a) lo = mid else hi = mid }
            (lo + hi) / 2
        }
        return Result(months, impact.monthsSaved, impact.interestSaved, p, i, ratePct * (1 - taxBack), breakEven)
    }
}

/** How fresh a holding's value is: shown as "as of …" and flagged when old. */
data class Freshness(val label: String, val stale: Boolean, val estimated: Boolean)

object Fresh {
    private val NAV_FMT = java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yyyy", java.util.Locale.ENGLISH)
    private val SHORT = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)

    fun of(a: com.wealthvault.app.domain.model.Asset, today: LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Freshness? {
        val updated = a.updatedAt.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        fun label(d: LocalDate) = if (d == today) "today" else if (d == today.minusDays(1)) "yesterday" else d.format(SHORT)
        val market = a.type.method == com.wealthvault.app.domain.model.ValuationMethod.MARKET
        return when {
            market && a.currentPrice == null -> Freshness(if (a.type == AssetType.GOLD_PHYSICAL || a.type == AssetType.SGB || a.type == AssetType.GOLD_ETF) "at today's gold rate" else "at cost — no price yet", false, true)
            market -> {
                val nav = a.extra(X.NAV_DATE)?.let { runCatching { LocalDate.parse(it, NAV_FMT) }.getOrNull() }
                val d = nav ?: updated ?: return null
                // markets close at weekends and holidays: 4 days of grace
                Freshness("price as of ${label(d)}", d.isBefore(today.minusDays(4)), false)
            }
            a.type in setOf(AssetType.FIXED_DEPOSIT, AssetType.RECURRING_DEPOSIT) -> Freshness("calculated today", false, true)
            a.type == AssetType.VEHICLE || a.type == AssetType.REAL_ESTATE -> Freshness("estimate" + (updated?.let { " · ${label(it)}" } ?: ""), updated?.isBefore(today.minusMonths(12)) == true, true)
            a.extra(X.BALANCE_EST) == "1" && updated != null ->
                Freshness("worked out from transactions · ${label(updated)}", updated.isBefore(today.minusDays(45)), true)
            updated != null -> {
                val limit = when (a.type) { AssetType.BANK_ACCOUNT, AssetType.CASH -> 45L; else -> 120L }
                Freshness("updated ${label(updated)}", updated.isBefore(today.minusDays(limit)), false)
            }
            else -> null
        }
    }
}
