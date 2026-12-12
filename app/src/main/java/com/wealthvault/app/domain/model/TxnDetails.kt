package com.wealthvault.app.domain.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Extra facts about a transaction, picked out of its SMS / statement line: payment mode, reference number,
 * balance after, time, and who sent it. Kept as a small "key=value;…" string. The message itself is never
 * stored, and nothing personal is kept: no names beyond the payee, no phone numbers, only account last-4.
 */
object TxnDetails {
    const val MODE = "mode"
    const val REF = "ref"
    const val BALANCE = "bal"
    const val TIME = "time"
    const val VIA = "via"
    /** The other record of the same payment: "Statement" on an SMS entry a statement row matched, "SMS" on a statement row an SMS matched. */
    const val ALSO = "also"
    /** The payee the SMS named, kept when the statement's payee replaced it. */
    const val SMS_PAYEE = "smspayee"

    private val MODES = listOf(
        "UPI" to Regex("""\bUPI\b""", RegexOption.IGNORE_CASE),
        "IMPS" to Regex("""\bIMPS\b""", RegexOption.IGNORE_CASE),
        "NEFT" to Regex("""\bNEFT\b""", RegexOption.IGNORE_CASE),
        "RTGS" to Regex("""\bRTGS\b""", RegexOption.IGNORE_CASE),
        "Auto-debit" to Regex("""\b(?:NACH|ACH|ECS|e-?mandate|auto-?pay|autodebit|SI\b)""", RegexOption.IGNORE_CASE),
        "ATM" to Regex("""\bATM\b|cash withdrawal""", RegexOption.IGNORE_CASE),
        "Card" to Regex("""\b(?:credit|debit)\s*card\b|\bcard\s*(?:no\.?|ending|xx)|\bPOS\b""", RegexOption.IGNORE_CASE),
        "Cheque" to Regex("""\b(?:cheque|chq|clg)\b""", RegexOption.IGNORE_CASE),
        "Net banking" to Regex("""\b(?:INB|net\s*banking|IB\s*(?:fund|trf))""", RegexOption.IGNORE_CASE),
    )

    /** "UPI Ref 512345678901", "Ref no: ABC123", "RRN 1234…", "UTR: …", "Txn ID …"; at least 6 characters, mostly digits. */
    private val REF_RX = Regex(
        """(?:UPI\s*Ref(?:\.|erence)?(?:\s*No\.?)?|Ref(?:\.|erence)?\s*(?:No\.?|Number|#)?|RRN|UTR(?:\s*No\.?)?|Txn\s*(?:ID|No\.?)|Transaction\s*(?:ID|No\.?))\s*[:.#-]?\s*([A-Z0-9]{6,22})""",
        RegexOption.IGNORE_CASE,
    )

    /** UPI/IMPS statement narrations: "UPI/DR/512345678901/…", "IMPS-512345678901-…". */
    private val NARRATION_REF = Regex("""(?:UPI|IMPS|NEFT|RTGS)[/\-:](?:DR[/\-]|CR[/\-]|P2[AM][/\-])?([A-Z0-9]{10,22})""", RegexOption.IGNORE_CASE)

    private val BAL_RX = Regex(
        """(?:Avl\.?\s*Bal(?:ance)?|Avail(?:able)?\.?\s*Bal(?:ance)?|Bal(?:ance)?(?:\s*is)?)\s*[:\-]?\s*(?:is\s*)?(?:INR|Rs\.?|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    /** What can be read from an SMS or a statement narration. */
    fun fromText(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        MODES.firstOrNull { it.second.containsMatchIn(text) }?.let { out[MODE] = it.first }
        val ref = REF_RX.findAll(text).map { it.groupValues[1] }.firstOrNull { r -> r.count(Char::isDigit) >= r.length / 2 && !looksLikePhone(r) }
            ?: NARRATION_REF.find(text)?.groupValues?.get(1)?.takeIf { it.count(Char::isDigit) >= 6 && !looksLikePhone(it) }
        ref?.let { out[REF] = it.uppercase() }
        BAL_RX.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.let { out[BALANCE] = "%.2f".format(Locale.ROOT, it) }
        return out
    }

    /** A 10-digit number starting 6–9 is an Indian mobile number: never kept. */
    private fun looksLikePhone(s: String) = Regex("""^(?:\+?91)?[6-9]\d{9}$""").matches(s)

    /** Details for an SMS-imported transaction. */
    fun forSms(body: String, sender: String?, at: Long, zone: ZoneId): String {
        val m = fromText(body).toMutableMap()
        m[TIME] = TIME_FMT.format(Instant.ofEpochMilli(at).atZone(zone))
        senderName(sender)?.let { m[VIA] = it }
        return encode(m)
    }

    /** "VM-HDFCBK-S" → "HDFCBK"; plain phone numbers are dropped. */
    fun senderName(sender: String?): String? {
        val s = sender?.trim().orEmpty()
        if (s.isEmpty() || s.count(Char::isDigit) >= 6) return null
        val parts = s.split('-').filter { it.isNotBlank() }
        return (parts.maxByOrNull { it.length } ?: s).take(12).uppercase()
    }

    fun encode(m: Map<String, String>): String =
        m.filterValues { it.isNotBlank() }.entries.joinToString(";") { (k, v) -> "$k=${v.replace(";", ",").replace("=", ":")}" }

    fun decode(s: String?): Map<String, String> =
        s.orEmpty().split(';').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { i -> p.substring(0, i) to p.substring(i + 1) } }.toMap()

    /** [first]'s values win; [second] fills the keys [first] doesn't have. */
    fun prefer(first: String, second: String): String = merge(first, second)

    /** Adds what [extra] knows that [base] doesn't (never overwrites). */
    fun merge(base: String, extra: String): String {
        val b = decode(base)
        return encode(b + decode(extra).filterKeys { it !in b })
    }
}
