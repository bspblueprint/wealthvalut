package com.wealthvault.app.domain.sms

/** A bank-account balance found in a transaction/balance SMS. */
data class BankBalanceSms(
    val bank: String?,
    val accountLast4: String?,
    val balance: Double,
    val prepaidCard: Boolean = false,
    /** Name for a new entry, e.g. "Pluxee Meal Card" (no interest is assumed). */
    val label: String? = null,
) {
    /** Groups messages about the same account (some banks show only 3 digits: "xxx123"). */
    val key: String get() = accountLast4?.takeLast(3) ?: bank ?: "unknown"

    companion object {
        /** Same account, allowing for banks that mask all but the last 3 digits. */
        fun sameAccount(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            if (a == b) return true
            val (short, long) = if (a.length <= b.length) a to b else b to a
            return short.length >= 3 && long.endsWith(short)
        }
    }
}

/**
 * Extracts "available balance" from Indian bank SMS (debit/credit alerts and balance enquiries),
 * e.g. "…A/c XX1234 debited by Rs.500… Avl Bal:INR 52,345.67" (HDFC, SBI, ICICI, Axis, IOB, KVB, TMB…).
 *
 * Credit-card, loan and OTP messages are rejected, because their "available" figures are limits, not money.
 */
object BankSmsParser {

    private val SENDER_BANKS = linkedMapOf(
        "HDFCBK" to "HDFC Bank", "SBIINB" to "SBI", "SBIPSG" to "SBI", "CBSSBI" to "SBI", "SBIBNK" to "SBI", "ATMSBI" to "SBI",
        "ICICIB" to "ICICI Bank", "ICICIT" to "ICICI Bank", "AXISBK" to "Axis Bank", "KOTAKB" to "Kotak Bank",
        "IDFCFB" to "IDFC FIRST Bank", "YESBNK" to "Yes Bank", "INDUSB" to "IndusInd Bank", "IDBIBK" to "IDBI Bank",
        "FEDBNK" to "Federal Bank", "PNBSMS" to "PNB", "BOBTXN" to "Bank of Baroda", "BOBSMS" to "Bank of Baroda",
        "CANBNK" to "Canara Bank", "UNIONB" to "Union Bank", "BOIIND" to "Bank of India", "INDBNK" to "Indian Bank",
        "IOBCHN" to "Indian Overseas Bank", "IOBBNK" to "Indian Overseas Bank", "KVBANK" to "Karur Vysya Bank",
        "CUBANK" to "City Union Bank", "CITYUB" to "City Union Bank", "TMBANK" to "Tamilnad Mercantile Bank",
        "TMBLTD" to "Tamilnad Mercantile Bank", "SIBSMS" to "South Indian Bank", "AUBANK" to "AU Small Finance Bank",
        "RBLBNK" to "RBL Bank", "DBSBNK" to "DBS Bank", "SCBANK" to "Standard Chartered", "CENTBK" to "Central Bank",
        "UCOBNK" to "UCO Bank", "BOMBNK" to "Bank of Maharashtra", "PSBANK" to "Punjab & Sind Bank", "JKBANK" to "J&K Bank",
    )

    private val TEXT_BANKS = listOf(
        "HDFC" to "HDFC Bank", "ICICI" to "ICICI Bank", "SBI" to "SBI", "State Bank" to "SBI", "Axis" to "Axis Bank",
        "Kotak" to "Kotak Bank", "IDFC" to "IDFC FIRST Bank", "Yes Bank" to "Yes Bank", "IndusInd" to "IndusInd Bank",
        "Federal" to "Federal Bank", "Canara" to "Canara Bank", "Indian Overseas" to "Indian Overseas Bank", "IOB" to "Indian Overseas Bank",
        "Indian Bank" to "Indian Bank", "Karur Vysya" to "Karur Vysya Bank", "KVB" to "Karur Vysya Bank",
        "City Union" to "City Union Bank", "Tamilnad Mercantile" to "Tamilnad Mercantile Bank", "TMB" to "Tamilnad Mercantile Bank",
        "Bank of Baroda" to "Bank of Baroda", "Union Bank" to "Union Bank", "PNB" to "PNB", "Bank of India" to "Bank of India",
    )

    private const val AMOUNT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""

    /** "Avl Bal" / "Available Balance" style labels — currency marker optional. */
    private val AVAILABLE = Regex(
        """(?:Avl\.?\s*Bal(?:ance)?|Avbl\.?\s*Bal(?:ance)?|Avail(?:able)?\.?\s*Bal(?:ance)?|Clear(?:ed)?\s*Bal(?:ance)?|A/?c\s*Bal(?:ance)?)\s*(?:is|of|:|-|=)?\s*(?:INR|Rs\.?|₹)?\s*$AMOUNT""",
        RegexOption.IGNORE_CASE,
    )

    /** SBI balance enquiry (BAL to 9223766666): "Avail Bal in A/c xxx123: Rs. 12345.67 CR". DR = overdrawn. */
    private val IN_ACCOUNT = Regex(
        """(?:Avail(?:able)?\.?|Avl\.?|Avbl\.?|Clear(?:ed)?)\s*Bal(?:ance)?\s+(?:in|for|of)\s+(?:your\s+)?(?:A/?c|Acct|Account)\.?\s*(?:no\.?)?\s*[Xx*.]*\d{3,18}""" +
            """\s*(?:is|:|-|=)?\s*(?:INR|Rs\.?|₹)?\s*$AMOUNT\s*(CR|DR|Cr|Dr)?\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Plain "Bal"/"Balance" — only accepted with an explicit currency marker. */
    private val GENERIC = Regex("""\bBal(?:ance)?\s*(?:is|:|-)?\s*(?:INR|Rs\.?|₹)\s*$AMOUNT""", RegexOption.IGNORE_CASE)

    private val ACCOUNT = Regex(
        """(?:A/?c|Acct|Account)\.?\s*(?:no\.?|number|ending(?:\s+with)?)?\s*[:\-]?\s*[Xx*.\s]*([0-9]{3,18})""",
        RegexOption.IGNORE_CASE,
    )

    /** Whole-word matches only, so "premium"/"remittance" aren't mistaken for "EMI". */
    private val REJECT = Regex(
        """\b(?:credit\s+card|card\s+ending|card\s+no|avl\.?\s*lmt|avl\.?\s*limit|available\s+limit|credit\s+limit|""" +
            """loan|emi|otp|one\s+time\s+password|do\s+not\s+share|epfo|uan)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun bankFromSender(sender: String?): String? {
        val s = sender?.uppercase() ?: return null
        return SENDER_BANKS.entries.firstOrNull { s.contains(it.key) }?.value
    }

    /** Metro / transit prepaid card: "…Prepaid card ending 1234 … Available offline balance is Rs456.00". */
    private val PREPAID = Regex("""prepaid\s+card\s+(?:ending|no\.?)\s*(?:with\s+)?[Xx*]*(\d{4})""", RegexOption.IGNORE_CASE)
    private val PREPAID_BAL = Regex("""(?:available|avl\.?)\s+(?:offline\s+|online\s+|card\s+)?bal(?:ance)?\s*(?:is|:|-)?\s*(?:INR|Rs\.?|₹)\s*$AMOUNT""", RegexOption.IGNORE_CASE)

    fun parse(body: String, sender: String? = null): BankBalanceSms? {
        MealCard.balance(body)?.let { return it }
        PREPAID.find(body)?.let { c ->
            val bal = PREPAID_BAL.find(body)?.groupValues?.get(1)?.replace(",", "")?.trimEnd('.')?.toDoubleOrNull() ?: return null
            val bank = bankFromSender(sender) ?: TEXT_BANKS.firstOrNull { body.contains(it.first, ignoreCase = true) }?.second
            return BankBalanceSms(bank, c.groupValues[1], bal, prepaidCard = true)
        }
        if (REJECT.containsMatchIn(body)) return null
        val inAcct = IN_ACCOUNT.find(body)
        val raw = inAcct?.groupValues?.get(1) ?: (AVAILABLE.find(body) ?: GENERIC.find(body))?.groupValues?.get(1) ?: return null
        val sign = if (inAcct?.groupValues?.get(2).equals("DR", ignoreCase = true)) -1.0 else 1.0
        val balance = raw.replace(",", "").trimEnd('.').toDoubleOrNull()?.times(sign) ?: return null
        val last4 = ACCOUNT.find(body)?.groupValues?.get(1)?.takeLast(4)
        val bank = bankFromSender(sender) ?: TEXT_BANKS.firstOrNull { body.contains(it.first, ignoreCase = true) }?.second
        if (bank == null && last4 == null) return null // too ambiguous to attribute to an account
        return BankBalanceSms(bank, last4, balance)
    }
}
