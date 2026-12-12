package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.GoldSip
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Made-up numbers. */
class GoldSipTest {
    private fun gold(extras: Map<String, String>) = Asset(
        id = 1, type = AssetType.GOLD_ETF, name = "Digital gold", quantity = 2.0, avgCost = 12_000.0,
        extras = mapOf(X.GOLD_KIND to GoldSip.DIGITAL, X.SIP_AMOUNT to "1000", X.SIP_DAY to "1") + extras,
    )

    @Test fun first_run_only_records_the_start() {
        val a = gold(emptyMap())
        assertTrue(GoldSip.needsStart(a))
        assertTrue(GoldSip.due(a, LocalDate.of(2026, 12, 5)).isEmpty())
        val started = GoldSip.markStart(a, LocalDate.of(2026, 12, 5))
        assertFalse(GoldSip.needsStart(started))
        // next SIP on 1 Jan; nothing before it
        assertTrue(GoldSip.due(started, LocalDate.of(2026, 12, 31)).isEmpty())
        assertEquals(listOf(LocalDate.of(2027, 1, 1)), GoldSip.due(started, LocalDate.of(2027, 1, 1)))
    }

    @Test fun missed_months_are_caught_up() {
        val a = gold(mapOf(X.SIP_LAST to "2026-10-01"))
        assertEquals(listOf(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), GoldSip.due(a, LocalDate.of(2026, 12, 5)))
        val fromDate = gold(mapOf(X.SIP_FROM to "2026-12-01"))
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), GoldSip.due(fromDate, LocalDate.of(2026, 12, 1)))
    }

    @Test fun grams_added_at_rate_plus_gst_and_average_cost_updated() {
        val a = gold(mapOf(X.SIP_LAST to "2026-11-01"))
        val (updated, buys) = GoldSip.apply(a, GoldSip.due(a, LocalDate.of(2026, 12, 1)), ratePerGram = 12_500.0)
        val g = 1000 / (12_500.0 * 1.03)
        assertEquals(1, buys.size)
        assertEquals(Math.round(g * 10_000) / 10_000.0, buys.single().grams, 0.0)
        assertEquals(2.0 + buys.single().grams, updated.quantity!!, 1e-9)
        assertEquals(Math.round((2 * 12_000.0 + 1000) / updated.quantity!! * 100) / 100.0, updated.avgCost!!, 0.0)
        assertEquals("2026-12-01", updated.extra(X.SIP_LAST))
        assertEquals(LocalDate.of(2026, 12, 1), GoldSip.log(updated).single().date)
        // running again the same day adds nothing
        assertTrue(GoldSip.due(updated, LocalDate.of(2026, 12, 1)).isEmpty())
    }

    @Test fun day_31_uses_month_end_and_other_types_are_ignored() {
        val a = gold(mapOf(X.SIP_DAY to "31", X.SIP_LAST to "2027-01-31"))
        assertEquals(listOf(LocalDate.of(2027, 2, 28)), GoldSip.due(a, LocalDate.of(2027, 3, 1)))
        val etf = a.copy(extras = a.extras + (X.GOLD_KIND to "Gold ETF"))
        assertTrue(GoldSip.due(etf, LocalDate.of(2027, 3, 1)).isEmpty())
    }
}
