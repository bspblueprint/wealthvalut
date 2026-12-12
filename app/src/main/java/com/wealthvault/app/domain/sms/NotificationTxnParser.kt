package com.wealthvault.app.domain.sms

import com.wealthvault.app.domain.model.TxnDirection
import java.time.LocalDate

/**
 * Payments seen in notifications from UPI apps (Google Pay, PhonePe, Paytm, BHIM, CRED…) and bank apps.
 * Bank-app notifications usually read like the bank's SMS and go through the SMS reader; UPI apps say
 * "Paid ₹250 to Swiggy" / "Received ₹500 from Ravi" / "Ravi sent you ₹500". Only the amount, the
 * direction, a short payee and (if shown) the account's last digits are used; the text isn't kept.
 */
object NotificationTxnParser {
    /** Apps whose notifications are read, besides any app with "bank" etc. in its name. */
    val UPI_APPS = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "com.dreamplug.androidapp" to "CRED",
        "com.mobikwik_new" to "MobiKwik",
    )
    private val BANK_APP = Regex(
        """\bbank\b|\byono\b|\bsbi\b|\bhdfc\b|\bicici\b|imobile|\baxis\b|\bkotak\b|\bidfc\b|stanchart|standard\s+chartered|\bsc\s+mobile\b|""" +
            """\bindusind\b|\bfederal\b|\bcanara\b|\bpnb\b|\bbaroda\b|\bbob\b|\brbl\b|\bau\s+small\b|\bfi\s+money\b|\bjupiter\b""",
        RegexOption.IGNORE_CASE,
    )
    /** SMS apps and chat apps: their notifications repeat the SMS (already read) or are personal messages. */
    private val NEVER = Regex("""messag|\bsms\b|truecaller|whatsapp|telegram|signal|gmail|outlook|mail""", RegexOption.IGNORE_CASE)

    fun allowed(pkg: String, appLabel: String?): Boolean {
        if (pkg in UPI_APPS) return true
        val label = appLabel.orEmpty()
        if (NEVER.containsMatchIn(pkg) || NEVER.containsMatchIn(label)) return false
        return BANK_APP.containsMatchIn(label)
    }

    private const val AMT = """(?:Rs\.?|INR|₹)\s*([\d,]+(?:\.\d{1,2})?)"""
    private const val END = """(?=\s+(?:using|via|from\s+(?:your|a/?c|acc)|on\s+\d|with|through|is|was|has|in\s+(?:your|a/?c|acc))\b|[.!,\n]|$)"""
    private val SKIP = Regex(
        """request(?:ed|ing|s)?\b|collect|failed|declined|unsuccessful|pending|processing|reversed|refund|due\b|pay\s+now|reminder|""" +
            """offer|cashback|won\b|reward|scratch|coupon|voucher|limit|otp|will\s+be\s+(?:debited|credited)|autopay\s+(?:set|created)|mandate""",
        RegexOption.IGNORE_CASE,
    )
    private val OUT = listOf(
        Regex("""(?:you\s+)?(?:paid|sent)\s+$AMT\s+to\s+(.+?)$END""", RegexOption.IGNORE_CASE),
        Regex("""$AMT\s+(?:paid|sent)\s+(?:successfully\s+)?to\s+(.+?)$END""", RegexOption.IGNORE_CASE),
        Regex("""payment\s+of\s+$AMT\s+to\s+(.+?)\s+(?:is\s+|was\s+)?successful""", RegexOption.IGNORE_CASE),
    )
    private val IN = listOf(
        Regex("""(?:you(?:'ve|\s+have)?\s+)?received\s+$AMT\s+from\s+(.+?)$END""", RegexOption.IGNORE_CASE),
        Regex("""$AMT\s+received\s+from\s+(.+?)$END""", RegexOption.IGNORE_CASE),
        Regex("""(?:^|[.!]\s+)([^.!]+?)\s+(?:has\s+)?(?:sent|paid)\s+you\s+$AMT""", RegexOption.IGNORE_CASE),
    )
    private val ACCOUNT = Regex("""(?:a/?c|acc(?:oun)?t|bank)\s*(?:no\.?)?\s*(?:ending\s*(?:in|with)?)?\s*[•xX*]*\s*(\d{3,4})\b""", RegexOption.IGNORE_CASE)

    fun parse(pkg: String, appLabel: String?, title: String?, text: String, date: LocalDate): TxnSms? {
        val body = listOfNotNull(title?.takeIf { it.isNotBlank() }, text).joinToString(". ").replace(Regex("""\s+"""), " ").trim()
        if (body.isEmpty() || SKIP.containsMatchIn(body)) return null
        // bank apps: same wording as their SMS
        if (pkg !in UPI_APPS) return TxnSmsParser.parse(body, appLabel, date)
        val bank = UPI_APPS[pkg]
        fun num(s: String) = s.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 }
        fun clean(s: String) = s.trim().trim('.', ',', '!', ' ').take(40).takeIf { it.isNotBlank() && !Regex("""^\d+$""").matches(it) }
        val acct = ACCOUNT.find(body)?.groupValues?.get(1)
        OUT.forEach { r ->
            r.find(body)?.let { m -> return num(m.groupValues[1])?.let { TxnSms(TxnDirection.OUT, it, clean(m.groupValues[2]), acct, bank, date, body) } }
        }
        IN.forEachIndexed { i, r ->
            r.find(body)?.let { m ->
                val (a, who) = if (i == 2) m.groupValues[2] to m.groupValues[1] else m.groupValues[1] to m.groupValues[2]
                return num(a)?.let { TxnSms(TxnDirection.IN, it, clean(who), acct, bank, date, body) }
            }
        }
        // some UPI apps also show the bank's own wording
        return TxnSmsParser.parse(body, bank, date)
    }
}

/**
 * The same payment often arrives twice: the bank's SMS and the UPI app's notification. They're one
 * transaction when the direction and amount match within [WINDOW_MS]. The SMS version is kept (it has the account).
 */
object NotificationTwins {
    const val WINDOW_MS = 15 * 60_000L
    const val SOURCE = "NOTIFICATION"

    fun fingerprint(postTime: Long, amount: Double, direction: TxnDirection, pkg: String): String =
        "notif|$postTime|${"%.2f".format(java.util.Locale.ROOT, amount)}|${direction.name}|${pkg.hashCode()}"

    /** When it happened: SMS keys start with the SMS time, notification keys carry the post time. */
    fun timeOf(t: com.wealthvault.app.domain.model.Transaction): Long? {
        val fp = t.fingerprint ?: return null
        return if (fp.startsWith("notif|")) fp.split('|').getOrNull(1)?.toLongOrNull() else fp.substringBefore('|').toLongOrNull()
    }

    fun twin(direction: TxnDirection, amount: Double, at: Long, others: List<com.wealthvault.app.domain.model.Transaction>) =
        others.firstOrNull { o ->
            o.direction == direction && kotlin.math.abs(o.amount - amount) < 0.01 && timeOf(o)?.let { kotlin.math.abs(it - at) <= WINDOW_MS } == true
        }
}
