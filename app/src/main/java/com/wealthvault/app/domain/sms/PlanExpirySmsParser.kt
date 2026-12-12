package com.wealthvault.app.domain.sms

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * "Your plan … will expire on 12-Dec-26", "DTH balance … recharge by 05/01/2027" from Jio, Airtel,
 * Vi, BSNL and DTH operators, and recharge confirmations ("Rs1099 recharge successful … valid till
 * 22-01-2027", in English or Tamil). Only the date, the operator, the amount, the plan length and the
 * last 4 digits of the number are used.
 */
data class PlanExpiry(
    val operator: String,
    val date: LocalDate,
    val numberLast4: String?,
    val dth: Boolean,
    /** A recharge that went through (not just a reminder). */
    val recharge: Boolean = false,
    /** Plan price, from a recharge confirmation. */
    val amount: Double? = null,
    /** Plan length in days ("Validity - 28 Days", "_28D", or start → end date). */
    val validityDays: Int? = null,
    /** Broadband / fibre / landline, not a mobile number. */
    val broadband: Boolean = false,
    /** When the pack starts (a queued recharge starts when the current plan ends). */
    val startDate: LocalDate? = null,
)

object PlanExpirySmsParser {
    private val OPERATORS = linkedMapOf(
        "JIO" to Regex("""\bjio|ஜியோ""", RegexOption.IGNORE_CASE),
        "AIRTEL" to Regex("""airtel|\bAIRTL|ஏர்டெல்""", RegexOption.IGNORE_CASE),
        "VI" to Regex("""\bvi\b|vodafone|idea""", RegexOption.IGNORE_CASE),
        "BSNL" to Regex("""bsnl""", RegexOption.IGNORE_CASE),
        "TATA PLAY" to Regex("""tata\s*play|tatasky""", RegexOption.IGNORE_CASE),
        "SUN DIRECT" to Regex("""sun\s*direct""", RegexOption.IGNORE_CASE),
        "DISH TV" to Regex("""dish\s*tv|\bd2h\b""", RegexOption.IGNORE_CASE),
    )
    private val DTH = Regex("""\bDTH\b|digital\s*tv|set[\s-]*top|\bSTB\b|tata\s*play|sun\s*direct|dish\s*tv|\bd2h\b|டிடிஎச்""", RegexOption.IGNORE_CASE)
    private val BROADBAND = Regex("""broadband|\bfib(?:er|re)|jiofiber|xstream|air\s*fiber|wi-?fi|\bftth\b|landline|ப்ராட்பேண்ட்""", RegexOption.IGNORE_CASE)

    private const val DATE = """(\d{1,2}(?:st|nd|rd|th)?[-/.\s]+(?:\d{1,2}|[A-Za-z]{3,9})[-/.,\s]+\d{2,4}|[A-Za-z]{3,9}\s+\d{1,2}(?:st|nd|rd|th)?,?\s+\d{4})"""
    private val PHRASE = Regex(
        """(?:plan|pack|validity|recharge|services?|subscription|balance|connection|account)[^.!]{0,80}?""" +
            """(?:expir(?:e|es|ed|y|ing)|valid\s+(?:till|upto|up\s+to|until)|will\s+end|ends?|run\s+out|due|recharge\s+by|last\s+date)""" +
            """\s*(?:date)?\s*(?:on|is|by|:|-)?\s*""" + DATE,
        RegexOption.IGNORE_CASE,
    )
    /** "…22-01-2027 வரை செல்லுபடியாகும்" (Tamil: valid until), "Validity : 17-Dec-26", "வேலிடிட்டி : 17-Dec-26". */
    private val VALID_UNTIL_TA = Regex(DATE + """(?:\s+\d{1,2}:\d{2}(?:\s*hrs)?)?\s*வரை\s*(?:செல்லுபடி|வேலிடிட்டி)""", RegexOption.IGNORE_CASE)
    private val VALIDITY_LABEL = Regex("""(?:validity|valid\s+till|valid\s+upto|வேலிடிட்டி|செல்லுபடி\S*)\s*[:\-]\s*""" + DATE, RegexOption.IGNORE_CASE)
    /** "…31-10-2026 லிருந்து தொடங்கும்" / "starts from 31-10-2026": when a queued pack begins. */
    private val STARTS = Regex(DATE + """\s*(?:லிருந்து|இலிருந்து)|(?:starts?|start\s+date|from)\s*(?:on|:)?\s*""" + DATE, RegexOption.IGNORE_CASE)
    private val DAYS = Regex("""(?:validity\s*[:\-]?\s*(\d{1,3})\s*days?\b)|(?:_(\d{1,3})D\b)|(?:\b(\d{1,3})\s*days?\s+validity)""", RegexOption.IGNORE_CASE)
    private val AMOUNT = Regex("""(?:Rs\.?|INR|₹|ரூ\.?)\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    /** The recharge went through: "successful", "activated", "credited" (also in Tamil). */
    private val CONFIRMED = Regex("""success|activated|credited|வெற்றிகரமாக|ஆக்டிவேட்|கிரெடிட்""", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("""(?:number|no\.?|mobile|customer\s*id|id|எண்)\s*[:\-]?\s*(?:\+?91[\s-]?)?[Xx*\d][Xx*\d\s-]{4,14}?(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val PROMO = Regex("""\boffer\s+valid|\bcashback\b|\bwin\b|\bcoupon\b|\bvoucher\b""", RegexOption.IGNORE_CASE)

    fun parse(body: String, sender: String?, today: LocalDate): PlanExpiry? {
        val haystack = body + " " + sender.orEmpty()
        val recharge = CONFIRMED.containsMatchIn(body) && Regex("""recharge|ரீசார்ஜ்|plan|pack|பிளான்|ப்ளான்|பேக்""", RegexOption.IGNORE_CASE).containsMatchIn(body)
        // offers ("recharge now and win…") are skipped; a confirmed recharge can mention OTT apps like "ETV Win"
        if (!recharge && PROMO.containsMatchIn(body)) return null
        val op = OPERATORS.entries.firstOrNull { it.value.containsMatchIn(haystack) }?.key ?: return null
        // "mobile no. 98XX…" shouldn't end the sentence
        val text = body.replace(Regex("""\b(no|No|NO)\.\s*"""), "no ")
        val raw = VALID_UNTIL_TA.find(text)?.groupValues?.get(1)
            ?: VALIDITY_LABEL.find(text)?.groupValues?.get(1)
            ?: PHRASE.find(text)?.groupValues?.get(1)
            ?: return null
        val d = date(raw) ?: return null
        if (d.isBefore(today.minusDays(7)) || d.isAfter(today.plusDays(400))) return null
        val start = STARTS.find(text)?.let { m -> date(m.groupValues[1].ifEmpty { m.groupValues[2] }) }?.takeIf { it.isBefore(d) }
        val days = DAYS.find(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
            ?: start?.let { java.time.temporal.ChronoUnit.DAYS.between(it, d).toInt() + 1 }
        val dth = DTH.containsMatchIn(haystack)
        return PlanExpiry(
            op, d, NUMBER.find(text)?.groupValues?.get(1), dth,
            broadband = !dth && BROADBAND.containsMatchIn(haystack),
            startDate = start,
            recharge = recharge,
            amount = if (recharge) AMOUNT.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.takeIf { it in 10.0..50_000.0 } else null,
            validityDays = days?.takeIf { it in 1..400 },
        )
    }

    /** The bill frequency for a plan of [days]: the usual prepaid lengths, otherwise a custom cycle. */
    fun frequencyFor(days: Int): Pair<ExpenseFrequency, Int?> = when (days) {
        28 -> ExpenseFrequency.DAYS_28 to null
        56 -> ExpenseFrequency.DAYS_56 to null
        84 -> ExpenseFrequency.DAYS_84 to null
        365 -> ExpenseFrequency.DAYS_365 to null
        else -> ExpenseFrequency.CUSTOM to days
    }

    /**
     * [e] after this SMS: next due moved to the plan's end; for a recharge confirmation also the new price and
     * plan length. Null when nothing changes.
     */
    fun apply(e: RecurringExpense, x: PlanExpiry, today: LocalDate): RecurringExpense? {
        var u = moveTo(e, x.date, today) ?: e
        // remember the number (last 4 digits) so the next SMS matches this bill for certain
        if (e.referenceDigits == null && x.numberLast4 != null) u = u.copy(reference = x.numberLast4)
        if (x.recharge) {
            x.amount?.let { a -> if (kotlin.math.abs(a - u.amount) > 0.5) u = u.copy(amount = a) }
            x.validityDays?.let { d ->
                if (u.stepDays != d) {
                    val (f, c) = frequencyFor(d)
                    u = u.copy(frequency = f, cycleDays = c, cycleMonths = null)
                }
            }
        }
        return u.takeIf { it != e }
    }

    /** A new prepaid / DTH bill from a recharge confirmation for a number you don't track yet. */
    fun newBill(x: PlanExpiry, today: LocalDate): RecurringExpense? {
        if (!x.recharge || x.numberLast4 == null || x.amount == null) return null
        val (f, c) = frequencyFor(x.validityDays ?: if (x.dth) 30 else 28)
        val name = x.operator.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return RecurringExpense(
            name = "$name ${if (x.dth) "DTH" else if (x.broadband) "broadband" else "prepaid"} ••${x.numberLast4}",
            category = if (x.dth) ExpenseCategory.DTH else if (x.broadband) ExpenseCategory.INTERNET_MOBILE else ExpenseCategory.MOBILE_PREPAID,
            amount = x.amount, frequency = f, cycleDays = c, anchorDate = x.date,
            keywords = listOf(x.operator), reference = x.numberLast4, createdOn = today,
            notes = "Added from the recharge SMS. Set whose number it is.",
        )
    }

    private val FORMATS: List<DateTimeFormatter> = listOf(
        "d-M-uuuu", "d/M/uuuu", "d.M.uuuu", "d M uuuu", "d-MMM-uuuu", "d MMM uuuu", "d-MMMM-uuuu", "d MMMM uuuu", "MMM d uuuu", "MMMM d uuuu",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) } +
        listOf("d-M-", "d/M/", "d.M.", "d M ", "d-MMM-", "d MMM ").map { p ->
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(p).appendValueReduced(ChronoField.YEAR, 2, 2, 2000).toFormatter(Locale.ENGLISH)
        }

    fun date(raw: String): LocalDate? {
        val s = raw.trim().replace(Regex("""(\d)(st|nd|rd|th)\b""", RegexOption.IGNORE_CASE), "$1").replace(",", " ")
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("[A-Za-z]+")) { it.value.lowercase().replaceFirstChar(Char::uppercase) }
        FORMATS.forEach { f -> runCatching { return LocalDate.parse(s, f) } }
        return null
    }

    /**
     * The bill this expiry belongs to: same operator and kind (mobile, DTH or broadband — a mobile recharge never
     * moves your Airtel Xstream bill); the number's last 4 digits if the SMS has them; otherwise, among your bills
     * for that operator without a number: the only one, the one at this price, the one whose due date is when the
     * new pack starts, or your own ("Self").
     */
    fun billFor(x: PlanExpiry, bills: List<RecurringExpense>): RecurringExpense? {
        val kinds = when {
            x.dth -> setOf(ExpenseCategory.DTH)
            x.broadband -> setOf(ExpenseCategory.INTERNET_MOBILE)
            else -> setOf(ExpenseCategory.MOBILE_PREPAID, ExpenseCategory.MOBILE)
        }
        val ofOp = bills.filter { e ->
            e.active && e.id > 0 && e.category in kinds &&
                (e.keywords + e.name).any { it.uppercase().contains(x.operator) || (x.operator == "AIRTEL" && it.uppercase().contains("AIRTL")) }
        }
        x.numberLast4?.let { n -> ofOp.filter { it.referenceDigits == n }.let { if (it.size == 1) return it.single() } }
        // a bill set up for another number isn't this one (family numbers on the same operator)
        val open = if (x.numberLast4 == null) ofOp else ofOp.filter { it.referenceDigits == null }
        if (open.size == 1) return open.single()
        if (open.isEmpty()) return null
        x.amount?.let { a -> open.filter { kotlin.math.abs(it.amount - a) < 0.5 }.singleOrNull()?.let { return it } }
        // a queued pack starts when the current plan ends: the bill due then
        (x.startDate ?: x.validityDays?.let { x.date.minusDays(it - 1L) })?.let { start ->
            val near = open.map { it to kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(ExpenseSchedule.nearestDue(it, start), start)) }
                .filter { it.second <= 3 }.sortedBy { it.second }
            if (near.size == 1 || (near.size > 1 && near[0].second < near[1].second)) return near[0].first
        }
        return open.filter { it.person.equals("Self", true) }.singleOrNull()
    }

    /** [e] with its next due date set to [date]; earlier cycles of the old schedule won't show as overdue. */
    fun moveTo(e: RecurringExpense, date: LocalDate, today: LocalDate): RecurringExpense? =
        if (ExpenseSchedule.nextDue(e, today.minusDays(1)) == date || ExpenseSchedule.nearestDue(e, date) == date) null
        else e.copy(anchorDate = date, createdOn = minOf(today, date))
}
