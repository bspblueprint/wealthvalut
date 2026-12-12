package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.MarketContext
import java.time.LocalDate

data class ValuedAsset(val asset: Asset, val valuation: AssetValuation)
data class ValuedLiability(val liability: Liability, val status: LiabilityStatus)

data class UpcomingEvent(
    val date: LocalDate,
    val title: String,
    val subtitle: String,
    val amount: Double?,
    val kind: UpcomingKind = UpcomingKind.OTHER,
    /** The insurance policy a premium belongs to. */
    val policyId: Long? = null,
    /** The regular bill this comes from. */
    val expenseId: Long? = null,
    /** Colour group when the kind alone doesn't say (a gold SIP vs a fund SIP). */
    val tone: PayTone? = null,
)

data class PortfolioSummary(
    val assets: List<ValuedAsset>,
    val liabilities: List<ValuedLiability>,
    val totalAssets: Double,
    val totalLiabilities: Double,
    val invested: Double,
    val byClass: Map<AssetClass, Double>,
    val unvestedEsop: Double,
    val monthlyEmi: Double,
    val retirementCorpus: Double,
    val emergencyCorpus: Double,
    val lifeCover: Double,
    val healthCover: Double,
    val annualPremium: Double,
    val monthlySip: Double,
    val upcoming: List<UpcomingEvent>,
) {
    val netWorth: Double get() = totalAssets - totalLiabilities

    /** What you could invest or rebalance: excludes your home, vehicles, EPF/PPF/NPS and meal/metro card balances. */
    val investableAssets: Double get() = Wealth.investable(assets).sumOf { it.valuation.current }

    /** Meal / metro card balances (in Cash & Bank, but not for emergencies). */
    val restrictedCash: Double get() = assets.filter { it.asset.isRestricted }.sumOf { it.valuation.current }
    val gain: Double get() = assets.sumOf { it.valuation.gain }
    val debtToAssetPct: Double get() = if (totalAssets > 0) totalLiabilities / totalAssets * 100 else 0.0

    fun emergencyMonths(monthlyExpense: Double): Double? = if (monthlyExpense > 0) emergencyCorpus / monthlyExpense else null

    companion object {
        fun build(
            assets: List<Asset>,
            liabilities: List<Liability>,
            policies: List<InsurancePolicy>,
            ctx: MarketContext,
            horizonDays: Long = 45,
            loanEvents: List<com.wealthvault.app.domain.model.LoanEvent> = emptyList(),
        ): PortfolioSummary {
            val valued = assets.map { ValuedAsset(it, Valuator.value(it, ctx)) }
            val loans = liabilities.map { l -> ValuedLiability(l, LiabilityCalc.status(l, ctx.today, loanEvents.filter { it.liabilityId == l.id })) }

            val byClass = linkedMapOf<AssetClass, Double>()
            valued.forEach { byClass.merge(it.asset.assetClass, it.valuation.current, Double::plus) }
            val insuranceCash = policies.sumOf { if (it.type.hasCashValue) it.cashValue ?: 0.0 else 0.0 }
            if (insuranceCash > 0) byClass.merge(AssetClass.INSURANCE, insuranceCash, Double::plus)

            val total = byClass.values.sum()
            val horizon = ctx.today.plusDays(horizonDays)
            fun inWindow(d: LocalDate?) = d != null && !d.isBefore(ctx.today) && !d.isAfter(horizon)

            val events = buildList<UpcomingEvent> {
                valued.forEach { va ->
                    val a = va.asset
                    if (a.type in setOf(AssetType.FIXED_DEPOSIT, AssetType.RECURRING_DEPOSIT, AssetType.SGB, AssetType.BOND) && inWindow(a.maturityDate)) {
                        add(UpcomingEvent(a.maturityDate!!, "${a.type.shortLabel} matures", a.name, Valuator.fdMaturityValue(a) ?: va.valuation.current, UpcomingKind.MATURITY))
                    }
                    if (a.type == AssetType.ESOP_RSU) {
                        Valuator.esop(a, ctx).nextVest?.takeIf { inWindow(it.date) }?.let {
                            add(UpcomingEvent(it.date, "${it.units.toLong()} units vest", a.name, it.units * Valuator.esop(a, ctx).perUnitValueInr, UpcomingKind.VEST))
                        }
                    }
                    // monthly SIPs (mutual funds, digital gold)
                    val sip = a.extraDouble(com.wealthvault.app.domain.model.X.SIP_AMOUNT) ?: 0.0
                    val sipDay = a.extra(com.wealthvault.app.domain.model.X.SIP_DAY)?.toIntOrNull()
                    if (sip > 0 && sipDay != null) {
                        var d = GoldSip.nextDate(a, ctx.today)
                        while (inWindow(d)) {
                            val gold = GoldSip.isDigitalGoldSip(a) || a.assetClass == com.wealthvault.app.domain.model.AssetClass.GOLD
                            add(UpcomingEvent(
                                d, "SIP · ${a.name}", if (GoldSip.isDigitalGoldSip(a)) "Digital gold · grams added that day" else a.type.shortLabel, sip,
                                UpcomingKind.SIP, tone = if (gold) PayTone.GOLD else PayTone.INVEST,
                            ))
                            d = GoldSip.dateIn(java.time.YearMonth.from(d).plusMonths(1), sipDay.coerceIn(1, 31))
                        }
                    }
                }
                policies.forEach { p ->
                    val name = p.policyName.ifBlank { p.type.label }
                    InsuranceDates.nextDue(p, ctx.today)?.takeIf { inWindow(it) }?.let { d ->
                        val last = p.premiumEndDate != null && InsuranceDates.premiumsLeft(p, ctx.today) == 1
                        add(UpcomingEvent(d, if (last) "Last premium · $name" else "Premium · $name", "${p.insurer} · ${p.frequency.label}", p.premium, UpcomingKind.INSURANCE, p.id))
                    }
                    p.coverEndDate?.takeIf { inWindow(it) }?.let { add(UpcomingEvent(it, "Cover ends · $name", "${p.insurer} · renew or replace", null, UpcomingKind.POLICY_END)) }
                }
                loans.forEach { vl ->
                    val day = vl.liability.emiDay ?: return@forEach
                    if (vl.status.emi <= 0 && !vl.liability.type.isRevolving) return@forEach
                    val next = nextDayOfMonth(ctx.today, day)
                    if (inWindow(next)) add(UpcomingEvent(next, if (vl.liability.type.isRevolving) "Payment due" else "EMI debit", vl.liability.name, vl.status.emi.takeIf { it > 0 } ?: vl.status.outstanding, UpcomingKind.EMI))
                }
            }.sortedBy { it.date }

            // meal / metro card balances are cash, but not for emergencies
            val restricted = valued.filter { it.asset.isRestricted }.sumOf { it.valuation.current }
            val emergency = (byClass[AssetClass.CASH] ?: 0.0) - restricted + valued.filter {
                it.asset.type == AssetType.FIXED_DEPOSIT || it.asset.type == AssetType.RECURRING_DEPOSIT ||
                    (it.asset.type == AssetType.MUTUAL_FUND && it.asset.extras["category"] == "Liquid")
            }.sumOf { it.valuation.current }

            return PortfolioSummary(
                assets = valued.sortedByDescending { it.valuation.current },
                liabilities = loans.sortedByDescending { it.status.outstanding },
                totalAssets = total,
                totalLiabilities = loans.sumOf { it.status.outstanding },
                invested = valued.sumOf { it.valuation.invested },
                byClass = byClass.filterValues { it > 0 }.toList().sortedByDescending { it.second }.toMap(),
                unvestedEsop = valued.sumOf { it.valuation.potential },
                monthlyEmi = loans.filter { !it.liability.type.isRevolving }.sumOf { it.status.emi },
                retirementCorpus = byClass[AssetClass.RETIREMENT] ?: 0.0,
                emergencyCorpus = emergency,
                lifeCover = policies.filter { it.type.isLifeCover }.sumOf { it.sumAssured },
                healthCover = policies.filter { it.type.isHealthCover }.sumOf { it.sumAssured },
                annualPremium = policies.sumOf { it.annualPremium },
                monthlySip = valued.sumOf { it.asset.extras["sipAmount"]?.toDoubleOrNull() ?: 0.0 },
                upcoming = events,
            )
        }

        fun nextDayOfMonth(today: LocalDate, day: Int): LocalDate {
            val thisMonth = today.withDayOfMonth(minOf(day, today.lengthOfMonth()))
            if (!thisMonth.isBefore(today)) return thisMonth
            val next = today.plusMonths(1)
            return next.withDayOfMonth(minOf(day, next.lengthOfMonth()))
        }
    }
}
