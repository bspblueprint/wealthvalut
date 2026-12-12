package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.AssetClass
import java.time.LocalDate

/**
 * Why money was sent abroad. Decides the TCS rate and whether it counts towards the ₹10 lakh
 * TCS-free threshold (rules from 1 April 2026: education / medical 2% above ₹10 lakh; loan-funded
 * education nil; overseas tour packages 2% from the first rupee and outside the threshold;
 * everything else, including investments and gifts, 20% above ₹10 lakh).
 */
enum class RemitPurpose(val label: String, val tcsPct: Double, val countsToThreshold: Boolean, val fromFirstRupee: Boolean = false) {
    INVESTMENT("Investment (US stocks, funds, property)", 20.0, true),
    EDUCATION("Education (self-funded)", 2.0, true),
    EDUCATION_LOAN("Education (loan-funded)", 0.0, false),
    MEDICAL("Medical treatment", 2.0, true),
    GIFT("Gift / family maintenance", 20.0, true),
    TRAVEL("Private travel", 20.0, true),
    TOUR_PACKAGE("Overseas tour package", 2.0, false, fromFirstRupee = true),
    OTHER("Other", 20.0, true),
}

data class Remittance(
    val id: Long = 0,
    val date: LocalDate,
    /** Rupees debited for the transfer itself (excluding TCS and fees). */
    val amountInr: Double,
    /** Amount received abroad, in [currency]. */
    val foreignAmount: Double? = null,
    val currency: String = "USD",
    val purpose: RemitPurpose = RemitPurpose.INVESTMENT,
    /** Bank or platform, e.g. "HDFC Bank", "Vested", "INDmoney". */
    val via: String = "",
    val tcs: Double = 0.0,
    val fees: Double = 0.0,
    val notes: String = "",
) {
    /** Rate you effectively got, ₹ per unit of [currency]. */
    val fxRate: Double? get() = foreignAmount?.takeIf { it > 0 }?.let { amountInr / it }
    val totalCost: Double get() = amountInr + fees
}

data class LrsYear(
    /** Financial year starting 1 April of this year (2026 = FY 2026-27). */
    val fyStart: Int,
    val remittances: List<Remittance>,
    val usd: Double,
    val inr: Double,
    /** Rupees that count towards the ₹10 lakh TCS-free threshold. */
    val thresholdUsed: Double,
    val tcsPaid: Double,
    val fees: Double,
) {
    val label: String get() = "FY ${fyStart}-${(fyStart + 1) % 100}"
    val usdLeft: Double get() = (Lrs.LIMIT_USD - usd).coerceAtLeast(0.0)
    val usdPct: Double get() = usd / Lrs.LIMIT_USD * 100
    val thresholdLeft: Double get() = (Lrs.TCS_THRESHOLD - thresholdUsed).coerceAtLeast(0.0)
}

/** Foreign holdings vs the money sent abroad for investing. */
data class ForeignSummary(
    val holdings: List<ValuedAsset>,
    val valueInr: Double,
    val investedInr: Double,
    val valueUsd: Double,
    /** All-time remittances for investment (rupees, incl. fees). */
    val sentForInvesting: Double,
    val tcsAllTime: Double,
) {
    val gain: Double get() = valueInr - investedInr
    /** Current value vs what actually left your bank for investing: includes currency moves and fees. */
    val gainOnMoneySent: Double? get() = sentForInvesting.takeIf { it > 0 }?.let { valueInr - it }
}

object Lrs {
    const val LIMIT_USD = 250_000.0
    const val TCS_THRESHOLD = 1_000_000.0

    fun fyStart(d: LocalDate): Int = if (d.monthValue >= 4) d.year else d.year - 1

    /** Converts to USD: the USD amount if given, else rupees at [usdInr]. */
    fun usdOf(r: Remittance, usdInr: Double): Double =
        if (r.currency.equals("USD", true) && r.foreignAmount != null) r.foreignAmount else if (usdInr > 0) r.amountInr / usdInr else 0.0

    fun year(all: List<Remittance>, fyStart: Int, usdInr: Double): LrsYear {
        val l = all.filter { fyStart(it.date) == fyStart }.sortedByDescending { it.date }
        return LrsYear(
            fyStart, l,
            usd = l.sumOf { usdOf(it, usdInr) },
            inr = l.sumOf { it.amountInr },
            thresholdUsed = l.filter { it.purpose.countsToThreshold }.sumOf { it.amountInr },
            tcsPaid = l.sumOf { it.tcs },
            fees = l.sumOf { it.fees },
        )
    }

    /** Every financial year with remittances, newest first. */
    fun years(all: List<Remittance>, usdInr: Double): List<LrsYear> =
        all.map { fyStart(it.date) }.distinct().sortedDescending().map { year(all, it, usdInr) }

    /**
     * TCS the bank should collect on a new remittance of [amount] for [purpose], given [used] rupees
     * already counted towards the ₹10 lakh threshold this financial year.
     */
    fun estimateTcs(amount: Double, purpose: RemitPurpose, used: Double): Double {
        if (amount <= 0 || purpose.tcsPct <= 0) return 0.0
        if (purpose.fromFirstRupee) return amount * purpose.tcsPct / 100
        val taxable = if (!purpose.countsToThreshold) 0.0 else (used + amount - TCS_THRESHOLD).coerceAtLeast(0.0).coerceAtMost(amount)
        return taxable * purpose.tcsPct / 100
    }

    fun foreign(assets: List<ValuedAsset>, remittances: List<Remittance>, usdInr: Double): ForeignSummary {
        val h = assets.filter { it.asset.assetClass == AssetClass.INTL_EQUITY || !it.asset.currency.equals("INR", true) }
            .sortedByDescending { it.valuation.current }
        val value = h.sumOf { it.valuation.current }
        val inv = remittances.filter { it.purpose == RemitPurpose.INVESTMENT }
        return ForeignSummary(
            holdings = h, valueInr = value, investedInr = h.sumOf { it.valuation.invested },
            valueUsd = if (usdInr > 0) value / usdInr else 0.0,
            sentForInvesting = inv.sumOf { it.totalCost },
            tcsAllTime = remittances.sumOf { it.tcs },
        )
    }
}
