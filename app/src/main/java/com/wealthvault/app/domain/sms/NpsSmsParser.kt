package com.wealthvault.app.domain.sms

/**
 * NPS SMS from the CRA (KFintech / Protean / CAMS). Two kinds:
 *
 * The balance reply to a missed call to 9212993399:
 *   "Dear Subscriber, PRAN XXXXXXXX1234 against your mobile 9XXXXXXXXX has a value of
 *    Rs 8,23,606.22 in Tier I and Rs 2,933.62 in Tier II - KFNCRA"
 *
 * The contribution credit (no PRAN in it):
 *   "Your contribution of Rs.5,000.00 has been credited to your NPS Tier-I a/c on 1-Dec-26 and
 *    valuation of your Tier-I a/c is Rs.1,23,456.78 - KFNCRA"
 *
 * Only the Tier I / Tier II values, the contribution and the last 4 PRAN digits are extracted; the
 * mobile number in the message is ignored and never stored. A contribution is never taken as a value.
 */
data class NpsSms(
    val tier1: Double?,
    val tier2: Double?,
    val pranLast4: String?,
    /** Amount just credited (contribution SMS), and whether it went to Tier II. */
    val contribution: Double? = null,
    val contributionTier2: Boolean = false,
)

object NpsSmsParser {
    private const val AMOUNT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private const val CURRENCY = """(?:Rs\.?|INR|₹)"""
    private const val TIER = """Tier[\s\-]*(II|I|2|1)\b"""

    /** "valuation of your Tier-I a/c is Rs.1,23,456.78" / "value of Tier II account: Rs 2,000" */
    private val VALUATION = Regex(
        """(?:valuation|value|holding|balance)\s+(?:of|in)\s+(?:your\s+)?(?:NPS\s+)?$TIER\s*(?:a/?c|account)?\.?\s*(?:is|:|=|of)?\s*$CURRENCY\s*$AMOUNT""",
        RegexOption.IGNORE_CASE,
    )

    /** "Rs 8,23,606.22 in Tier I" */
    private val AMOUNT_THEN_TIER = Regex("""$CURRENCY\s*$AMOUNT\s*(?:in|for|under)\s*(?:your\s+)?$TIER""", RegexOption.IGNORE_CASE)

    /** "Tier I value: Rs 8,23,606.22" / "Tier-1 holding Rs ..." */
    private val TIER_THEN_AMOUNT = Regex("""$TIER[^0-9₹]{0,40}?$CURRENCY\s*$AMOUNT""", RegexOption.IGNORE_CASE)

    /** Fallback when no tier is named: "value of Rs 8,23,606.22" → Tier I. */
    private val PLAIN_VALUE = Regex("""(?:value|valuation|holding|balance)\s*(?:of|is|:)?\s*$CURRENCY\s*$AMOUNT""", RegexOption.IGNORE_CASE)

    /** "contribution of Rs.5,000.00" */
    private val CONTRIBUTION = Regex("""contribution\s+(?:of\s+)?$CURRENCY\s*$AMOUNT""", RegexOption.IGNORE_CASE)
    private val TIER_AFTER = Regex("""^[^.]{0,80}?$TIER""", RegexOption.IGNORE_CASE)

    private val PRAN = Regex("""PRAN\s*(?:No\.?)?\s*[:\-]?\s*[Xx*]*\s*([0-9]{3,12})""", RegexOption.IGNORE_CASE)
    private val NPS_WORD = Regex("""\bNPS\b""", RegexOption.IGNORE_CASE)
    private val TIER_WORD = Regex(TIER, RegexOption.IGNORE_CASE)
    private val CRA_SIGN = Regex("""KFNCRA|\bCRA\b|NSDL|Protean""", RegexOption.IGNORE_CASE)

    fun looksLikeNps(text: String): Boolean {
        val tier = TIER_WORD.containsMatchIn(text)
        if (text.contains("PRAN", ignoreCase = true)) {
            return tier || NPS_WORD.containsMatchIn(text) || text.contains("CRA", ignoreCase = true)
        }
        // contribution / valuation messages carry no PRAN: need a tier plus "NPS" or the CRA's name
        return tier && (NPS_WORD.containsMatchIn(text) || CRA_SIGN.containsMatchIn(text))
    }

    private fun num(raw: String) = raw.replace(",", "").trimEnd('.').toDoubleOrNull()
    private fun isTier2(t: String?) = t.equals("II", true) || t == "2"

    fun parse(text: String): NpsSms? {
        if (!looksLikeNps(text)) return null
        var tier1: Double? = null
        var tier2: Double? = null
        fun record(tier: String, raw: String) {
            val v = num(raw) ?: return
            if (isTier2(tier)) { if (tier2 == null) tier2 = v } else { if (tier1 == null) tier1 = v }
        }
        val contrib = CONTRIBUTION.find(text)
        val contribAt = contrib?.groups?.get(1)?.range?.first
        // the contributed amount is never a value
        fun notContribution(m: MatchResult, amountGroup: Int) = m.groups[amountGroup]?.range?.first != contribAt

        VALUATION.findAll(text).forEach { record(it.groupValues[1], it.groupValues[2]) }
        if (tier1 == null && tier2 == null) {
            AMOUNT_THEN_TIER.findAll(text).filter { notContribution(it, 1) }.forEach { record(it.groupValues[2], it.groupValues[1]) }
        }
        if (tier1 == null && tier2 == null) {
            TIER_THEN_AMOUNT.findAll(text).filter { notContribution(it, 2) }.forEach { record(it.groupValues[1], it.groupValues[2]) }
        }
        if (tier1 == null && tier2 == null) {
            PLAIN_VALUE.findAll(text).firstOrNull { notContribution(it, 1) }?.let { record("I", it.groupValues[1]) }
        }
        val paid = contrib?.groupValues?.get(1)?.let(::num)
        if (tier1 == null && tier2 == null && paid == null) return null
        val paidTier = contrib?.let { TIER_AFTER.find(text.substring(it.range.last + 1))?.groupValues?.get(1) }
        return NpsSms(
            tier1, tier2, PRAN.find(text)?.groupValues?.get(1)?.takeLast(4),
            contribution = paid, contributionTier2 = isTier2(paidTier),
        )
    }
}
