package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.MarketContext
import com.wealthvault.app.domain.model.ValuationMethod
import com.wealthvault.app.domain.model.X
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.pow

data class AssetValuation(
    /** Value counted in net worth, in INR. */
    val current: Double,
    /** Cost basis in INR. */
    val invested: Double,
    /** Unvested ESOP/RSU value — shown, but not counted in net worth. */
    val potential: Double = 0.0,
    val cagr: Double? = null,
) {
    val gain: Double get() = current - invested
    val gainPct: Double? get() = if (invested > 0) gain / invested * 100 else null
}

data class VestEvent(val date: LocalDate, val units: Double, val cumulative: Double)

data class EsopStatus(
    val schedule: List<VestEvent>,
    val vested: Double,
    val unvested: Double,
    val exercised: Double,
    val held: Double,
    val perUnitValueInr: Double,
    val nextVest: VestEvent?,
    val isRsu: Boolean,
)

object Valuator {

    fun purityFactor(purity: String?): Double = when (purity) {
        "24K" -> 0.999
        "18K" -> 0.75
        else -> 0.916 // 22K
    }

    private fun fx(a: Asset, ctx: MarketContext): Double = if (a.currency == "USD") (a.fxRate ?: ctx.usdInr) else 1.0

    fun value(a: Asset, ctx: MarketContext): AssetValuation {
        val v = when (a.type.method) {
            ValuationMethod.MARKET -> market(a, ctx)
            ValuationMethod.BALANCE -> balance(a, ctx)
            ValuationMethod.UNITS_OR_BALANCE -> {
                val q = a.quantity; val p = a.currentPrice
                if (q != null && p != null && q > 0 && p > 0) {
                    val cur = q * p
                    AssetValuation(cur, a.investedAmount ?: cur)
                } else balance(a, ctx)
            }
            ValuationMethod.FIXED_DEPOSIT -> fixedDeposit(a, ctx)
            ValuationMethod.RECURRING_DEPOSIT -> recurring(a, ctx)
            ValuationMethod.ESOP -> esop(a, ctx).let { s ->
                AssetValuation(current = s.held * s.perUnitValueInr, invested = 0.0, potential = s.unvested * s.perUnitValueInr)
            }
        }
        val years = a.startDate?.let { FinanceMath.yearsBetween(it, ctx.today) } ?: 0.0
        return v.copy(cagr = FinanceMath.cagr(v.invested, v.current, years))
    }

    private fun market(a: Asset, ctx: MarketContext): AssetValuation {
        val qty = a.quantity ?: 0.0
        val isGold = a.type == AssetType.GOLD_PHYSICAL || a.type == AssetType.SGB ||
            (a.type == AssetType.GOLD_ETF && a.extra(X.GOLD_KIND) == com.wealthvault.app.domain.calc.GoldSip.DIGITAL)
        val digital = a.type == AssetType.GOLD_ETF && a.extra(X.GOLD_KIND) == com.wealthvault.app.domain.calc.GoldSip.DIGITAL
        // digital gold is worth what you'd get selling it: the market rate less the platform's spread (GST paid isn't refunded)
        val market = if (!isGold) null else if (digital) ctx.gold24kPerGram * (1 - GoldSip.SELL_SPREAD) else ctx.gold24kPerGram
        val price = a.currentPrice ?: market ?: a.avgCost ?: 0.0
        val fxNow = fx(a, ctx)
        return if (a.type == AssetType.GOLD_PHYSICAL) {
            val current = qty * price * purityFactor(a.extra(X.PURITY))
            AssetValuation(current, a.investedAmount ?: current)
        } else {
            val current = qty * price * fxNow
            val buyFx = if (a.currency == "USD") a.extraDouble(X.BUY_FX) ?: fxNow else 1.0
            val invested = a.investedAmount ?: (qty * (a.avgCost ?: price) * buyFx)
            AssetValuation(current, invested)
        }
    }

    private fun balance(a: Asset, ctx: MarketContext): AssetValuation {
        if (a.type == AssetType.VEHICLE && a.currentValue == null) {
            val cost = a.investedAmount ?: 0.0
            val years = a.startDate?.let { FinanceMath.yearsBetween(it, ctx.today) }?.coerceAtLeast(0.0) ?: 0.0
            val dep = (a.extraDouble(X.DEPRECIATION) ?: 15.0) / 100
            return AssetValuation(cost * (1 - dep).pow(years), cost)
        }
        val share = if (a.type == AssetType.REAL_ESTATE) (a.extraDouble(X.OWNERSHIP_PCT) ?: 100.0) / 100 else 1.0
        val current = (a.currentValue ?: a.investedAmount ?: 0.0) * share
        val invested = (a.investedAmount ?: a.currentValue ?: 0.0) * share
        return AssetValuation(current, invested)
    }

    private fun fixedDeposit(a: Asset, ctx: MarketContext): AssetValuation {
        val p = a.investedAmount ?: 0.0
        val start = a.startDate ?: return AssetValuation(p, p)
        val end = a.maturityDate?.let { if (it.isBefore(ctx.today)) it else ctx.today } ?: ctx.today
        if (a.extra(X.PAYOUT) == "Interest payout") return AssetValuation(p, p)
        val years = FinanceMath.yearsBetween(start, end).coerceAtLeast(0.0)
        return AssetValuation(FinanceMath.depositValue(p, a.interestRate ?: 0.0, years, FinanceMath.compoundingPerYear(a.extra(X.COMPOUNDING))), p)
    }

    fun fdMaturityValue(a: Asset): Double? {
        val p = a.investedAmount ?: return null
        val s = a.startDate ?: return null
        val m = a.maturityDate ?: return null
        if (a.extra(X.PAYOUT) == "Interest payout") return p
        return FinanceMath.depositValue(p, a.interestRate ?: 0.0, FinanceMath.yearsBetween(s, m), FinanceMath.compoundingPerYear(a.extra(X.COMPOUNDING)))
    }

    private fun recurring(a: Asset, ctx: MarketContext): AssetValuation {
        val inst = a.extraDouble(X.INSTALLMENT) ?: 0.0
        val start = a.startDate
        val end = a.maturityDate?.let { if (it.isBefore(ctx.today)) it else ctx.today } ?: ctx.today
        val paidMonths = start?.let { FinanceMath.monthsBetween(it, end) + 1 }?.coerceAtLeast(0) ?: 0
        val invested = inst * paidMonths
        val current = a.currentValue ?: start?.let { FinanceMath.recurringDepositValue(inst, a.interestRate ?: 0.0, it, end) } ?: invested
        return AssetValuation(current, invested)
    }

    // ------------------------------------------------------------------ ESOP / RSU

    fun vestingSchedule(total: Double, grant: LocalDate, cliffMonths: Int, vestingMonths: Int, frequencyMonths: Int): List<VestEvent> {
        if (total <= 0) return emptyList()
        val v = vestingMonths.coerceAtLeast(1)
        val freq = frequencyMonths.coerceIn(1, v)
        val cliff = cliffMonths.coerceIn(0, v)
        val months = sortedSetOf<Int>()
        if (cliff > 0) months += cliff
        var m = freq
        while (m < v) { if (m > cliff) months += m; m += freq }
        months += v
        val events = mutableListOf<VestEvent>()
        var prev = 0.0
        for (month in months) {
            val cumulative = if (month >= v) total else floor(total * month / v)
            val units = cumulative - prev
            if (units > 0) events += VestEvent(grant.plusMonths(month.toLong()), units, cumulative)
            prev = cumulative
        }
        return events
    }

    fun esop(a: Asset, ctx: MarketContext): EsopStatus {
        val total = a.quantity ?: 0.0
        val grant = a.startDate ?: ctx.today
        val schedule = vestingSchedule(
            total, grant,
            a.extraInt(X.CLIFF_MONTHS) ?: 12,
            a.extraInt(X.VESTING_MONTHS) ?: 48,
            a.extraInt(X.VEST_FREQUENCY) ?: 3,
        )
        val vested = schedule.lastOrNull { !it.date.isAfter(ctx.today) }?.cumulative ?: 0.0
        val exercised = (a.extraDouble(X.EXERCISED_UNITS) ?: 0.0).coerceIn(0.0, vested)
        val isRsu = a.extra(X.GRANT_TYPE) == "RSU"
        val fmv = a.currentPrice ?: 0.0
        val strike = if (isRsu) 0.0 else (a.avgCost ?: 0.0)
        val perUnit = (fmv - strike).coerceAtLeast(0.0) * fx(a, ctx)
        return EsopStatus(
            schedule = schedule,
            vested = vested,
            unvested = total - vested,
            exercised = exercised,
            held = vested - exercised,
            perUnitValueInr = perUnit,
            nextVest = schedule.firstOrNull { it.date.isAfter(ctx.today) },
            isRsu = isRsu,
        )
    }
}

// ---------------------------------------------------------------------- liabilities

data class LiabilityStatus(
    val outstanding: Double,
    val emi: Double,
    val paidMonths: Int,
    val remainingMonths: Int?,
    val interestRemaining: Double,
    val payoffDate: LocalDate?,
    val principalRepaidPct: Double,
    /** Disbursed so far (≤ sanctioned for under-construction loans). */
    val disbursed: Double = 0.0,
    /** Rate in force today. */
    val currentRate: Double = 0.0,
    /** True when the outstanding comes from the lender statement rather than the schedule. */
    val usingStatement: Boolean = false,
    /** Calculated outstanding (shown next to the statement figure when they differ). */
    val calculatedOutstanding: Double = 0.0,
)

object LiabilityCalc {
    fun status(l: Liability, today: LocalDate = LocalDate.now(), events: List<com.wealthvault.app.domain.model.LoanEvent> = emptyList()): LiabilityStatus {
        if (l.type.isRevolving || l.tenureMonths <= 0 || l.startDate == null) {
            val out = l.outstandingOverride ?: l.principal
            val emi = l.emi ?: 0.0
            return LiabilityStatus(out, emi, 0, null, 0.0, null, 0.0, disbursed = l.principal, currentRate = l.interestRate)
        }
        val proj = LoanSimulator.simulate(l, events)
        val past = proj.rows.filter { !it.date.isAfter(today) }
        val future = proj.rows.filter { it.date.isAfter(today) }
        val lastPast = past.lastOrNull()

        // events after the last instalment but on/before today (e.g. a part payment last week)
        val mine = events.filter { it.liabilityId == l.id || it.liabilityId == 0L }
        val since = lastPast?.date ?: l.startDate.minusDays(1)
        val disbursements = mine.filter { it.type == com.wealthvault.app.domain.model.LoanEventType.DISBURSEMENT }
        val disbursedToDate = if (disbursements.isEmpty()) l.principal else disbursements.filter { !it.date.isAfter(today) }.sumOf { it.value }
        val recentIn = disbursements.filter { it.date.isAfter(since) && !it.date.isAfter(today) }.sumOf { it.value }
        val recentOut = mine.filter { it.type == com.wealthvault.app.domain.model.LoanEventType.PART_PAYMENT && it.date.isAfter(since) && !it.date.isAfter(today) }.sumOf { it.value }
        val recentCheckpoint = mine.filter {
            it.type == com.wealthvault.app.domain.model.LoanEventType.BALANCE && it.date.isAfter(since) && !it.date.isAfter(today)
        }.maxByOrNull { it.date }
        val calculated = when {
            recentCheckpoint != null -> {
                // bank's figure, plus anything that happened after it
                val after = { t: com.wealthvault.app.domain.model.LoanEventType ->
                    mine.filter { it.type == t && it.date.isAfter(recentCheckpoint.date) && !it.date.isAfter(today) }.sumOf { it.value }
                }
                (recentCheckpoint.value + after(com.wealthvault.app.domain.model.LoanEventType.DISBURSEMENT) -
                    after(com.wealthvault.app.domain.model.LoanEventType.PART_PAYMENT)).coerceAtLeast(0.0)
            }
            lastPast != null -> (lastPast.balance + recentIn - recentOut).coerceAtLeast(0.0)
            else -> (disbursedToDate - recentOut + 0.0).coerceAtLeast(0.0)
        }

        val currentRate = mine.filter { it.type == com.wealthvault.app.domain.model.LoanEventType.RATE_CHANGE && !it.date.isAfter(today) }
            .maxByOrNull { it.date }?.value ?: l.interestRate
        val emiNow = future.firstOrNull { it.kind == LoanRowKind.EMI }?.payment ?: past.lastOrNull { it.kind == LoanRowKind.EMI }?.payment ?: 0.0
        val paid = past.count { it.kind == LoanRowKind.EMI }

        val override = l.outstandingOverride
        return if (override != null) {
            val remaining = FinanceMath.monthsToRepay(override, currentRate, emiNow)
            LiabilityStatus(
                outstanding = override, emi = if (override <= 0) 0.0 else emiNow, paidMonths = paid, remainingMonths = remaining,
                interestRemaining = remaining?.let { FinanceMath.totalInterest(override, currentRate, emiNow, it) } ?: 0.0,
                payoffDate = remaining?.let { today.withDayOfMonth(1).plusMonths(it.toLong()) },
                principalRepaidPct = if (disbursedToDate > 0) ((disbursedToDate - override) / disbursedToDate * 100).coerceIn(0.0, 100.0) else 0.0,
                disbursed = disbursedToDate, currentRate = currentRate, usingStatement = true, calculatedOutstanding = calculated,
            )
        } else {
            LiabilityStatus(
                outstanding = calculated,
                emi = if (calculated <= 0) 0.0 else emiNow,
                paidMonths = paid,
                remainingMonths = future.count { it.kind == LoanRowKind.EMI },
                interestRemaining = future.sumOf { it.interest },
                payoffDate = proj.rows.lastOrNull()?.date,
                principalRepaidPct = if (disbursedToDate > 0) ((disbursedToDate - calculated) / disbursedToDate * 100).coerceIn(0.0, 100.0) else 0.0,
                disbursed = disbursedToDate, currentRate = currentRate, calculatedOutstanding = calculated,
            )
        }
    }

    /** Interest and months saved by all part payments recorded so far (and planned). */
    fun partPaymentSavings(l: Liability, events: List<com.wealthvault.app.domain.model.LoanEvent>): Pair<Double, Int>? {
        if (events.none { it.type == com.wealthvault.app.domain.model.LoanEventType.PART_PAYMENT }) return null
        val with = LoanSimulator.simulate(l, events)
        val without = LoanSimulator.simulate(l, events, includePartPayments = false)
        return (without.totalInterest - with.totalInterest) to (without.emiRows().size - with.emiRows().size)
    }
}

// ---------------------------------------------------------------------- goals

data class GoalStatus(
    val inflatedTarget: Double,
    val projected: Double,
    /** Monthly SIP needed on top of your savings and linked investments (compare with the goal's own monthly amount). */
    val requiredSip: Double,
    val monthsLeft: Int,
    val onTrack: Boolean,
    /** Linked investments, each projected to the goal date. */
    val sources: List<GoalSource> = emptyList(),
    /** Target minus projected (0 when on track). */
    val shortfall: Double = 0.0,
    /** Extra monthly SIP, or one-time amount today, that closes the shortfall. */
    val extraSip: Double = 0.0,
    val lumpSumToday: Double = 0.0,
    /** When the current plan reaches the (inflation-adjusted) target; null if not within 50 years. */
    val reachDate: LocalDate? = null,
) {
    val progress: Double get() = if (inflatedTarget > 0) (projected / inflatedTarget).coerceIn(0.0, 1.0) else 1.0
    val linkedNow: Double get() = sources.sumOf { it.now }
    val linkedMonthly: Double get() = sources.sumOf { it.monthly }
}

object GoalCalc {
    /** [assets] are needed for goals with linked investments; without them only the goal's own numbers count. */
    fun status(g: Goal, today: LocalDate = LocalDate.now(), assets: List<ValuedAsset> = emptyList()): GoalStatus {
        val months = FinanceMath.monthsBetween(today, g.targetDate).coerceAtLeast(0)
        val years = months / 12.0
        val target = FinanceMath.futureValue(g.targetAmount, g.inflation, years)
        val sources = GoalFunding.sources(g, assets, today)
        val fvSaved = FinanceMath.futureValue(g.currentSaved, g.expectedReturn, years) + sources.sumOf { it.projected }
        val projected = fvSaved + FinanceMath.sipFutureValue(g.monthlyContribution, g.expectedReturn, months)
        val gap = (target - fvSaved).coerceAtLeast(0.0)
        val required = FinanceMath.requiredSip(gap, g.expectedReturn, months)
        val shortfall = (target - projected).coerceAtLeast(0.0)
        return GoalStatus(
            target, projected, required, months, projected >= target * 0.98,
            sources = sources,
            shortfall = shortfall,
            extraSip = FinanceMath.requiredSip(shortfall, g.expectedReturn, months),
            lumpSumToday = if (shortfall > 0) shortfall / (1 + g.expectedReturn / 100.0).pow(years) else 0.0,
            reachDate = reachDate(g, today, assets),
        )
    }

    /** First month-end at which the plan (savings, linked investments, monthly SIP) covers the inflation-adjusted target. */
    fun reachDate(g: Goal, today: LocalDate, assets: List<ValuedAsset>): LocalDate? {
        if (g.targetAmount <= 0) return today
        for (m in 0..600) {
            val d = today.plusMonths(m.toLong())
            val probe = g.copy(targetDate = d)
            val years = m / 12.0
            val target = FinanceMath.futureValue(g.targetAmount, g.inflation, years)
            val have = FinanceMath.futureValue(g.currentSaved, g.expectedReturn, years) +
                GoalFunding.sources(probe, assets, today).sumOf { it.projected } +
                FinanceMath.sipFutureValue(g.monthlyContribution, g.expectedReturn, m)
            if (have >= target * 0.98) return d
        }
        return null
    }
}
