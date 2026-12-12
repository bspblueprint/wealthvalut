package com.wealthvault.app.domain.model

import java.time.LocalDate

/** [days] > 0: a fixed number of days (prepaid packs). [CUSTOM]: length set on the bill itself. */
enum class ExpenseFrequency(val label: String, val months: Int, val days: Int = 0) {
    MONTHLY("Monthly", 1),
    BI_MONTHLY("Every 2 months", 2),
    QUARTERLY("Quarterly", 3),
    HALF_YEARLY("Half-yearly", 6),
    YEARLY("Yearly", 12),
    DAYS_28("Every 28 days (prepaid)", 0, 28),
    DAYS_56("Every 56 days (prepaid)", 0, 56),
    DAYS_84("Every 84 days (prepaid)", 0, 84),
    DAYS_365("Every 365 days (prepaid)", 0, 365),
    CUSTOM("Custom length", 0),
}

/**
 * Categories double as templates: each carries a sensible default frequency and the words that
 * typically appear in the bank SMS for that payment (used to detect it automatically).
 */
enum class ExpenseCategory(val label: String, val defaultFrequency: ExpenseFrequency, val keywords: String) {
    HOME_LOAN("Home loan EMI", ExpenseFrequency.MONTHLY, "NACH, ECS, HOME LOAN, HOUSING"),
    LOAN_EMI("Other loan EMI", ExpenseFrequency.MONTHLY, "NACH, ECS"),
    MAINTENANCE("Home maintenance", ExpenseFrequency.MONTHLY, "MYGATE, NOBROKERHOOD, ADDA, APNACOMPLEX, MAINTENANCE, ASSOCIATION"),
    RENT("House rent", ExpenseFrequency.MONTHLY, "RENT"),
    MILK("Milk card", ExpenseFrequency.MONTHLY, "AAVIN, MILK, COUNTRY DELIGHT, MILKBASKET, HERITAGE"),
    CAR_CLEANING("Car cleaning", ExpenseFrequency.MONTHLY, "CAR WASH, CARWASH, CAR CLEAN"),
    CAN_WATER("Can water", ExpenseFrequency.MONTHLY, "WATER CAN, CAN WATER, BISLERI, AQUAFINA, KINLEY, DRINKING WATER"),
    DOMESTIC_HELP("Domestic help / cook", ExpenseFrequency.MONTHLY, ""),
    ELECTRICITY("Electricity", ExpenseFrequency.BI_MONTHLY, "TNEB, TANGEDCO, TNPDCL, BESCOM, MSEDCL, ELECTRICITY"),
    MOBILE("Mobile postpaid bill", ExpenseFrequency.MONTHLY, "AIRTEL, JIO, VODAFONE, VI POSTPAID, BSNL, POSTPAID"),
    MOBILE_PREPAID("Mobile prepaid recharge", ExpenseFrequency.DAYS_28, "JIO, AIRTEL, VODAFONE, BSNL, RECHARGE, PREPAID"),
    /** Stored name kept for compatibility; now means home broadband. */
    INTERNET_MOBILE("Internet / broadband", ExpenseFrequency.MONTHLY, "ACT FIBERNET, AIRTEL XSTREAM, AIRTEL BROADBAND, JIOFIBER, AIRFIBER, BSNL FTTH, HATHWAY, TATA PLAY FIBER, EXCITEL"),
    DTH("DTH / cable TV", ExpenseFrequency.MONTHLY, "TATA PLAY, TATASKY, AIRTEL DTH, DISH TV, D2H, SUN DIRECT, TACTV"),
    AI_SUBSCRIPTION("AI subscription", ExpenseFrequency.MONTHLY, "ANTHROPIC, CLAUDE, OPENAI, CHATGPT, GOOGLE ONE, GEMINI, PERPLEXITY, GITHUB COPILOT, CURSOR"),
    GAS("Cooking gas", ExpenseFrequency.MONTHLY, "INDANE, BHARAT GAS, HP GAS, BHARATGAS"),
    INSURANCE("Insurance premium", ExpenseFrequency.YEARLY, "INSURANCE, PREMIUM, LIC, HDFC LIFE, ICICI PRU, STAR HEALTH, NIVA BUPA, CARE HEALTH, TATA AIA, ACKO, DIGIT"),
    SCHOOL_FEES("School / day-care fees", ExpenseFrequency.QUARTERLY, "SCHOOL, FEES, DAYCARE, CRECHE"),
    PROPERTY_TAX("Property tax", ExpenseFrequency.HALF_YEARLY, "PROPERTY TAX, CORPORATION"),
    SUBSCRIPTION("OTT / other subscriptions", ExpenseFrequency.MONTHLY, "NETFLIX, HOTSTAR, PRIME, SPOTIFY, YOUTUBE"),
    OTHER("Other", ExpenseFrequency.MONTHLY, ""),
    ;

    companion object {
        /** Shown first in the "Add" sheet. */
        val featured = listOf(
            HOME_LOAN, MAINTENANCE, MILK, CAN_WATER, CAR_CLEANING, MOBILE_PREPAID, MOBILE, INTERNET_MOBILE, DTH, AI_SUBSCRIPTION, ELECTRICITY, INSURANCE,
        )
    }
}

/** Whose bill it is — lets three mobile bills from the same operator be told apart. */
val EXPENSE_PEOPLE = listOf("Self", "Wife", "Husband", "Son", "Daughter", "Mother", "Father", "Child", "Family", "Other")

data class RecurringExpense(
    val id: Long = 0,
    val name: String,
    val category: ExpenseCategory = ExpenseCategory.OTHER,
    val amount: Double,
    val frequency: ExpenseFrequency = ExpenseFrequency.MONTHLY,
    /** Any due date of the series (usually the next one); others repeat every [ExpenseFrequency.months]. */
    val anchorDate: LocalDate,
    /** Words to look for in bank SMS, e.g. "MYGATE", "AAVIN". */
    val keywords: List<String> = emptyList(),
    val accountLast4: String? = null,
    /** Whose bill (Self, Wife, Mother…). */
    val person: String = "Self",
    /** Mobile number / customer ID (any distinctive digits). If these appear in the SMS it's a certain match. */
    val reference: String? = null,
    val active: Boolean = true,
    /** Cycles due before this date are never shown as overdue. */
    val createdOn: LocalDate = LocalDate.now(),
    val notes: String = "",
    val updatedAt: Long = 0,
    /** Set when this bill is an insurance premium kept in step with that policy. */
    val policyId: Long? = null,
    /** For [ExpenseFrequency.CUSTOM]: the cycle in days, or else in months (e.g. ACT's 7-month plan). */
    val cycleDays: Int? = null,
    val cycleMonths: Int? = null,
    /** Set for a bill a family member shared from their WealthVault ("Wife"): they pay it, so it's never matched to your SMS or shown overdue. */
    val sharedBy: String? = null,
) {
    /** Cycle length in days, for day-based plans; null for month-based ones. */
    val stepDays: Int?
        get() = frequency.days.takeIf { it > 0 } ?: if (frequency == ExpenseFrequency.CUSTOM) cycleDays?.takeIf { it > 0 } else null

    /** Cycle length in months for month-based plans (0 for day-based). */
    val stepMonths: Int
        get() = when {
            stepDays != null -> 0
            frequency == ExpenseFrequency.CUSTOM -> cycleMonths?.takeIf { it > 0 } ?: 1
            else -> frequency.months
        }

    /** [d] moved by [k] cycles. */
    fun shift(d: LocalDate, k: Long): LocalDate = stepDays?.let { d.plusDays(k * it) } ?: d.plusMonths(k * stepMonths)

    /** Roughly how many months one cycle lasts. */
    val cycleInMonths: Double get() = stepDays?.let { it / 30.4375 } ?: stepMonths.toDouble()

    val cycleLabel: String
        get() = when {
            frequency != ExpenseFrequency.CUSTOM -> frequency.label
            stepDays != null -> "Every $stepDays days"
            else -> if (stepMonths == 1) "Monthly" else "Every $stepMonths months"
        }

    val monthlyEquivalent: Double get() = amount / cycleInMonths

    /** Digits used to recognise this bill in SMS (last 4 of the reference). */
    val referenceDigits: String? get() = reference?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length >= 3 }
}

data class ExpensePayment(
    val id: Long = 0,
    val expenseId: Long,
    /** The due date (cycle) this payment settles. */
    val dueDate: LocalDate,
    val paidOn: LocalDate,
    val amount: Double,
    /** "SMS" or "Manual". */
    val source: String,
    val note: String = "",
)

fun parseKeywords(text: String?): List<String> =
    text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
