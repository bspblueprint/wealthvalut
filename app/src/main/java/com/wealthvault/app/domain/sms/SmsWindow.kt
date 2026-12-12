package com.wealthvault.app.domain.sms

import java.time.LocalDate
import java.time.ZoneId

/**
 * How far back SMS are read and kept. Only messages from the last [months] months are read; entries the app
 * added from older SMS are removed. Entries you added yourself are never touched.
 */
object SmsWindow {
    const val DEFAULT_MONTHS = 3
    val CHOICES = listOf(1, 2, 3, 6, 12)

    fun clamp(months: Int): Int = months.coerceIn(1, 12)

    /** First day inside the window. */
    fun startDay(months: Int, today: LocalDate): LocalDate = today.minusMonths(clamp(months).toLong())

    fun startMillis(months: Int, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Long =
        startDay(months, today).atStartOfDay(zone).toInstant().toEpochMilli()

    fun label(months: Int): String = if (clamp(months) == 1) "1 month" else "${clamp(months)} months"
}
