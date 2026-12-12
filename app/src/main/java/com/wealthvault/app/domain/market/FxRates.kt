package com.wealthvault.app.domain.market

/** USD → INR from free, key-less public rate services (replies are small JSON). */
object FxRates {
    /** Frankfurter: ECB reference rates, published each working day. */
    const val FRANKFURTER = "https://api.frankfurter.dev/v1/latest?base=USD&symbols=INR"
    /** ExchangeRate-API's open endpoint: updated once a day. Used if Frankfurter can't be reached. */
    const val OPEN_ER = "https://open.er-api.com/v6/latest/USD"

    private val INR = Regex(""""INR"\s*:\s*([0-9]+(?:\.[0-9]+)?)""")
    private val DATE = Regex(""""date"\s*:\s*"(\d{4}-\d{2}-\d{2})"""")

    /** The INR rate in a reply, if it's a believable one (₹50–₹200 per dollar). */
    fun inr(json: String): Double? = INR.find(json)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it in 50.0..200.0 }

    /** "2026-12-04" from a Frankfurter reply. */
    fun date(json: String): java.time.LocalDate? = DATE.find(json)?.groupValues?.get(1)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
}
