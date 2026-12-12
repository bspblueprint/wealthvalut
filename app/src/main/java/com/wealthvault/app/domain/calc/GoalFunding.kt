package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.GoalLink
import com.wealthvault.app.domain.model.X
import java.time.LocalDate
import kotlin.math.pow

/** One investment working towards a goal, projected to the goal date. */
data class GoalSource(
    val assetId: Long,
    val name: String,
    /** "SIP", "FD", "RD", "PPF"… */
    val kind: String,
    /** % of this investment set aside for the goal. */
    val share: Double,
    /** Your share of its value today. */
    val now: Double,
    /** Your share of what goes into it every month (SIP, RD instalment, PPF ÷ 12, EPF contributions). */
    val monthly: Double,
    /** Growth rate used (% p.a.). */
    val rate: Double,
    /** Value at the goal date. */
    val projected: Double,
    /** How it was projected, when it isn't obvious. */
    val note: String? = null,
)

object GoalFunding {

    /** "12:100,15:50" ↔ links. */
    fun encode(links: List<GoalLink>): String = links.joinToString(",") { "${it.assetId}:${fmt(it.share)}" }

    fun decode(s: String?): List<GoalLink> = s.orEmpty().split(',').mapNotNull { part ->
        val bits = part.trim().split(':')
        val id = bits.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        GoalLink(id, (bits.getOrNull(1)?.toDoubleOrNull() ?: 100.0).coerceIn(1.0, 100.0))
    }.distinctBy { it.assetId }

    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()

    /** What goes into this investment each month, in full (before the goal's share). */
    fun monthlyIn(v: ValuedAsset, today: LocalDate): Double {
        val a = v.asset
        return when (a.type) {
            AssetType.RECURRING_DEPOSIT -> if (a.maturityDate?.isAfter(today) != false) a.extraDouble(X.INSTALLMENT) ?: 0.0 else 0.0
            AssetType.PPF -> (a.extraDouble(X.YEARLY_CONTRIBUTION) ?: 0.0) / 12.0
            AssetType.EPF -> a.extraDouble(X.MONTHLY_BASIC)?.let { basic ->
                basic * ((a.extraDouble(X.EMPLOYEE_PCT) ?: 12.0) + (a.extraDouble(X.VPF_PCT) ?: 0.0)) / 100.0 + FinanceMath.employerEpfShare(basic)
            } ?: 0.0
            else -> a.extraDouble(X.SIP_AMOUNT) ?: 0.0
        }
    }

    /** Growth rate: the deposit's own rate for FDs, RDs, PPF, EPF and bank accounts; otherwise the goal's expected return. */
    fun rateFor(v: ValuedAsset, g: Goal): Double {
        val a = v.asset
        val own = a.interestRate?.takeIf { it > 0 }
        return when {
            a.type == AssetType.BANK_ACCOUNT || a.type == AssetType.CASH -> own ?: 3.0
            a.assetClass == AssetClass.DEBT || a.type == AssetType.PPF || a.type == AssetType.EPF -> own ?: g.expectedReturn
            else -> g.expectedReturn
        }
    }

    fun kind(v: ValuedAsset, today: LocalDate): String {
        val a = v.asset
        return when {
            a.type == AssetType.FIXED_DEPOSIT -> "FD"
            a.type == AssetType.RECURRING_DEPOSIT -> "RD"
            (a.extraDouble(X.SIP_AMOUNT) ?: 0.0) > 0 -> "SIP"
            else -> a.type.shortLabel
        }
    }

    fun project(v: ValuedAsset, link: GoalLink, g: Goal, today: LocalDate): GoalSource {
        val a = v.asset
        val share = link.share / 100.0
        val months = FinanceMath.monthsBetween(today, g.targetDate).coerceAtLeast(0)
        val rate = rateFor(v, g)
        val now = v.valuation.current * share
        val monthly = monthlyIn(v, today) * share
        var note: String? = null
        // monthly money stops at an RD's maturity; it keeps growing after that
        val payMonths = if (a.type == AssetType.RECURRING_DEPOSIT && a.maturityDate != null) {
            FinanceMath.monthsBetween(today, a.maturityDate).coerceIn(0, months)
        } else months
        val r = rate / 1200.0
        val instalments = FinanceMath.sipFutureValue(monthly, rate, payMonths) * (1 + r).pow(months - payMonths)
        val projected = FinanceMath.futureValue(now, rate, months / 12.0) + instalments
        if (a.type == AssetType.FIXED_DEPOSIT && a.maturityDate != null && a.maturityDate.isBefore(g.targetDate)) {
            note = "Matures earlier; assumes you renew at the same rate"
        }
        if (a.type == AssetType.RECURRING_DEPOSIT && payMonths < months) note = "Instalments until maturity, then it keeps growing"
        return GoalSource(a.id, a.name, kind(v, today), link.share, now, monthly, rate, projected, note)
    }

    fun sources(g: Goal, assets: List<ValuedAsset>, today: LocalDate): List<GoalSource> {
        val byId = assets.associateBy { it.asset.id }
        return g.links.mapNotNull { l -> byId[l.assetId]?.let { project(it, l, g, today) } }
    }

    /** % of each investment already set aside by other goals (only over-used ones matter, but all are returned). */
    fun usedElsewhere(goals: List<Goal>, exceptGoal: Long): Map<Long, Double> =
        goals.filter { it.id != exceptGoal }.flatMap { it.links }.groupBy { it.assetId }.mapValues { (_, l) -> l.sumOf { it.share } }

    /** Investments given more than 100% across all goals. */
    fun overAllocated(goals: List<Goal>): Map<Long, Double> =
        goals.flatMap { it.links }.groupBy { it.assetId }.mapValues { (_, l) -> l.sumOf { it.share } }.filterValues { it > 100.5 }
}
