package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** Loan-level values from a history file; null = not given (keep what the app has). */
data class LoanSettings(
    val sanctioned: Double? = null,
    val tenureMonths: Int? = null,
    val startRate: Double? = null,
    val firstDisbursement: LocalDate? = null,
    val firstEmi: LocalDate? = null,
    val emiDay: Int? = null,
    val startEmi: Double? = null,
    val calendarInterest: Boolean? = null,
    /** Used when the file creates a new loan; an existing loan keeps its own name, type and lender. */
    val name: String? = null,
    val loanType: LiabilityType? = null,
    val lender: String? = null,
) {
    val isEmpty get() = listOf(sanctioned, tenureMonths, startRate, firstDisbursement, firstEmi, emiDay, startEmi, calendarInterest).all { it == null }

    fun applyTo(l: Liability): Liability = l.copy(
        principal = sanctioned ?: l.principal,
        tenureMonths = tenureMonths ?: l.tenureMonths,
        interestRate = startRate ?: l.interestRate,
        startDate = firstDisbursement ?: l.startDate,
        emiStartDate = firstEmi ?: l.emiStartDate,
        emiDay = emiDay ?: firstEmi?.dayOfMonth ?: l.emiDay,
        // with a history, the EMI field is the EMI at the start; later changes are events
        emi = startEmi ?: if (sanctioned != null || startRate != null) null else l.emi,
        // the history replaces a hand-typed statement balance; use a BALANCE line instead
        outstandingOverride = if (isEmpty) l.outstandingOverride else null,
        calendarInterest = calendarInterest ?: l.calendarInterest,
    )
}

data class LoanHistory(val settings: LoanSettings, val events: List<LoanEvent>, val errors: List<String>)

/**
 * Plain-text loan history, so a long loan (years of statements) can be entered once:
 *
 *   sanctioned,2331842          ← loan settings: key,value
 *   start_rate,7.40
 *   2021-04-08,DISBURSEMENT,964900,RECALC_EMI,Tranche 2     ← events: date,type,amount,option,note
 *   2025-02-13,PART_PAYMENT,500000,KEEP_EMI
 *
 * Lines starting with # are comments. Dates can be 2021-04-08 or 08-APR-2021.
 */
object LoanHistoryCsv {

    private val DMY: DateTimeFormatter = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("dd-MMM-yyyy").toFormatter(Locale.ENGLISH)
    private val DMY_SLASH: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    private val TYPES = mapOf(
        "DISBURSEMENT" to LoanEventType.DISBURSEMENT, "DISBURSE" to LoanEventType.DISBURSEMENT, "TRANCHE" to LoanEventType.DISBURSEMENT,
        "PART_PAYMENT" to LoanEventType.PART_PAYMENT, "PREPAYMENT" to LoanEventType.PART_PAYMENT, "PREPAY" to LoanEventType.PART_PAYMENT,
        "RATE" to LoanEventType.RATE_CHANGE, "RATE_CHANGE" to LoanEventType.RATE_CHANGE, "ROI" to LoanEventType.RATE_CHANGE,
        "EMI" to LoanEventType.EMI_CHANGE, "EMI_CHANGE" to LoanEventType.EMI_CHANGE,
        "INTEREST_PAID" to LoanEventType.INTEREST_PAID, "PRE_EMI" to LoanEventType.INTEREST_PAID, "PREEMI" to LoanEventType.INTEREST_PAID,
        "BALANCE" to LoanEventType.BALANCE, "OUTSTANDING" to LoanEventType.BALANCE,
    )

    fun parse(text: String, liabilityId: Long): LoanHistory {
        var s = LoanSettings()
        val events = ArrayList<LoanEvent>()
        val errors = ArrayList<String>()
        text.lineSequence().forEachIndexed { i, raw ->
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val f = split(line)
            val n = i + 1
            val key = f[0].lowercase()
            val date = parseDate(f[0])
            if (date == null) {
                if (key == "date") return@forEachIndexed   // header row
                val v = f.getOrNull(1).orEmpty()
                s = when (key) {
                    "sanctioned", "loan_amount", "sanctioned_amount" -> s.copy(sanctioned = amount(v) ?: return@forEachIndexed bad(errors, n, line))
                    "tenure_months", "tenure" -> s.copy(tenureMonths = v.toIntOrNull() ?: return@forEachIndexed bad(errors, n, line))
                    "start_rate", "rate", "roi" -> s.copy(startRate = amount(v) ?: return@forEachIndexed bad(errors, n, line))
                    "first_disbursement", "start_date" -> s.copy(firstDisbursement = parseDate(v) ?: return@forEachIndexed bad(errors, n, line))
                    "first_emi", "emi_start" -> s.copy(firstEmi = parseDate(v) ?: return@forEachIndexed bad(errors, n, line))
                    "emi_day" -> s.copy(emiDay = v.toIntOrNull()?.takeIf { it in 1..31 } ?: return@forEachIndexed bad(errors, n, line))
                    "start_emi", "emi" -> s.copy(startEmi = amount(v) ?: return@forEachIndexed bad(errors, n, line))
                    "name", "loan_name" -> s.copy(name = v.trim().take(60).ifBlank { null })
                    "type", "loan_type" -> s.copy(loanType = loanType(v) ?: return@forEachIndexed bad(errors, n, line))
                    "lender", "bank" -> s.copy(lender = v.trim().take(60).ifBlank { null })
                    "interest_cycle" -> s.copy(
                        calendarInterest = when (v.uppercase()) {
                            "CALENDAR", "CALENDAR_MONTH", "MONTHLY_REST", "BANK" -> true
                            "EMI_DATE", "EMI" -> false
                            else -> return@forEachIndexed bad(errors, n, line)
                        },
                    )
                    else -> { errors += "Line $n: unknown setting “${f[0]}”"; s }
                }
                return@forEachIndexed
            }
            val type = TYPES[f.getOrNull(1).orEmpty().uppercase().replace(' ', '_')]
            val value = amount(f.getOrNull(2).orEmpty())
            if (type == null || value == null) { bad(errors, n, line); return@forEachIndexed }
            val opt = f.getOrNull(3).orEmpty().uppercase().replace(' ', '_')
            val adjust = when (opt) {
                "RECALC_EMI", "REDUCE_EMI", "CHANGE_EMI", "RECALCULATE" -> LoanAdjust.REDUCE_EMI
                else -> LoanAdjust.REDUCE_TENURE
            }
            events += LoanEvent(liabilityId = liabilityId, type = type, date = date, value = value, adjust = adjust, note = f.drop(4).joinToString(", ").take(80))
        }
        return LoanHistory(s, events.sortedWith(compareBy({ it.date }, { it.type.ordinal })), errors)
    }

    fun export(l: Liability, events: List<LoanEvent>): String = buildString {
        appendLine("# WealthVault loan history: ${l.name}")
        appendLine("# Settings: key,value. Events: date,type,amount,option,note")
        appendLine("# Types: DISBURSEMENT, PART_PAYMENT, RATE, EMI, INTEREST_PAID, BALANCE. Options: RECALC_EMI or KEEP_EMI")
        appendLine("name,${l.name.replace(",", " ")}")
        appendLine("type,${l.type.name}")
        if (l.lender.isNotBlank()) appendLine("lender,${l.lender.replace(",", " ")}")
        appendLine("sanctioned,${num(l.principal)}")
        if (l.tenureMonths > 0) appendLine("tenure_months,${l.tenureMonths}")
        appendLine("start_rate,${num(l.interestRate)}")
        l.startDate?.let { appendLine("first_disbursement,$it") }
        l.emiStartDate?.let { appendLine("first_emi,$it") }
        l.emiDay?.let { appendLine("emi_day,$it") }
        l.emi?.let { appendLine("start_emi,${num(it)}") }
        appendLine("interest_cycle," + if (l.calendarInterest) "CALENDAR" else "EMI_DATE")
        appendLine("date,type,amount,option,note")
        events.sortedWith(compareBy({ it.date }, { it.type.ordinal })).forEach { e ->
            val type = when (e.type) {
                LoanEventType.RATE_CHANGE -> "RATE"
                LoanEventType.EMI_CHANGE -> "EMI"
                else -> e.type.name
            }
            val opt = when (e.type) {
                LoanEventType.DISBURSEMENT, LoanEventType.PART_PAYMENT, LoanEventType.RATE_CHANGE ->
                    if (e.adjust == LoanAdjust.REDUCE_EMI) "RECALC_EMI" else "KEEP_EMI"
                else -> ""
            }
            appendLine(listOf(e.date.toString(), type, num(e.value), opt, e.note.replace(",", ";")).joinToString(",").trimEnd(','))
        }
    }

    /** "HOME_LOAN", "Home loan", "home", "car", "vehicle", "personal"… */
    fun loanType(v: String): LiabilityType? {
        val t = v.trim().uppercase().replace(' ', '_').replace('-', '_')
        LiabilityType.entries.firstOrNull { it.name == t || it.label.uppercase().replace(' ', '_') == t }?.let { return it }
        return when {
            t.startsWith("HOME") || t.startsWith("HOUSING") -> LiabilityType.HOME_LOAN
            t.startsWith("CAR") || t.startsWith("VEHICLE") || t.startsWith("AUTO") -> LiabilityType.CAR_LOAN
            t.startsWith("TWO_WHEELER") || t.startsWith("BIKE") -> LiabilityType.TWO_WHEELER_LOAN
            t.startsWith("PERSONAL") -> LiabilityType.PERSONAL_LOAN
            t.startsWith("EDUCATION") || t.startsWith("STUDENT") -> LiabilityType.EDUCATION_LOAN
            t.startsWith("GOLD") -> LiabilityType.GOLD_LOAN
            t.startsWith("LAS") || t.contains("SECURITIES") || t.contains("SHARES") -> LiabilityType.LOAN_AGAINST_SECURITIES
            t.isNotEmpty() -> LiabilityType.OTHER
            else -> null
        }
    }

    /** What a file still needs before it can become a new loan (empty = ready). */
    fun missingForNewLoan(h: LoanHistory): List<String> = buildList {
        val s = h.settings
        if (s.sanctioned == null && h.events.none { it.type == LoanEventType.DISBURSEMENT }) add("the loan amount (a sanctioned line or a DISBURSEMENT)")
        if (s.startRate == null && h.events.none { it.type == LoanEventType.RATE_CHANGE }) add("the interest rate (start_rate)")
        if (s.tenureMonths == null) add("the tenure (tenure_months)")
        if (s.firstDisbursement == null && h.events.none { it.type == LoanEventType.DISBURSEMENT }) add("the start date (first_disbursement)")
    }

    /** A new loan from a history file; [name], [type] and [lender] are what the user confirmed. */
    fun newLoan(h: LoanHistory, name: String, type: LiabilityType, lender: String, now: Long): Liability {
        val s = h.settings
        val disb = h.events.filter { it.type == LoanEventType.DISBURSEMENT }
        val base = Liability(
            type = type, name = name.trim().ifBlank { type.label }, lender = lender.trim(),
            principal = s.sanctioned ?: disb.sumOf { it.value },
            interestRate = s.startRate ?: h.events.firstOrNull { it.type == LoanEventType.RATE_CHANGE }?.value ?: 0.0,
            tenureMonths = s.tenureMonths ?: 0,
            startDate = s.firstDisbursement ?: disb.minOfOrNull { it.date },
            updatedAt = now,
        )
        return s.applyTo(base).copy(id = 0, updatedAt = now)
    }

    /** A sample file with made-up numbers, to fill in. */
    val TEMPLATE: String = """
        # WealthVault loan file: fill in your loan, delete what you don't need, and import it.
        # Settings are key,value. Events are date,type,amount,option,note (dates as 2026-01-31 or 31-JAN-2026).
        # Event types: DISBURSEMENT, PART_PAYMENT, RATE, EMI, INTEREST_PAID, BALANCE. Options: RECALC_EMI or KEEP_EMI
        name,My home loan
        type,HOME_LOAN
        lender,Example Bank
        sanctioned,2500000
        tenure_months,240
        start_rate,8.50
        first_disbursement,2024-04-10
        first_emi,2024-05-05
        emi_day,5
        interest_cycle,CALENDAR
        date,type,amount,option,note
        2024-04-10,DISBURSEMENT,1500000,KEEP_EMI,First tranche
        2024-10-15,DISBURSEMENT,1000000,RECALC_EMI,Second tranche
        2025-06-01,RATE,8.25,KEEP_EMI,Repo rate cut
        2026-03-20,PART_PAYMENT,200000,KEEP_EMI,Bonus
    """.trimIndent() + "\n"

    private fun bad(errors: MutableList<String>, n: Int, line: String) { errors += "Line $n not understood: $line" }

    private fun num(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(Locale.ROOT, v)

    private fun amount(v: String): Double? = v.replace("₹", "").replace("Rs", "", ignoreCase = true).replace(",", "").replace("%", "").trim()
        .let { t -> if (t.startsWith("(") && t.endsWith(")")) "-" + t.trim('(', ')') else t }
        .toDoubleOrNull()

    fun parseDate(v: String): LocalDate? {
        val t = v.trim()
        return runCatching { LocalDate.parse(t) }.getOrNull()
            ?: runCatching { LocalDate.parse(t, DMY) }.getOrNull()
            ?: runCatching { LocalDate.parse(t, DMY_SLASH) }.getOrNull()
    }

    /** Comma split that respects "quoted, values". */
    private fun split(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quoted = false
        line.forEach { c ->
            when {
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
        }
        out += cur.toString().trim()
        return out
    }
}
