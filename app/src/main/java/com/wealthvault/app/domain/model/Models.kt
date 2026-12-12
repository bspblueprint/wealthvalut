package com.wealthvault.app.domain.model

import java.time.LocalDate

data class Asset(
    val id: Long = 0,
    val type: AssetType,
    val name: String,
    val institution: String = "",
    val quantity: Double? = null,
    val avgCost: Double? = null,
    val currentPrice: Double? = null,
    val investedAmount: Double? = null,
    val currentValue: Double? = null,
    val currency: String = type.defaultCurrency,
    val fxRate: Double? = null,
    val interestRate: Double? = null,
    val startDate: LocalDate? = null,
    val maturityDate: LocalDate? = null,
    val notes: String = "",
    val extras: Map<String, String> = emptyMap(),
    val updatedAt: Long = 0,
) {
    val assetClass: AssetClass get() = type.assetClassFor(extras)
    fun extra(key: String): String? = extras[key]?.takeIf { it.isNotBlank() }
    fun extraDouble(key: String): Double? = extra(key)?.toDoubleOrNull()
    fun extraInt(key: String): Int? = extra(key)?.toDoubleOrNull()?.toInt()

    /** Meal-card / metro-card style balances: real money, but not usable in an emergency. */
    /** Meal / metro card money: your tick decides ("1" on, "0" off); untouched, a "meal card" / "prepaid card" name counts. */
    val isRestricted: Boolean
        get() = when (extra(X.RESTRICTED)) {
            "1" -> true
            "0" -> false
            else -> type == AssetType.BANK_ACCOUNT && (name.contains("meal card", true) || name.contains("prepaid card", true))
        }
}

enum class LiabilityType(val label: String, val taxNote: String? = null) {
    HOME_LOAN("Home loan", "Interest up to ₹2L under Sec 24(b) (old regime); principal under 80C"),
    CAR_LOAN("Car loan"),
    PERSONAL_LOAN("Personal loan"),
    EDUCATION_LOAN("Education loan", "Entire interest deductible under Sec 80E for 8 years (old regime)"),
    GOLD_LOAN("Gold loan"),
    LOAN_AGAINST_SECURITIES("Loan against securities"),
    TWO_WHEELER_LOAN("Two-wheeler loan"),
    CREDIT_CARD("Credit card"),
    BNPL("Pay later / consumer EMI"),
    HAND_LOAN("Borrowed from family / friends"),
    OTHER("Other liability"),
    ;

    val isRevolving: Boolean get() = this == CREDIT_CARD || this == BNPL || this == HAND_LOAN
}

data class Liability(
    val id: Long = 0,
    val type: LiabilityType,
    val name: String,
    val lender: String = "",
    val principal: Double,
    val interestRate: Double = 0.0,
    val tenureMonths: Int = 0,
    val startDate: LocalDate? = null,
    val emi: Double? = null,
    val outstandingOverride: Double? = null,
    val emiDay: Int? = null,
    val creditLimit: Double? = null,
    val notes: String = "",
    val updatedAt: Long = 0,
    /** First full EMI. Before it the borrower pays only interest (pre-EMI), e.g. under-construction homes. */
    val emiStartDate: LocalDate? = null,
    /**
     * Bank-style interest: each EMI covers its calendar month (monthly rest), and days before the
     * first month are broken-period / pre-EMI interest. False = EMI date to EMI date.
     */
    val calendarInterest: Boolean = false,
)

enum class LoanEventType(val label: String) {
    DISBURSEMENT("Disbursement"),
    PART_PAYMENT("Part payment"),
    RATE_CHANGE("Interest rate change"),
    EMI_CHANGE("EMI change"),
    /** Pre-EMI / broken-period interest or "simple interest on prepayment", paid outside the EMI. */
    INTEREST_PAID("Interest paid separately"),
    /** Principal outstanding as per the bank on a date (interest certificate, loan app). Resets the balance. */
    BALANCE("Outstanding per bank"),
}

/**
 * What the bank does after a part payment or rate change. For a disbursement, [REDUCE_EMI] means
 * "EMI on disbursed amount": the EMI is recalculated over the full tenure from the next month.
 */
enum class LoanAdjust(val label: String) {
    REDUCE_TENURE("Keep EMI, change tenure"),
    REDUCE_EMI("Change EMI, keep tenure"),
}

/**
 * A dated change on a loan. [value] is an amount (disbursement / part payment / new EMI) or an
 * annual rate in % (rate change).
 */
data class LoanEvent(
    val id: Long = 0,
    val liabilityId: Long,
    val type: LoanEventType,
    val date: LocalDate,
    val value: Double,
    val adjust: LoanAdjust = LoanAdjust.REDUCE_TENURE,
    val note: String = "",
)

enum class InsuranceType(val label: String, val hasCashValue: Boolean = false) {
    TERM_LIFE("Term life"),
    HEALTH("Health (family floater / individual)"),
    CORPORATE_HEALTH("Employer group health"),
    SUPER_TOP_UP("Super top-up health"),
    PERSONAL_ACCIDENT("Personal accident"),
    CRITICAL_ILLNESS("Critical illness"),
    ENDOWMENT("Endowment / money-back", hasCashValue = true),
    ULIP("ULIP", hasCashValue = true),
    MOTOR("Motor"),
    HOME("Home"),
    OTHER("Other"),
    ;

    val isLifeCover: Boolean get() = this == TERM_LIFE || this == ENDOWMENT || this == ULIP
    val isHealthCover: Boolean get() = this == HEALTH || this == CORPORATE_HEALTH || this == SUPER_TOP_UP || this == CRITICAL_ILLNESS
}

enum class PremiumFrequency(val label: String, val perYear: Int) {
    YEARLY("Yearly", 1), HALF_YEARLY("Half-yearly", 2), QUARTERLY("Quarterly", 4), MONTHLY("Monthly", 12), SINGLE("Single premium", 0)
}

data class InsurancePolicy(
    val id: Long = 0,
    val type: InsuranceType,
    val insurer: String,
    val policyName: String = "",
    val sumAssured: Double,
    val premium: Double = 0.0,
    val frequency: PremiumFrequency = PremiumFrequency.YEARLY,
    val startDate: LocalDate? = null,
    val nextDueDate: LocalDate? = null,
    val coverEndDate: LocalDate? = null,
    val insured: String = "",
    val nominee: String = "",
    val cashValue: Double? = null,
    val notes: String = "",
    val updatedAt: Long = 0,
    /** Last premium (end of the premium-paying term); cover may run longer, until [coverEndDate]. */
    val premiumEndDate: LocalDate? = null,
) {
    val annualPremium: Double get() = if (frequency.perYear == 0) 0.0 else premium * frequency.perYear
}

enum class GoalCategory(val label: String) {
    RETIREMENT("Retirement"), HOME("Buy a home"), EDUCATION("Child education"), MARRIAGE("Marriage"),
    EMERGENCY("Emergency fund"), CAR("Vehicle"), TRAVEL("Travel"), WEALTH("Wealth creation"), OTHER("Other")
}

data class Goal(
    val id: Long = 0,
    val name: String,
    val category: GoalCategory = GoalCategory.OTHER,
    val targetAmount: Double,
    val targetDate: LocalDate,
    val currentSaved: Double = 0.0,
    val monthlyContribution: Double = 0.0,
    val expectedReturn: Double = 12.0,
    val inflation: Double = 6.0,
    val notes: String = "",
    val updatedAt: Long = 0,
    /** Investments (SIPs, FDs, RDs, PPF, funds…) set aside for this goal. */
    val links: List<GoalLink> = emptyList(),
)

/** An investment working towards a goal; [share] % of it (e.g. half an FD). */
data class GoalLink(val assetId: Long, val share: Double = 100.0)

data class NetWorthSnapshot(
    val date: LocalDate,
    val totalAssets: Double,
    val totalLiabilities: Double,
) {
    val netWorth: Double get() = totalAssets - totalLiabilities
}

/** Market inputs that aren't stored per holding. */
data class MarketContext(
    val usdInr: Double,
    val gold24kPerGram: Double,
    val today: LocalDate = LocalDate.now(),
)
