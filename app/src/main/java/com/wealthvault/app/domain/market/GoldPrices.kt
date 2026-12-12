package com.wealthvault.app.domain.market

/** One purity's price, per gram and for the usual weights. */
data class GoldPriceRow(val label: String, val perGram: Double) {
    /** 1 sovereign / pavan = 8 g, as quoted in Tamil Nadu and Kerala. */
    val perSovereign: Double get() = perGram * 8
    val per10g: Double get() = perGram * 10
}

/**
 * Jewellery purities from the 24K (999) rate per gram. These are bullion-equivalent prices: the same
 * anywhere in India. A jeweller's board rate adds their margin, and making charges come on top.
 */
object GoldPrices {
    const val GST_PCT = 3.0

    fun rows(rate999PerGram: Double, withGst: Boolean): List<GoldPriceRow> {
        val k = if (withGst) 1 + GST_PCT / 100 else 1.0
        return listOf(
            GoldPriceRow("24K · 999", rate999PerGram * k),
            GoldPriceRow("22K · 916", rate999PerGram * 916 / 999 * k),
            GoldPriceRow("18K · 750", rate999PerGram * 750 / 999 * k),
        )
    }

    /** % change against the previous close, when the quote has one. */
    fun changePct(last: Double, prevClose: Double?): Double? =
        prevClose?.takeIf { it > 0 }?.let { (last - it) / it * 100 }
}
