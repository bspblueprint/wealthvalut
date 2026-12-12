package com.wealthvault.app.domain.sms

/**
 * Parses EPFO balance SMS, e.g. the reply to a missed call to 9966044425 or an SMS to 7738299899:
 *
 *   "Dear Member,Your UAN:XXXXXXXX0254,NAME:…,TOTAL BALANCE:986894. Team EPFO"
 *
 * Only the balance and the last 4 digits of the UAN are extracted. Name, DOB, Aadhaar and PAN
 * in the message are deliberately ignored and never stored.
 */
data class EpfoSms(val balance: Double, val uanLast4: String?)

object EpfoSmsParser {
    private val BALANCE = Regex(
        """(?:TOTAL\s+BALANCE|EPF\s+BALANCE|PF\s+BALANCE|BALANCE\s+IS)\s*(?:is)?\s*[:\-=]?\s*(?:Rs\.?|INR|₹)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val UAN = Regex("""UAN\s*(?:No\.?)?\s*[:\-]?\s*[Xx*]*\s*([0-9]{3,12})""", RegexOption.IGNORE_CASE)

    fun looksLikeEpfo(text: String): Boolean =
        text.contains("EPFO", ignoreCase = true) || text.contains("UAN", ignoreCase = true)

    fun parse(text: String): EpfoSms? {
        if (!looksLikeEpfo(text)) return null
        val raw = BALANCE.find(text)?.groupValues?.get(1) ?: return null
        val balance = raw.replace(",", "").trimEnd('.').toDoubleOrNull() ?: return null
        if (balance < 0) return null
        val uan = UAN.find(text)?.groupValues?.get(1)?.takeLast(4)
        return EpfoSms(balance, uan)
    }
}
