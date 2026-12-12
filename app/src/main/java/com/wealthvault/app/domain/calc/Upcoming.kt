package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.PremiumFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What an upcoming item is, for its icon and grouping. */
enum class UpcomingKind { BILL, SUBSCRIPTION, INTERNET, INSURANCE, POLICY_END, EMI, MATURITY, VEST, SIP, OTHER }

/**
 * How an upcoming item is coloured: money spent (bills, loan EMIs, premiums), money invested (SIPs, deposits),
 * gold (gold SIPs), money coming in (an FD maturing, shares vesting), or a date to note (cover ends).
 */
enum class PayTone { SPEND, INVEST, GOLD, INCOMING, INFO }

/** Insurance dates that move on by themselves. */
object InsuranceDates {

    /**
     * The next premium on or after [today]: the stored next-due date, rolled forward by the premium
     * frequency if it has passed. Null when there's no date, it's a single-premium policy that's already
     * paid, or the premium-paying term has ended ([InsurancePolicy.premiumEndDate]).
     */
    fun nextDue(p: InsurancePolicy, today: LocalDate): LocalDate? {
        var d = p.nextDueDate ?: return null
        if (p.frequency == PremiumFrequency.SINGLE || p.frequency.perYear == 0) return d.takeIf { !it.isBefore(today) }
        val step = (12 / p.frequency.perYear).toLong()
        var guard = 0
        while (d.isBefore(today) && guard++ < 1200) d = d.plusMonths(step)
        p.premiumEndDate?.let { if (d.isAfter(it)) return null }
        p.coverEndDate?.let { if (d.isAfter(it)) return null }
        return d
    }

    /** Premiums still to pay from [today] to the end of the premium-paying term (null if open-ended). */
    fun premiumsLeft(p: InsurancePolicy, today: LocalDate): Int? {
        val end = p.premiumEndDate ?: return null
        val first = nextDue(p, today) ?: return 0
        if (p.frequency.perYear == 0) return 1
        val step = (12 / p.frequency.perYear).toLong()
        var n = 0; var d = first
        while (!d.isAfter(end) && n < 1200) { n++; d = d.plusMonths(step) }
        return n
    }
}

object Upcoming {
    const val HORIZON_DAYS = 45L

    /**
     * Everything due in the next [horizon] days, soonest first: regular bills (DTH, internet, mobile,
     * insurance …) not yet paid for that cycle, plus the portfolio's own events (premiums, EMIs,
     * maturities, vesting, policy end dates). A bill that duplicates a premium or EMI already listed
     * (same amount within a few days) is shown once.
     */
    fun build(
        portfolio: List<UpcomingEvent>,
        expenses: List<RecurringExpense>,
        payments: List<ExpensePayment>,
        today: LocalDate,
        horizon: Long = HORIZON_DAYS,
        /** Recent transactions: a loan EMI or premium with no bill counts as paid once its debit shows up. */
        txns: List<com.wealthvault.app.domain.model.Transaction> = emptyList(),
    ): List<UpcomingEvent> {
        val end = today.plusDays(horizon)
        // premiums of policies that have their own bill come from that bill (so paying it ticks it off)
        val billed = expenses.filter { it.active }.mapNotNull { it.policyId }.toSet()
        // every bill occurrence in the window, paid or not
        val occurrences = expenses.filter { it.active }.flatMap { e ->
            val paid = payments.filter { it.expenseId == e.id }.map { it.dueDate }.toSet()
            generateSequence(ExpenseSchedule.nearestDue(e, today).let { if (it.isBefore(today)) ExpenseSchedule.nextDue(e, today) else it }) { ExpenseSchedule.after(e, it) }
                .takeWhile { !it.isAfter(end) }
                .filter { !it.isBefore(today) }
                .map { d -> UpcomingEvent(d, e.name, billSubtitle(e), e.amount, kindOf(e.category), e.policyId, expenseId = e.id) to (d in paid) }
                .toList()
        }
        fun sameDue(p: UpcomingEvent, b: UpcomingEvent) =
            (b.kind == UpcomingKind.INSURANCE || b.kind == UpcomingKind.EMI) &&
                abs(ChronoUnit.DAYS.between(p.date, b.date)) <= 5 &&
                p.amount != null && b.amount != null && abs(p.amount - b.amount) <= maxOf(1.0, b.amount * 0.02)
        val events = portfolio
            .filterNot { it.kind == UpcomingKind.INSURANCE && it.policyId != null && it.policyId in billed }
            // a loan EMI / premium that's also a regular bill: the bill decides, as it knows when it's been paid
            .filterNot { p -> (p.kind == UpcomingKind.INSURANCE || p.kind == UpcomingKind.EMI) && occurrences.any { (b, _) -> sameDue(p, b) } }
            // no bill for it: paid once a debit of that amount shows up in the days before
            .filterNot { p -> paidByTransaction(p, txns) }
        val bills = occurrences.filterNot { it.second }.map { it.first }
        return (events.filter { !it.date.isBefore(today) && !it.date.isAfter(end) } + bills).sortedWith(compareBy({ it.date }, { it.title }))
    }

    /** A loan EMI or premium already debited: same amount (to the rupee, or within 2% when categorised as EMI / insurance), up to 5 days early. */
    fun paidByTransaction(p: UpcomingEvent, txns: List<com.wealthvault.app.domain.model.Transaction>): Boolean {
        if (p.kind != UpcomingKind.EMI && p.kind != UpcomingKind.INSURANCE) return false
        val amt = p.amount?.takeIf { it > 0 } ?: return false
        return txns.any { t ->
            t.direction == com.wealthvault.app.domain.model.TxnDirection.OUT &&
                !t.date.isBefore(p.date.minusDays(5)) && !t.date.isAfter(p.date) &&
                (abs(t.amount - amt) <= 1.0 ||
                    (t.category == com.wealthvault.app.domain.model.TxnCategory.EMI || t.category == com.wealthvault.app.domain.model.TxnCategory.INSURANCE) &&
                    abs(t.amount - amt) <= amt * 0.02)
        }
    }

    private fun billSubtitle(e: RecurringExpense) =
        listOfNotNull(
            if (e.policyId != null) "Insurance · ${e.cycleLabel}" else e.category.label,
            e.person.takeIf { it.isNotBlank() && !it.equals("Self", true) },
        ).joinToString(" · ")

    fun kindOf(c: ExpenseCategory): UpcomingKind = when (c) {
        ExpenseCategory.DTH, ExpenseCategory.SUBSCRIPTION, ExpenseCategory.AI_SUBSCRIPTION -> UpcomingKind.SUBSCRIPTION
        ExpenseCategory.INTERNET_MOBILE, ExpenseCategory.MOBILE, ExpenseCategory.MOBILE_PREPAID -> UpcomingKind.INTERNET
        ExpenseCategory.INSURANCE -> UpcomingKind.INSURANCE
        ExpenseCategory.HOME_LOAN, ExpenseCategory.LOAN_EMI -> UpcomingKind.EMI
        else -> UpcomingKind.BILL
    }

    /** "Today", "Tomorrow", "in 5 days". */
    fun whenLabel(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "in $n days"
    }
}

/** One line of the upcoming-payments widget: when, what, its type, whose, and the last payment. */
data class UpcomingLine(
    val date: LocalDate,
    val title: String,
    /** "Mobile", "Internet", "Insurance"… (+ " · Wife" for someone else's bill). */
    val type: String,
    val amount: Double?,
    val lastPaidOn: LocalDate?,
    val lastPaidAmount: Double?,
    val tone: PayTone = PayTone.SPEND,
)

object UpcomingLines {
    const val WIDGET_ROWS = 10

    fun typeOf(c: ExpenseCategory): String = when (c) {
        ExpenseCategory.MOBILE, ExpenseCategory.MOBILE_PREPAID -> "Mobile"
        ExpenseCategory.INTERNET_MOBILE -> "Internet"
        ExpenseCategory.DTH -> "DTH"
        ExpenseCategory.ELECTRICITY -> "Electricity"
        ExpenseCategory.INSURANCE -> "Insurance"
        ExpenseCategory.AI_SUBSCRIPTION, ExpenseCategory.SUBSCRIPTION -> "Subscription"
        ExpenseCategory.HOME_LOAN, ExpenseCategory.LOAN_EMI -> "Loan EMI"
        ExpenseCategory.MAINTENANCE -> "Maintenance"
        ExpenseCategory.RENT -> "Rent"
        ExpenseCategory.MILK -> "Milk"
        ExpenseCategory.CAN_WATER -> "Can water"
        ExpenseCategory.GAS -> "Gas"
        ExpenseCategory.SCHOOL_FEES -> "School fees"
        ExpenseCategory.PROPERTY_TAX -> "Property tax"
        ExpenseCategory.CAR_CLEANING -> "Car cleaning"
        ExpenseCategory.DOMESTIC_HELP -> "Help"
        ExpenseCategory.OTHER -> "Bill"
    }

    private fun typeOf(k: UpcomingKind): String = when (k) {
        UpcomingKind.INSURANCE -> "Insurance"
        UpcomingKind.POLICY_END -> "Policy ends"
        UpcomingKind.EMI -> "Loan EMI"
        UpcomingKind.MATURITY -> "Maturity"
        UpcomingKind.VEST -> "Vesting"
        UpcomingKind.SIP -> "SIP"
        UpcomingKind.INTERNET -> "Internet"
        UpcomingKind.SUBSCRIPTION -> "Subscription"
        UpcomingKind.BILL, UpcomingKind.OTHER -> "Payment"
    }

    fun toneOf(e: UpcomingEvent): PayTone = e.tone ?: when (e.kind) {
        UpcomingKind.SIP -> PayTone.INVEST
        UpcomingKind.MATURITY, UpcomingKind.VEST -> PayTone.INCOMING
        UpcomingKind.POLICY_END -> PayTone.INFO
        else -> PayTone.SPEND
    }

    /** Totals by colour group for the next [days] days (what goes out, what's invested, gold, what comes in). */
    fun totals(events: List<UpcomingEvent>, today: java.time.LocalDate, days: Long = 30): Map<PayTone, Double> =
        events.filter { !it.date.isAfter(today.plusDays(days)) && (it.amount ?: 0.0) > 0 }
            .groupBy { toneOf(it) }.mapValues { (_, l) -> l.sumOf { it.amount ?: 0.0 } }

    /** The next [limit] items with their type and the bill's last payment (from SMS / statement / by hand). */
    fun build(events: List<UpcomingEvent>, expenses: List<RecurringExpense>, payments: List<ExpensePayment>, limit: Int = WIDGET_ROWS): List<UpcomingLine> =
        events.take(limit).map { e ->
            val bill = e.expenseId?.let { id -> expenses.firstOrNull { it.id == id } }
                ?: e.policyId?.let { pid -> expenses.firstOrNull { it.policyId == pid } }
            val last = bill?.let { b -> payments.filter { it.expenseId == b.id }.maxWithOrNull(compareBy({ it.paidOn }, { it.dueDate })) }
            val tone = toneOf(e)
            val type = bill?.let { typeOf(it.category) + if (!it.person.equals("Self", true)) " · ${it.person}" else "" }
                ?: if (tone == PayTone.GOLD) "Gold SIP" else typeOf(e.kind)
            UpcomingLine(e.date, e.title, type, e.amount, last?.paidOn, last?.amount, tone)
        }
}
