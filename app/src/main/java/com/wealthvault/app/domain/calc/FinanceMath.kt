package com.wealthvault.app.domain.calc

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow

/** Pure, side-effect-free financial formulas. All rates are annual percentages (e.g. 8.25). */
object FinanceMath {

    fun yearsBetween(from: LocalDate, to: LocalDate): Double = ChronoUnit.DAYS.between(from, to) / 365.25

    fun monthsBetween(from: LocalDate, to: LocalDate): Int =
        ChronoUnit.MONTHS.between(from.withDayOfMonth(1), to.withDayOfMonth(1)).toInt()

    // ------------------------------------------------------------------ loans

    /** Reducing-balance EMI. */
    fun emi(principal: Double, annualRatePct: Double, months: Int): Double {
        if (months <= 0) return 0.0
        val r = annualRatePct / 1200.0
        if (r == 0.0) return principal / months
        val f = (1 + r).pow(months)
        return principal * r * f / (f - 1)
    }

    /** Balance left after [paid] EMIs. */
    fun outstandingAfter(principal: Double, annualRatePct: Double, emi: Double, paid: Int): Double {
        if (paid <= 0) return principal
        val r = annualRatePct / 1200.0
        val bal = if (r == 0.0) principal - emi * paid
        else principal * (1 + r).pow(paid) - emi * ((1 + r).pow(paid) - 1) / r
        return bal.coerceAtLeast(0.0)
    }

    /** Months needed to repay [balance] with a fixed [emi]; null if the EMI doesn't cover interest. */
    fun monthsToRepay(balance: Double, annualRatePct: Double, emi: Double): Int? {
        if (balance <= 0.0) return 0
        if (emi <= 0.0) return null
        val r = annualRatePct / 1200.0
        if (r == 0.0) return ceil(balance / emi).toInt()
        if (emi <= balance * r) return null
        return ceil(-ln(1 - balance * r / emi) / ln(1 + r) - 1e-6).toInt()
    }

    data class AmortRow(val month: Int, val emi: Double, val interest: Double, val principal: Double, val balance: Double)

    fun amortization(principal: Double, annualRatePct: Double, emi: Double, months: Int): List<AmortRow> {
        val r = annualRatePct / 1200.0
        var bal = principal
        val rows = ArrayList<AmortRow>(months)
        for (m in 1..months) {
            if (bal <= 0.005) break
            val interest = bal * r
            val pay = minOf(emi, bal + interest)
            val princ = pay - interest
            bal = (bal - princ).coerceAtLeast(0.0)
            rows += AmortRow(m, pay, interest, princ, bal)
        }
        return rows
    }

    data class PrepaymentImpact(val monthsSaved: Int, val interestSaved: Double, val newMonths: Int)

    /** Effect of a one-time part-prepayment when the bank keeps the EMI and reduces tenure. */
    fun prepaymentImpact(balance: Double, annualRatePct: Double, emi: Double, lumpSum: Double): PrepaymentImpact? {
        val before = monthsToRepay(balance, annualRatePct, emi) ?: return null
        val newBal = (balance - lumpSum).coerceAtLeast(0.0)
        val after = monthsToRepay(newBal, annualRatePct, emi) ?: return null
        val interestBefore = totalInterest(balance, annualRatePct, emi, before)
        val interestAfter = totalInterest(newBal, annualRatePct, emi, after)
        return PrepaymentImpact(before - after, interestBefore - interestAfter, after)
    }

    fun totalInterest(balance: Double, annualRatePct: Double, emi: Double, months: Int): Double =
        amortization(balance, annualRatePct, emi, months).sumOf { it.interest }

    // ------------------------------------------------------------------ deposits

    fun compoundingPerYear(label: String?): Int = when (label) {
        "Monthly" -> 12
        "Half-yearly" -> 2
        "Yearly" -> 1
        "Simple" -> 0
        else -> 4 // Indian banks compound quarterly by default
    }

    /** Value of a deposit of [principal] held for [years]. n = 0 means simple interest. */
    fun depositValue(principal: Double, annualRatePct: Double, years: Double, n: Int): Double {
        if (years <= 0) return principal
        val r = annualRatePct / 100.0
        return if (n == 0) principal * (1 + r * years) else principal * (1 + r / n).pow(n * years)
    }

    /** Recurring deposit: each instalment compounds quarterly until [asOf]. */
    fun recurringDepositValue(installment: Double, annualRatePct: Double, start: LocalDate, asOf: LocalDate): Double {
        val months = monthsBetween(start, asOf) + 1
        if (months <= 0) return 0.0
        var total = 0.0
        for (i in 0 until months) {
            val heldYears = (months - i) / 12.0
            total += depositValue(installment, annualRatePct, heldYears, 4)
        }
        return total
    }

    // ------------------------------------------------------------------ growth

    fun futureValue(present: Double, annualRatePct: Double, years: Double): Double =
        present * (1 + annualRatePct / 100.0).pow(years)

    /** FV of a monthly SIP paid at the start of each month. */
    fun sipFutureValue(monthly: Double, annualRatePct: Double, months: Int): Double {
        if (months <= 0 || monthly <= 0) return 0.0
        val r = annualRatePct / 1200.0
        if (r == 0.0) return monthly * months
        return monthly * (((1 + r).pow(months) - 1) / r) * (1 + r)
    }

    /** Monthly SIP needed to accumulate [target] in [months]. */
    fun requiredSip(target: Double, annualRatePct: Double, months: Int): Double {
        if (target <= 0) return 0.0
        if (months <= 0) return target
        val r = annualRatePct / 1200.0
        if (r == 0.0) return target / months
        return target * r / (((1 + r).pow(months) - 1) * (1 + r))
    }

    /** Compound annual growth rate in %, only meaningful for holding periods of a year or more. */
    fun cagr(invested: Double, current: Double, years: Double): Double? {
        if (invested <= 0 || current <= 0 || years < 1.0) return null
        return ((current / invested).pow(1 / years) - 1) * 100
    }

    // ------------------------------------------------------------------ retirement

    data class EpfProjection(val corpus: Double, val years: Int, val totalContribution: Double, val employerEpfMonthly: Double, val employeeMonthly: Double)

    /**
     * EPF projection with the statutory split: the employer's 12% goes to EPS up to 8.33% of
     * a ₹15,000 wage ceiling (₹1,250/month) and the remainder to EPF. Interest is accrued monthly
     * on the running balance and credited yearly, matching EPFO's method.
     */
    fun epfProjection(
        balance: Double,
        monthlyBasic: Double,
        annualRatePct: Double,
        years: Int,
        employeePct: Double = 12.0,
        vpfPct: Double = 0.0,
        salaryGrowthPct: Double = 0.0,
    ): EpfProjection {
        var bal = balance
        var basic = monthlyBasic
        var contributed = 0.0
        val r = annualRatePct / 1200.0
        val firstEmployee = monthlyBasic * (employeePct + vpfPct) / 100
        val firstEmployer = employerEpfShare(monthlyBasic)
        repeat(years.coerceAtLeast(0)) {
            var yearInterest = 0.0
            repeat(12) {
                val contribution = basic * (employeePct + vpfPct) / 100 + employerEpfShare(basic)
                bal += contribution
                contributed += contribution
                yearInterest += bal * r
            }
            bal += yearInterest
            basic *= 1 + salaryGrowthPct / 100
        }
        return EpfProjection(bal, years, contributed, firstEmployer, firstEmployee)
    }

    fun employerEpfShare(monthlyBasic: Double): Double {
        val toEps = minOf(monthlyBasic, 15_000.0) * 0.0833
        return (monthlyBasic * 0.12 - toEps).coerceAtLeast(0.0)
    }

    /** PPF: yearly deposit at the start of each FY, compounding annually until maturity. */
    fun ppfMaturity(balance: Double, yearlyDeposit: Double, annualRatePct: Double, yearsLeft: Int): Double {
        var bal = balance
        val r = annualRatePct / 100.0
        repeat(yearsLeft.coerceAtLeast(0)) { bal = (bal + yearlyDeposit) * (1 + r) }
        return bal
    }
}
