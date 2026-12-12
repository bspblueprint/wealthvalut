package com.wealthvault.app.domain.sms

import com.wealthvault.app.domain.model.TxnDirection
import java.time.LocalDate

/** A money-in or money-out alert. [text] is kept in memory only, for categorising. */
data class TxnSms(
    val direction: TxnDirection,
    val amount: Double,
    val merchant: String?,
    val accountLast4: String?,
    val bank: String?,
    val date: LocalDate,
    val text: String,
) {
    fun asDebit() = DebitSms(amount, merchant, accountLast4, bank, date, text)
}

/**
 * Turns bank / card alerts into transactions. Messages without an account or card number are
 * ignored, which keeps out offers like "get cashback on purchases above Rs 5000".
 */
object TxnSmsParser {

    private const val AMOUNT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private const val CUR = """(?:INR|Rs\.?|₹)"""

    private val DEBIT_FIRST = Regex("""\b(?:debited|spent|sent|paid|withdrawn|purchase|debit|autopay|auto-debit)\b""", RegexOption.IGNORE_CASE)
    private val CREDIT_WORD = Regex("""\b(?:credited|received|deposited|added\s+to|credit\s+(?:by|of|for))\b""", RegexOption.IGNORE_CASE)

    private val CREDIT_REJECT = Regex(
        """\b(?:otp|one\s+time\s+password|will\s+be\s+credited|to\s+be\s+credited|credit\s+card|card\s+(?:ending|no|xx)|credit\s+limit|avl\.?\s*lmt|""" +
            """epfo|uan|pran|contribution|units|nav|folio|reward\s+points?|eligible|pre-?approved|offer|congratulations|""" +
            """has\s+requested|collect\s+request|requested\s+money|loan\s+(?:of|amount)\s+up\s+to)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val CREDIT_AMOUNT = listOf(
        Regex("""\bcredited\s*(?:with|by|for|of)?\s*$CUR?\s*$AMOUNT""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:received|deposited)\s*(?:of|:|-)?\s*$CUR\s*$AMOUNT""", RegexOption.IGNORE_CASE),
        Regex("""$CUR\s*$AMOUNT\s*(?:has\s+been\s+|is\s+|was\s+)?(?:credited|received|deposited)""", RegexOption.IGNORE_CASE),
    )
    private val ANY_AMOUNT = Regex("""$CUR\s*$AMOUNT""", RegexOption.IGNORE_CASE)
    private val BALANCE_LABEL = Regex("""(?:bal(?:ance)?|lmt|limit)\W{0,4}$""", RegexOption.IGNORE_CASE)
    private val ACCOUNT = Regex(
        """(?:A/?c|Acct|Account)\.?\s*(?:no\.?|number|ending(?:\s+with)?)?\s*[:\-]?\s*[Xx*.\s]*([0-9]{3,18})""",
        RegexOption.IGNORE_CASE,
    )
    private val PAYER = listOf(
        Regex("""linked\s+to\s+VPA\s+([A-Za-z0-9.\-_]+@[A-Za-z]+)""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:by|via)\s+(?:NEFT|IMPS|RTGS|UPI|ACH)[\s\-/:]+([A-Za-z0-9][A-Za-z0-9 .&_\-]{1,40}?)(?=\s+on\b|\s+Ref|\s+Avl|\s+UTR|[(;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
        Regex("""\bfrom\s+(?:VPA\s+)?([A-Za-z0-9][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+on\b|\s+Ref|\s+UPI|\s+Avl|\s+via|[(;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
        Regex("""\bby\s+([A-Za-z][A-Za-z0-9 .&@_\-]{1,40}?)(?=\s+on\b|\s+Ref|\s+Avl|[(;,]|\.\s|$)""", RegexOption.IGNORE_CASE),
    )

    // wallets: BHIM / UPI Lite and the usual wallet apps
    private const val WALLET_NAME = """(?:upi\s*lite|upilite|wallet|amazon\s*pay\s*balance|mobikwik|freecharge|jiomoney|ola\s*money)"""
    /** Money moved from the bank into a wallet: "Rs 500 added to UPI Lite from A/c XX1234", "UPI Lite top-up of Rs 500". */
    private val WALLET_LOAD = Regex(
        """\b(?:added|loaded|load|transferred|moved|top(?:ped)?[\s\-]?up)\s+(?:to|in|into|of)\s+(?:your\s+)?$WALLET_NAME""" +
            """|$WALLET_NAME\s*(?:a/?c\s*|account\s*)?(?:top[\s\-]?up|load(?:ed)?|recharge(?:d)?)""",
        RegexOption.IGNORE_CASE,
    )
    /** A payment made *from* the wallet: already counted when the wallet was loaded, so skipped. */
    private val WALLET_SPEND = Regex(
        """\b(?:paid|sent|debited|spent|deducted)\b[^.]{0,60}\bfrom\s+(?:your\s+)?$WALLET_NAME|\b$WALLET_NAME\s+(?:payment|txn|transaction)\s+of""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(body: String, sender: String?, date: LocalDate): TxnSms? {
        // meal cards (Pluxee/Sodexo…) say "card no.xx1234", not "A/c", and use "wallet" for their balance
        if (MealCard.brand(body) != null) return MealCard.txn(body, date)
        if (WALLET_SPEND.containsMatchIn(body) && !ACCOUNT.containsMatchIn(body.substringBefore("from"))) return null
        if (WALLET_LOAD.containsMatchIn(body)) walletLoad(body, sender, date)?.let { return it }
        val d = DEBIT_FIRST.find(body)?.range?.first ?: Int.MAX_VALUE
        val c = CREDIT_WORD.find(body)?.range?.first ?: Int.MAX_VALUE
        if (d == Int.MAX_VALUE && c == Int.MAX_VALUE) return null
        return if (d < c) debit(body, sender, date) else credit(body, sender, date)
    }

    /** Bank → wallet: money leaves the bank account (OUT), payee is the wallet. */
    private fun walletLoad(body: String, sender: String?, date: LocalDate): TxnSms? {
        val last4 = ACCOUNT.find(body)?.groupValues?.get(1)?.takeLast(4) ?: return null
        val amount = ANY_AMOUNT.findAll(body).firstOrNull { m ->
            !BALANCE_LABEL.containsMatchIn(body.substring(maxOf(0, m.range.first - 12), m.range.first))
        }?.groupValues?.get(1)?.toAmount()?.takeIf { it > 0 } ?: return null
        val wallet = Regex(WALLET_NAME, RegexOption.IGNORE_CASE).find(body)?.value?.trim()?.let {
            if (it.replace(" ", "").equals("upilite", true)) "UPI Lite" else it.replaceFirstChar { c -> c.uppercase() }
        } ?: "Wallet"
        return TxnSms(TxnDirection.OUT, amount, "$wallet top-up", last4, BankSmsParser.bankFromSender(sender) ?: textBank(body), date, body)
    }

    private fun debit(body: String, sender: String?, date: LocalDate): TxnSms? {
        val p = DebitSmsParser.parse(body, sender, date) ?: return null
        if (p.accountLast4 == null) return null
        return TxnSms(TxnDirection.OUT, p.amount, p.payee, p.accountLast4, p.bank ?: textBank(body), date, body)
    }

    private fun credit(body: String, sender: String?, date: LocalDate): TxnSms? {
        if (CREDIT_REJECT.containsMatchIn(body)) return null
        val last4 = ACCOUNT.find(body)?.groupValues?.get(1)?.takeLast(4) ?: return null
        val amount = CREDIT_AMOUNT.firstNotNullOfOrNull { it.find(body)?.groupValues?.get(1)?.toAmount() }
            ?: ANY_AMOUNT.findAll(body).firstOrNull { m ->
                !BALANCE_LABEL.containsMatchIn(body.substring(maxOf(0, m.range.first - 12), m.range.first))
            }?.groupValues?.get(1)?.toAmount()
            ?: return null
        if (amount <= 0) return null
        val payer = PAYER.firstNotNullOfOrNull { it.find(body)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() && !it.matches(Regex("""(?i)(?:your|you|a/?c.*|the|a)""")) }
        return TxnSms(TxnDirection.IN, amount, payer, last4, BankSmsParser.bankFromSender(sender) ?: textBank(body), date, body)
    }

    private val TEXT_BANKS = listOf(
        "HDFC" to "HDFC Bank", "ICICI" to "ICICI Bank", "SBI" to "SBI", "Axis" to "Axis Bank", "Kotak" to "Kotak Bank",
        "IDFC" to "IDFC FIRST Bank", "IndusInd" to "IndusInd Bank", "Federal" to "Federal Bank", "Canara" to "Canara Bank",
        "IOB" to "Indian Overseas Bank", "Indian Bank" to "Indian Bank", "KVB" to "Karur Vysya Bank", "City Union" to "City Union Bank",
        "TMB" to "Tamilnad Mercantile Bank", "Bank of Baroda" to "Bank of Baroda", "Union Bank" to "Union Bank", "PNB" to "PNB",
    )
    private fun textBank(body: String) = TEXT_BANKS.firstOrNull { Regex("""\b${Regex.escape(it.first)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(body) }?.second

    private fun String.toAmount(): Double? = replace(",", "").trimEnd('.').toDoubleOrNull()
}
