package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.Lrs
import com.wealthvault.app.domain.calc.RemitPurpose
import com.wealthvault.app.domain.calc.Remittance
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Made-up remittances. */
class LrsTest {
    private val usdInr = 88.0

    @Test fun financial_year_runs_april_to_march() {
        assertEquals(2026, Lrs.fyStart(LocalDate.of(2026, 4, 1)))
        assertEquals(2025, Lrs.fyStart(LocalDate.of(2026, 3, 31)))
    }

    @Test fun year_usage_threshold_and_tcs() {
        val all = listOf(
            Remittance(1, LocalDate.of(2026, 5, 10), 440_000.0, 5_000.0, purpose = RemitPurpose.INVESTMENT, via = "Vested", fees = 500.0),
            Remittance(2, LocalDate.of(2026, 9, 2), 700_000.0, null, purpose = RemitPurpose.INVESTMENT, tcs = 28_000.0),
            Remittance(3, LocalDate.of(2026, 11, 20), 200_000.0, purpose = RemitPurpose.TOUR_PACKAGE, tcs = 4_000.0),
            Remittance(4, LocalDate.of(2026, 2, 1), 100_000.0, purpose = RemitPurpose.INVESTMENT), // previous FY
        )
        val y = Lrs.year(all, 2026, usdInr)
        assertEquals("FY 2026-27", y.label)
        assertEquals(3, y.remittances.size)
        assertEquals(5_000.0 + 700_000.0 / usdInr + 200_000.0 / usdInr, y.usd, 1e-6)
        assertEquals(1_140_000.0, y.thresholdUsed, 0.0) // tour package doesn't count
        assertEquals(0.0, y.thresholdLeft, 0.0)
        assertEquals(32_000.0, y.tcsPaid, 0.0)
        assertEquals(listOf(2026, 2025), Lrs.years(all, usdInr).map { it.fyStart })
    }

    @Test fun tcs_estimates_by_purpose() {
        // ₹4 lakh used; sending ₹8 lakh for investment: ₹2 lakh crosses the threshold at 20%
        assertEquals(40_000.0, Lrs.estimateTcs(800_000.0, RemitPurpose.INVESTMENT, 400_000.0), 1e-6)
        assertEquals(0.0, Lrs.estimateTcs(500_000.0, RemitPurpose.INVESTMENT, 400_000.0), 0.0)
        // already past the threshold: whole amount
        assertEquals(10_000.0, Lrs.estimateTcs(500_000.0, RemitPurpose.EDUCATION, 1_200_000.0), 1e-6)
        assertEquals(0.0, Lrs.estimateTcs(3_000_000.0, RemitPurpose.EDUCATION_LOAN, 2_000_000.0), 0.0)
        // tour package: 2% from the first rupee
        assertEquals(2_000.0, Lrs.estimateTcs(100_000.0, RemitPurpose.TOUR_PACKAGE, 0.0), 1e-6)
    }

    @Test fun foreign_summary_includes_fx_and_fees() {
        val us = ValuedAsset(Asset(id = 1, type = AssetType.US_STOCK, name = "US ETF", currency = "USD"), AssetValuation(1_320_000.0, 1_150_000.0))
        val india = ValuedAsset(Asset(id = 2, type = AssetType.MUTUAL_FUND, name = "Flexi cap"), AssetValuation(500_000.0, 400_000.0))
        val sent = listOf(
            Remittance(1, LocalDate.of(2025, 5, 1), 600_000.0, fees = 1_000.0),
            Remittance(2, LocalDate.of(2026, 5, 1), 600_000.0, fees = 1_000.0, tcs = 0.0),
            Remittance(3, LocalDate.of(2026, 6, 1), 300_000.0, purpose = RemitPurpose.TRAVEL),
        )
        val f = Lrs.foreign(listOf(us, india), sent, usdInr)
        assertEquals(listOf("US ETF"), f.holdings.map { it.asset.name })
        assertEquals(1_320_000.0 / usdInr, f.valueUsd, 1e-6)
        assertEquals(1_202_000.0, f.sentForInvesting, 0.0)
        assertEquals(118_000.0, f.gainOnMoneySent!!, 1e-6)
        assertEquals(170_000.0, f.gain, 1e-6)
    }
}
