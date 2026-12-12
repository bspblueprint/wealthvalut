package com.wealthvault.app.domain.sms

import java.time.LocalDate

/**
 * A money-out transaction from a bank / card SMS. [text] is kept only in memory for keyword
 * matching during a scan and is never stored.
 */
data class DebitSms(
    val amount: Double,
    val payee: String?,
    val accountLast4: String?,
    val bank: String?,
    val date: LocalDate,
    val text: String,
)

object DebitSmsParser {

    private const val AMOUNT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""

    private val DEBIT_WORD = Regex("""\b(?:debited|spent|sent|paid|withdrawn|purchase|debit|dr\.?|autopay|auto-debit|nach|ecs)\b""", RegexOption.IGNORE_CASE)
    private val REJECT = Regex(
        """\b(?:otp|one\s+time\s+password|refund(?:ed)?|revers(?:ed|al)|failed|declined|unsuccessful|will\s+be\s+debited|due\s+(?:on|date)|is\s+due|requested|request\s+of|collect\s+request)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** "debited by/for/with Rs 500", "debited INR 500", "Rs.500 debited", "spent Rs 999". */
    private val DEBIT_AMOUNT = Regex("""\b(?:debited|spent|sent|paid|withdrawn)\s*(?:by|for|with|of)?\s*(?:INR|Rs\.?|₹)?\s*$AMOUNT""", RegexOption.IGNORE_CASE)
    private val CURRENCY_AMOUNT = Regex("""(?:INR|Rs\.?|₹)\s*$AMOUNT""", RegexOption.IGNORE_CASE)
    private val BALANCE_LABEL = Regex("""(?:bal(?:ance)?|lmt|limit)\W{0,4}$""", RegexOption.IGNORE_CASE)

    private val ACCOUNT = Regex(
        """(?:A/?c|Acct|Account|Card)\.?\s*(?:no\.?|number|ending(?:\s+with)?)?\s*[:\-]?\s*[Xx*.\s]*([0-9]{3,18})""",
        RegexOption.IGNORE_CASE,
    )

    private val PAYEE_PATTERNS = listOf(
        Regex("""\btrf\s+to\s+([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+Ref|\s+on\b|[.;,]|$)""", RegexOption.IGNORE_CASE),
        Regex("""\bto\s+(?:VPA\s+)?([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+on\b|\s+Ref|\s+UPI|\s+via|\s+Avl|[;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
        Regex("""\bat\s+([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+on\b|\s+Avl|[;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
        Regex("""\btowards\s+([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+on\b|\s+Avl|[;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
        Regex(""";\s*([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)\s+credited""", RegexOption.IGNORE_CASE),
    )

    fun parse(body: String, sender: String?, date: LocalDate): DebitSms? {
        if (!DEBIT_WORD.containsMatchIn(body) || REJECT.containsMatchIn(body)) return null
        val amount = amountOf(body) ?: return null
        if (amount <= 0) return null
        val payee = PAYEE_PATTERNS.firstNotNullOfOrNull { it.find(body)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() && !it.matches(Regex("""(?i)(?:your|you|a/?c.*|the)""")) }
        val last4 = ACCOUNT.find(body)?.groupValues?.get(1)?.takeLast(4)
        return DebitSms(amount, payee, last4, BankSmsParser.bankFromSender(sender), date, body)
    }

    private fun amountOf(body: String): Double? {
        DEBIT_AMOUNT.find(body)?.let { return it.groupValues[1].toAmount() }
        // first currency amount that isn't an "Avl Bal"/"Lmt" figure
        return CURRENCY_AMOUNT.findAll(body).firstOrNull { m ->
            !BALANCE_LABEL.containsMatchIn(body.substring(maxOf(0, m.range.first - 12), m.range.first))
        }?.groupValues?.get(1)?.toAmount()
    }

    private fun String.toAmount(): Double? = replace(",", "").trimEnd('.').toDoubleOrNull()
}
