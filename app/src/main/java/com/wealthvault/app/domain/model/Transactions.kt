package com.wealthvault.app.domain.model

import java.time.LocalDate

enum class TxnDirection { OUT, IN }

/**
 * How a category counts in the monthly picture. Transfers are left out of income and spending, and so is
 * DEBT: money borrowed from friends or family (not income) and paying it back (not spending), tracked as an
 * interest-free liability instead.
 */
enum class TxnKind { INCOME, SPEND, INVEST, TRANSFER, REFUND, DEBT }

enum class TxnCategory(val label: String, val kind: TxnKind) {
    // ---- income
    SALARY("Salary", TxnKind.INCOME),
    FREELANCE("Freelance", TxnKind.INCOME),
    RENTAL("Rental Income", TxnKind.INCOME),
    DIVIDEND("Dividend", TxnKind.INCOME),
    INTEREST("Interest", TxnKind.INCOME),
    BUSINESS("Business", TxnKind.INCOME),
    BONUS("Bonus", TxnKind.INCOME),
    /** Money back from selling / redeeming investments: nets against "invested", so it doesn't inflate income. */
    INVESTMENT_PROCEEDS("Investment Proceeds", TxnKind.INVEST),
    TAX_REFUND("Tax Refund", TxnKind.INCOME),
    OTHER_INCOME("Other Income", TxnKind.INCOME),
    /** Refunds, reversals, cashback, money back from a wallet: reduces spending. Set automatically from SMS. */
    REFUND("Refund / cashback", TxnKind.REFUND),

    // ---- spending
    HOME("Housing & Rent", TxnKind.SPEND),
    FOOD("Food & Dining", TxnKind.SPEND),
    GROCERIES("Groceries", TxnKind.SPEND),
    TRANSPORT("Transport", TxnKind.SPEND),
    HEALTH("Healthcare", TxnKind.SPEND),
    EDUCATION("Education", TxnKind.SPEND),
    INSURANCE("Insurance", TxnKind.SPEND),
    EMI("EMI & Loans", TxnKind.SPEND),
    LOAN_INTEREST("Loan Interest", TxnKind.SPEND),
    ENTERTAINMENT("Entertainment", TxnKind.SPEND),
    BILLS("Utilities", TxnKind.SPEND),
    SHOPPING("Shopping", TxnKind.SPEND),
    TRAVEL("Travel & Vacations", TxnKind.SPEND),
    SUBSCRIPTIONS("Subscriptions", TxnKind.SPEND),
    PERSONAL("Personal Care", TxnKind.SPEND),
    TAXES("Taxes", TxnKind.SPEND),
    CAR_CLEANING("Car Cleaning", TxnKind.SPEND),
    MILK("Milk Card", TxnKind.SPEND),
    FUEL("Petrol", TxnKind.SPEND),
    HOME_MAINTENANCE("Home Maintenance", TxnKind.SPEND),
    /** Money to your wife or husband for the household. (Stored name kept from when it was "Transfer to Wife".) */
    TRANSFER_WIFE("Transfer to spouse", TxnKind.SPEND),
    ECOMMERCE("E-commerce", TxnKind.SPEND),
    /** Money loaded into a wallet (BHIM / UPI Lite, Paytm, Amazon Pay, PhonePe …). Counted as spent when loaded,
     *  since payments from the wallet don't send bank SMS. */
    WALLET("Transfer to UPI Lite / Wallet", TxnKind.SPEND),
    CASH("Cash Withdrawal", TxnKind.SPEND),
    /** Older category, kept so earlier transactions still show; not offered for new ones. */
    FAMILY("Family & gifts", TxnKind.SPEND),
    OTHER("Other spend", TxnKind.SPEND),

    // ---- investing and transfers (left out of income and spending)
    INVESTMENT("Investment", TxnKind.INVEST),
    DIGI_GOLD("DIGI Gold", TxnKind.INVEST),
    CARD_PAYMENT("Credit Card Payment", TxnKind.TRANSFER),
    SELF_TRANSFER("Self Transfer", TxnKind.TRANSFER),

    // ---- spending, added later (kept at the end so earlier categories keep their colours)
    CAR_MAINTENANCE("Car Maintenance", TxnKind.SPEND),
    BIKE_MAINTENANCE("Bike Maintenance", TxnKind.SPEND),
    CAN_WATER("Can Water", TxnKind.SPEND),
    /** Money sent to parents or relatives that isn't a loan and won't come back. */
    FAMILY_SUPPORT("Family support", TxnKind.SPEND),
    ELECTRICITY("EB bill", TxnKind.SPEND),
    BROADBAND("Broadband", TxnKind.SPEND),
    MOBILE_RECHARGE("Mobile recharge", TxnKind.SPEND),
    GAS_BILL("Gas bill", TxnKind.SPEND),

    // ---- interest-free loans with friends / family (money in, then out): an owed amount, not income or spending
    FRIEND_BORROW("Borrowed from friends", TxnKind.DEBT),
    FRIEND_REPAY("Repaid to friends", TxnKind.DEBT),
    ;

    companion object {
        /** Offered when money comes in, in this order. */
        val incomeChoices = listOf(
            SALARY, FREELANCE, RENTAL, DIVIDEND, INTEREST, BUSINESS, BONUS, INVESTMENT_PROCEEDS, TAX_REFUND, SELF_TRANSFER, FRIEND_BORROW, OTHER_INCOME,
        )

        /** Offered when money goes out, in this order. */
        val spendChoices = listOf(
            HOME, FOOD, GROCERIES, TRANSPORT, HEALTH, EDUCATION, INSURANCE, EMI, LOAN_INTEREST, ENTERTAINMENT,
            ELECTRICITY, BROADBAND, MOBILE_RECHARGE, GAS_BILL, BILLS, SHOPPING,
            INVESTMENT, TRAVEL, SUBSCRIPTIONS, PERSONAL, CARD_PAYMENT, TAXES, CAR_CLEANING, CAR_MAINTENANCE, BIKE_MAINTENANCE, MILK, CAN_WATER, FUEL, HOME_MAINTENANCE,
            DIGI_GOLD, TRANSFER_WIFE, FAMILY_SUPPORT, ECOMMERCE, WALLET, CASH, SELF_TRANSFER, FRIEND_REPAY, OTHER,
        )
    }
}

/**
 * A category as shown and stored: a built-in one, or one you created ([custom] name). A custom
 * category rides on [base] = Other spend / Other Income for how it counts, but is listed under its
 * own name everywhere. Stored as the built-in's name, or "CUSTOM_OUT:<name>" / "CUSTOM_IN:<name>".
 */
data class Cat(val base: TxnCategory, val custom: String? = null) {
    val label: String get() = custom ?: base.label
    val kind: TxnKind get() = base.kind
    val isCustom: Boolean get() = custom != null
    val isIncome: Boolean get() = custom != null && base == TxnCategory.OTHER_INCOME
    val key: String get() = when {
        custom == null -> base.name
        base == TxnCategory.OTHER_INCOME -> CUSTOM_IN + custom
        else -> CUSTOM_OUT + custom
    }

    companion object {
        const val CUSTOM_OUT = "CUSTOM_OUT:"
        const val CUSTOM_IN = "CUSTOM_IN:"
        const val MAX_NAME = 30

        fun custom(name: String, income: Boolean) = Cat(if (income) TxnCategory.OTHER_INCOME else TxnCategory.OTHER, clean(name))

        fun clean(name: String) = name.replace(Regex("[\\r\\n|]"), " ").trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

        fun parse(key: String?): Cat? = when {
            key.isNullOrBlank() -> null
            key.startsWith(CUSTOM_OUT) -> key.removePrefix(CUSTOM_OUT).takeIf { it.isNotBlank() }?.let { custom(it, income = false) }
            key.startsWith(CUSTOM_IN) -> key.removePrefix(CUSTOM_IN).takeIf { it.isNotBlank() }?.let { custom(it, income = true) }
            else -> runCatching { Cat(TxnCategory.valueOf(key)) }.getOrNull()
        }

        /** Built-in choices for a direction, then your own categories of that type. */
        fun choices(income: Boolean, customs: List<Cat>): List<Cat> =
            (if (income) TxnCategory.incomeChoices else TxnCategory.spendChoices).map { Cat(it) } +
                customs.filter { it.isIncome == income }

        /**
         * For money received: income categories, refund, then every spend category. A credit filed under a
         * spend category is someone paying back their share (a friend's part of a bill you paid): it
         * reduces that category's spending and isn't counted as income.
         */
        fun choicesForCredit(customs: List<Cat>): List<Cat> = sections(true, customs).flatMap { it.cats }

        /**
         * The category picker, grouped the same way everywhere (bank SMS or added by you):
         * money out → Spending · Investing · Moved, not spent;
         * money in → Income · Paid back by a friend · Refund · Investing · Moved, not income.
         */
        fun sections(income: Boolean, customs: List<Cat>): List<CatSection> {
            val spend = TxnCategory.spendChoices.filter { it.kind == TxnKind.SPEND }.map { Cat(it) } + customs.filter { !it.isIncome }
            return if (!income) listOf(
                CatSection("Spending", null, spend),
                CatSection("Investing", "Counted as invested, not spent", listOf(Cat(TxnCategory.INVESTMENT), Cat(TxnCategory.DIGI_GOLD))),
                CatSection("Moved, not spent", "Between your own accounts, or paying a card bill", listOf(Cat(TxnCategory.SELF_TRANSFER), Cat(TxnCategory.CARD_PAYMENT))),
                CatSection("Paying back a friend", "Money you borrowed, interest-free. Lowers what you owe them; not spending.", listOf(Cat(TxnCategory.FRIEND_REPAY))),
            ) else listOf(
                CatSection("Income", null, TxnCategory.incomeChoices.filter { it.kind == TxnKind.INCOME }.map { Cat(it) } + customs.filter { it.isIncome }),
                CatSection("Paid back by a friend", "Their share of something you paid. Pick what it was for: it lowers that spending and isn't income.", spend),
                CatSection("Refund / cashback", "Lowers your spending", listOf(Cat(TxnCategory.REFUND))),
                CatSection("Investing", "Investments sold or redeemed", listOf(Cat(TxnCategory.INVESTMENT_PROCEEDS))),
                CatSection("Moved, not income", "From another of your own accounts", listOf(Cat(TxnCategory.SELF_TRANSFER))),
                CatSection("Borrowed from a friend", "Interest-free; added to Loans as money you owe them. Not income.", listOf(Cat(TxnCategory.FRIEND_BORROW))),
            )
        }
    }
}

/**
 * One money movement — from a bank / card SMS or added by hand. Only the amount, date, account's
 * last 4 digits and a short payee name are kept; the SMS text itself is never stored.
 */
data class Transaction(
    val id: Long = 0,
    val date: LocalDate,
    val amount: Double,
    val direction: TxnDirection,
    val category: TxnCategory,
    val merchant: String = "",
    val accountLast4: String? = null,
    val bank: String? = null,
    val source: String = SOURCE_MANUAL,
    val note: String = "",
    /** Dedupe key for SMS-imported rows (SMS time + amount + account). */
    val fingerprint: String? = null,
    val createdAt: Long = 0,
    /** Name of your own category, when it's one of those (then [category] is Other spend / Other Income). */
    val custom: String? = null,
    /** Mode, reference, balance after, time, sender: see [TxnDetails]. */
    val details: String = "",
) {
    val kind: TxnKind get() = category.kind
    val info: Map<String, String> get() = TxnDetails.decode(details)
    val cat: Cat get() = Cat(category, custom)
    fun withCat(c: Cat) = copy(category = c.base, custom = c.custom)

    companion object {
        const val SOURCE_SMS = "SMS"
        const val SOURCE_MANUAL = "MANUAL"
    }
}

/** Short, stable key for "always put this payee in that category" rules. */
fun merchantKey(merchant: String): String =
    merchant.lowercase().substringBefore('@').filter { it.isLetterOrDigit() }.take(24)

/** Money received under a spend category: someone paying back their share of that spend. */
val Transaction.isPayback: Boolean get() = direction == TxnDirection.IN && kind == TxnKind.SPEND

/** "Food · paid back" for a payback, else the category's name. */
val Transaction.categoryLabel: String get() = if (isPayback) "${cat.label} · paid back" else cat.label

/** A titled group in the category picker. */
data class CatSection(val title: String, val note: String?, val cats: List<Cat>)

/** Refund or cashback received. */
val Transaction.isRefund: Boolean get() = direction == TxnDirection.IN && kind == TxnKind.REFUND
