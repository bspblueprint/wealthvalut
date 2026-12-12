package com.wealthvault.app.core.format

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Indian-system number formatting: ₹12,34,567 and ₹1.23 Cr / ₹12.3 L. */
object Money {

    private const val LAKH = 1_00_000.0
    private const val CRORE = 1_00_00_000.0

    /** Groups an integer string the Indian way: last 3 digits, then pairs. */
    fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        val rest = digits.dropLast(3)
        val sb = StringBuilder()
        val firstLen = rest.length % 2
        if (firstLen == 1) sb.append(rest[0])
        var i = firstLen
        while (i < rest.length) {
            if (sb.isNotEmpty()) sb.append(',')
            sb.append(rest, i, i + 2)
            i += 2
        }
        return "$sb,$last3"
    }

    /** ₹12,34,567 (or with paise when [decimals] > 0). */
    fun inr(amount: Double, decimals: Int = 0, symbol: String = "₹"): String {
        if (amount.isNaN() || amount.isInfinite()) return "—"
        val neg = amount < 0
        val a = abs(amount)
        val whole: Long
        val frac: String
        if (decimals > 0) {
            val scale = Math.pow(10.0, decimals.toDouble())
            val scaled = (a * scale).roundToLong()
            whole = scaled / scale.toLong()
            frac = "." + (scaled % scale.toLong()).toString().padStart(decimals, '0')
        } else {
            whole = a.roundToLong()
            frac = ""
        }
        return (if (neg) "-" else "") + symbol + groupIndian(whole.toString()) + frac
    }

    /** Compact: ₹1.23 Cr, ₹45.6 L, ₹12.5K, ₹950. */
    fun compact(amount: Double, symbol: String = "₹"): String {
        if (amount.isNaN() || amount.isInfinite()) return "—"
        val neg = amount < 0
        val a = abs(amount)
        val body = when {
            a >= CRORE -> trim(a / CRORE, if (a >= 100 * CRORE) 1 else 2) + " Cr"
            a >= LAKH -> trim(a / LAKH, 2) + " L"
            a >= 1_000 -> trim(a / 1_000, 1) + "K"
            else -> a.roundToLong().toString()
        }
        return (if (neg) "-" else "") + symbol + body
    }

    fun usd(amount: Double): String = "$" + String.format(Locale.US, "%,.2f", amount)

    fun signedCompact(amount: Double): String = (if (amount >= 0) "+" else "") + compact(amount)

    fun pct(value: Double?, decimals: Int = 1, signed: Boolean = false): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        val s = String.format(Locale.US, "%.${decimals}f%%", value)
        return if (signed && value >= 0) "+$s" else s
    }

    fun units(value: Double?, maxDecimals: Int = 3): String {
        if (value == null) return "—"
        val raw = String.format(Locale.US, "%.${maxDecimals}f", value)
        val s = if (raw.contains('.')) raw.trimEnd('0').trimEnd('.') else raw
        val parts = s.split('.')
        val grouped = groupIndian(parts[0].removePrefix("-"))
        return (if (value < 0) "-" else "") + grouped + if (parts.size > 1) "." + parts[1] else ""
    }

    private fun trim(v: Double, decimals: Int): String {
        val raw = String.format(Locale.US, "%.${decimals}f", v)
        return if (raw.contains('.')) raw.trimEnd('0').trimEnd('.') else raw
    }
}

object Dates {
    private val SHORT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val MONTH = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH)
    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun short(d: LocalDate?): String = d?.format(SHORT) ?: "—"
    fun month(d: LocalDate): String = d.format(MONTH)
    fun dayMonth(d: LocalDate): String = d.format(DAY_MONTH)

    fun duration(months: Int?): String {
        if (months == null) return "—"
        val y = months / 12
        val m = months % 12
        return listOfNotNull(if (y > 0) "${y}y" else null, if (m > 0 || y == 0) "${m}m" else null).joinToString(" ")
    }
}
