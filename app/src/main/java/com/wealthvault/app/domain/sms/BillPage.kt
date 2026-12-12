package com.wealthvault.app.domain.sms

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Reads the amount and due date from the text of a biller's "bill status" page (e.g. TNPDCL),
 * which the user opens inside the app after typing the captcha. Best effort: either may be null.
 */
object BillPage {
    data class Found(val amount: Double?, val dueDate: LocalDate?)

    const val TNPDCL_BILL_STATUS = "https://www.tnebltd.gov.in/BillStatus/billstatus.xhtml"

    private const val NUM = """(?:Rs\.?|INR|₹)?\s*([\d,]+(?:\.\d{1,2})?)"""
    private val AMOUNT = listOf(
        """(?:net\s+amount|amount\s+(?:due|payable)|bill\s+amount|total\s+amount|current\s+bill)\s*(?:\([^)]*\))?\s*[:\-]?\s*$NUM""",
        """\bamount\s*(?:\([^)]*\))?\s*[:\-]?\s*$NUM""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    private val DUE = Regex(
        """(?:due\s+date|last\s+date(?:\s+(?:for|of)\s+payment)?|pay\s+by)\s*[:\-]?\s*(\d{1,2}[-/.](?:\d{1,2}|[A-Za-z]{3})[-/.]\d{2,4})""",
        RegexOption.IGNORE_CASE,
    )
    private val FORMATS = listOf("d-M-yyyy", "d/M/yyyy", "d.M.yyyy", "d-MMM-yyyy", "d/MMM/yyyy", "d-M-yy", "d/M/yy")
        .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    fun parse(text: String): Found {
        val amount = AMOUNT.firstNotNullOfOrNull { re -> re.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.takeIf { it > 0 } }
        val due = DUE.find(text)?.groupValues?.get(1)?.let(::date)
        return Found(amount, due)
    }

    fun date(s: String): LocalDate? {
        // "05-dec-2026" → "05-Dec-2026" for MMM
        val t = s.trim().replace(Regex("[A-Za-z]{3}")) { m -> m.value.lowercase().replaceFirstChar(Char::uppercase) }
        return FORMATS.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(t, f) }.getOrNull() }
    }

    /** Bills the TNPDCL page can check. */
    fun isTnpdcl(name: String, keywords: List<String>): Boolean {
        val all = (keywords + name).joinToString(" ").uppercase()
        return listOf("TNPDCL", "TNEB", "TANGEDCO").any { it in all }
    }
}
