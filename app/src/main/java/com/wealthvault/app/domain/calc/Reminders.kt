package com.wealthvault.app.domain.calc

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A payment to remind about today: [daysLeft] = 0 (today), 1 (tomorrow), 2 … */
data class Reminder(val event: UpcomingEvent, val daysLeft: Int) {
    /** Same payment + same day before → one notification only, however often the check runs. */
    val key: String get() = "${event.date}|${event.title}|$daysLeft"

    fun whenText(): String = when (daysLeft) {
        0 -> "Due today"
        1 -> "Due tomorrow"
        else -> "Due in $daysLeft days"
    }
}

object Reminders {
    /** Default: remind 2 days before and 1 day before. */
    val DEFAULT_DAYS = setOf(1, 2)

    /** Payments due exactly [daysBefore] days from [today] that haven't been reminded yet ([sent] keys). */
    fun due(events: List<UpcomingEvent>, today: LocalDate, daysBefore: Set<Int>, sent: Set<String>): List<Reminder> =
        events.mapNotNull { e ->
            val n = ChronoUnit.DAYS.between(today, e.date).toInt()
            if (n in daysBefore) Reminder(e, n) else null
        }.filter { it.key !in sent }.sortedWith(compareBy({ it.daysLeft }, { it.event.title }))

    /** Keys worth keeping: anything for a payment still in the future (older ones are dropped). */
    fun prune(sent: Set<String>, today: LocalDate): Set<String> =
        sent.filter { k -> runCatching { !LocalDate.parse(k.substringBefore('|')).isBefore(today) }.getOrDefault(false) }.toSet()

    /** "Jio prepaid (Wife) · ₹349" — the amount is left out when amounts are hidden. */
    fun line(r: Reminder, amount: (Double) -> String): String =
        r.event.title + (r.event.amount?.let { " · " + amount(it) } ?: "")
}
