package com.wealthvault.app.domain.sms

import com.wealthvault.app.domain.model.ExpenseCategory

/**
 * A biller payment confirmation from NPCI / Bharat Connect (BHIM, bank apps), e.g.
 * "<Biller> bill of INR 1234.00 paid for Consumer Number- 0123… from your <Bank> account (XX1234) using BHIM".
 * Only the last 4 digits of the consumer number are kept.
 */
data class BillPaySms(
    val biller: String,
    /** Short name for the payee, e.g. "TNPDCL". */
    val short: String,
    val amount: Double,
    val refLast4: String?,
    val bank: String?,
    val accountLast4: String?,
)

object BillPaySmsParser {
    private val RE = Regex(
        """^\s*(.+?)\s+bill\s+of\s+(?:INR|Rs\.?|₹)\s*([\d,]+(?:\.\d{1,2})?)\s+(?:has\s+been\s+)?paid\s+(?:successfully\s+)?for\s+""" +
            """([A-Za-z][A-Za-z ./]*?)\s*[-:]*\s*([A-Za-z]{0,4}\d[A-Za-z0-9]{2,})""" +
            """(?:.*?\bfrom\s+your\s+(.+?)\s+(?:a/c|acct|account)\s*\(?\s*[Xx*]*(\d{3,4})\)?)?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val ABBR = Regex("""\(([A-Z][A-Z0-9&]{1,11})\)""")

    fun parse(body: String): BillPaySms? {
        val m = RE.find(body) ?: return null
        val biller = m.groupValues[1].trim().trimEnd('.', ',')
        val amount = m.groupValues[2].replace(",", "").toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val id = m.groupValues[4]
        return BillPaySms(
            biller = biller,
            short = shortName(biller),
            amount = amount,
            refLast4 = id.filter(Char::isDigit).takeLast(4).takeIf { it.length >= 3 },
            bank = m.groupValues[5].trim().takeIf { it.isNotEmpty() },
            accountLast4 = m.groupValues[6].takeIf { it.isNotEmpty() },
        )
    }

    /** "Tamil Nadu Power Distribution Corporation Limited (TNPDCL)" → "TNPDCL". */
    fun shortName(biller: String): String =
        ABBR.find(biller)?.groupValues?.get(1)
            ?: biller.split(' ').filter { it.isNotBlank() }.take(3).joinToString(" ").take(30)

    /** The kind of bill, from the biller's name (the first category whose keyword appears). */
    fun category(b: BillPaySms): ExpenseCategory? =
        ExpenseCategory.entries.firstOrNull { c ->
            c != ExpenseCategory.OTHER && c.keywords.split(',').map { it.trim() }.any { it.isNotEmpty() && b.biller.contains(it, ignoreCase = true) }
        }

    /** Bills whose amount changes every cycle: the last payment is the best estimate of the next. */
    val VARIABLE = setOf(ExpenseCategory.ELECTRICITY, ExpenseCategory.GAS, ExpenseCategory.MOBILE, ExpenseCategory.OTHER)
}
