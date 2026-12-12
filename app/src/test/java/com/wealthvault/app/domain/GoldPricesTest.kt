package com.wealthvault.app.domain

import com.wealthvault.app.domain.market.GoldPrices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoldPricesTest {
    @Test fun purities_weights_and_gst() {
        val r = GoldPrices.rows(10_000.0, withGst = false)
        assertEquals(listOf("24K · 999", "22K · 916", "18K · 750"), r.map { it.label })
        assertEquals(10_000.0, r[0].perGram, 1e-9)
        assertEquals(9169.17, r[1].perGram, 0.01)
        assertEquals(7507.51, r[2].perGram, 0.01)
        assertEquals(80_000.0, r[0].perSovereign, 1e-6)
        assertEquals(100_000.0, r[0].per10g, 1e-6)
        assertEquals(10_300.0, GoldPrices.rows(10_000.0, withGst = true)[0].perGram, 1e-6)
        assertEquals(2.0, GoldPrices.changePct(10_200.0, 10_000.0)!!, 1e-9)
        assertNull(GoldPrices.changePct(10_200.0, null))
    }
}
