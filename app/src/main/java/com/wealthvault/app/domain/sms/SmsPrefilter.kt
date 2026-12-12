package com.wealthvault.app.domain.sms

/**
 * Cheap first check on every inbox message: only those that could matter are passed on to the readers.
 * Amount words (also Tamil "ரூ"), PRAN/UAN, balances, and plan validity / expiry / recharge words
 * (an expiry reminder often has no amount at all).
 */
object SmsPrefilter {
    private val HINT = Regex(
        """Rs\.?|INR|₹|ரூ|PRAN|UAN|BALANCE|expir|valid|recharge|வேலிடிட்டி|செல்லுபடி|ரீசார்ஜ்|காலாவதி|#WV1""",
        RegexOption.IGNORE_CASE,
    )

    fun relevant(body: String): Boolean = HINT.containsMatchIn(body)
}
