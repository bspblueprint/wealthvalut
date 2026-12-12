package com.wealthvault.app.domain.calc

import com.wealthvault.app.core.format.Money
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

enum class AttentionKind { OVERDUE, DUE_SOON, FAMILY, REVIEW, BALANCE, STALE, HEALTH }

/** One line of Home's "Needs attention" card, most urgent first. */
data class AttentionItem(val kind: AttentionKind, val title: String, val detail: String, val urgent: Boolean = false)

object Attention {
    const val SOON_DAYS = 7L
    /** Balance-check gaps smaller than this aren't worth a line on Home. */
    const val BALANCE_GAP = 500.0

    fun build(
        today: LocalDate,
        bills: BillsSummary?,
        upcoming: List<UpcomingEvent>,
        toReview: Int,
        balanceGaps: List<BalanceCheck>,
        staleHoldings: Int,
        healthAlerts: List<HealthAlert>,
        hide: Boolean = false,
        /** Who sent bills waiting for your review (family group). */
        familyFrom: List<String> = emptyList(),
    ): List<AttentionItem> {
        fun m(v: Double) = if (hide) "•••" else Money.compact(v)
        val out = ArrayList<AttentionItem>()
        bills?.takeIf { it.overdueCount > 0 }?.let {
            out += AttentionItem(AttentionKind.OVERDUE, "${it.overdueCount} bill${s(it.overdueCount)} overdue", m(it.overdueAmount) + " not paid yet", urgent = true)
        }
        val soon = upcoming.filter { ChronoUnit.DAYS.between(today, it.date) in 0..SOON_DAYS }
        if (soon.isNotEmpty()) {
            val total = soon.sumOf { it.amount ?: 0.0 }
            out += AttentionItem(
                AttentionKind.DUE_SOON, "${soon.size} payment${s(soon.size)} due in the next 7 days",
                soon.take(3).joinToString(", ") { it.title } + (if (soon.size > 3) " +${soon.size - 3}" else "") + if (total > 0) " · ${m(total)}" else "",
            )
        }
        if (familyFrom.isNotEmpty()) {
            out += AttentionItem(AttentionKind.FAMILY, familyFrom.distinct().joinToString(" & ") + " shared bills with you", "Review and add them to your upcoming list")
        }
        if (toReview > 0) out += AttentionItem(AttentionKind.REVIEW, "$toReview transaction${s(toReview)} to categorise", "Left as “Other” by the SMS reader")
        balanceGaps.filter { abs(it.unexplained) >= BALANCE_GAP }.forEach { c ->
            out += AttentionItem(
                AttentionKind.BALANCE, "Balance check ••${c.accountLast4}: ${m(abs(c.unexplained))} unexplained",
                if (c.unexplained < 0) "More went out than the SMS show (payments without an SMS?)" else "More came in than the SMS show",
            )
        }
        if (staleHoldings > 0) out += AttentionItem(AttentionKind.STALE, "$staleHoldings holding${s(staleHoldings)} with an old price", "Tap to refresh NAVs and prices")
        healthAlerts.firstOrNull()?.let { a ->
            out += AttentionItem(AttentionKind.HEALTH, a.message, if (healthAlerts.size > 1) "+${healthAlerts.size - 1} more in Financial health" else "Financial health")
        }
        return out
    }

    private fun s(n: Int) = if (n == 1) "" else "s"
}

/** The one-time setup checklist on Home. */
data class SetupStep(val id: String, val title: String, val detail: String, val done: Boolean)

object Setup {
    fun steps(sms: Boolean, ownAccounts: Boolean, notifications: Boolean, appLock: Boolean, backup: Boolean): List<SetupStep> = listOf(
        SetupStep("sms", "Allow SMS access", "Spends, salary and balances fill in by themselves", sms),
        SetupStep("accounts", "Mark your own accounts", "So moving money between them isn't income or spending", ownAccounts),
        SetupStep("notifications", "Turn on reminders", "A nudge 2 days and 1 day before each payment", notifications),
        SetupStep("lock", "Turn on app lock", "Fingerprint or screen lock to open the app", appLock),
        SetupStep("backup", "Export your first backup", "Your data lives only on this phone", backup),
    )
}
