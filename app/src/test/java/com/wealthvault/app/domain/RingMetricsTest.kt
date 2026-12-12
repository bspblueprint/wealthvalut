package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.calc.RingMetrics
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.MarketContext
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RingMetricsTest {
    private val ctx = MarketContext(88.0, 13_000.0, LocalDate.of(2026, 12, 1))

    @Test fun owned_owed_and_loans_repaid() {
        val assets = listOf(Asset(type = AssetType.BANK_ACCOUNT, name = "HDFC", currentValue = 1_000_000.0))
        val loans = listOf(
            Liability(type = LiabilityType.CAR_LOAN, name = "Car", principal = 400_000.0, interestRate = 9.0, tenureMonths = 60,
                startDate = LocalDate.of(2026, 12, 1), outstandingOverride = 300_000.0),
        )
        val m = RingMetrics.from(PortfolioSummary.build(assets, loans, emptyList(), ctx), 0.0)
        assertEquals(700_000.0, m.netWorth, 0.01)
        assertEquals(listOf("Owned", "Owed", "Loans repaid"), m.rings.map { it.label })
        assertEquals(0.70, m.rings[0].fraction, 1e-9)
        assertEquals(0.30, m.rings[1].fraction, 1e-9)
        assertEquals(0.25, m.rings[2].fraction, 1e-9)
        assertEquals("70%", m.rings[0].caption)
    }

    @Test fun emergency_ring_when_no_emi_loans() {
        val assets = listOf(Asset(type = AssetType.BANK_ACCOUNT, name = "SBI", currentValue = 300_000.0))
        val m = RingMetrics.from(PortfolioSummary.build(assets, emptyList(), emptyList(), ctx), 100_000.0)
        assertEquals("Emergency fund", m.rings[2].label)
        assertEquals(0.5, m.rings[2].fraction, 1e-9) // 3 of 6 months
        assertEquals(1.0, m.rings[0].fraction, 1e-9)
        assertEquals(0.0, m.rings[1].fraction, 1e-9)
    }

    @Test fun debt_larger_than_assets_caps_rings() {
        val assets = listOf(Asset(type = AssetType.CASH, name = "Cash", currentValue = 100.0))
        val loans = listOf(Liability(type = LiabilityType.CREDIT_CARD, name = "Card", principal = 500.0))
        val m = RingMetrics.from(PortfolioSummary.build(assets, loans, emptyList(), ctx), 0.0)
        assertEquals(0.0, m.rings[0].fraction, 1e-9)
        assertEquals(1.0, m.rings[1].fraction, 1e-9)
        assertEquals(2, m.rings.size)
    }
}
