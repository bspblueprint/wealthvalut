package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.HealthArea
import com.wealthvault.app.domain.calc.HealthReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up numbers. */
class HealthTest {
    private val healthy = HealthReport(
        emergencyMonths = 8.0, monthlyIncome = 200_000.0, lifeCover = 30_000_000.0, healthCover = 1_000_000.0,
        monthlyEmi = 18_000.0, debtToAssetPct = 12.0, goalsOnTrack = 2, goalsTotal = 2, hasAssets = true,
    )

    @Test fun nothing_to_flag_when_everything_is_fine() {
        assertTrue(healthy.alerts.isEmpty())
        assertTrue(HealthReport().alerts.isEmpty()) // no data yet: stay quiet
    }

    @Test fun flags_in_order_of_importance() {
        val r = healthy.copy(emergencyMonths = 2.5, lifeCover = 12_000_000.0, healthCover = 300_000.0, monthlyEmi = 95_000.0, goalsOnTrack = 1)
        assertEquals(listOf(HealthArea.EMERGENCY, HealthArea.LIFE_COVER, HealthArea.HEALTH_COVER, HealthArea.LOANS, HealthArea.GOALS), r.alerts.map { it.area })
        assertEquals("Emergency fund covers only 2.5 months of expenses (aim for 6)", r.alerts[0].message)
        assertEquals("Life cover is 5.0× your yearly income (aim for 10×)", r.alerts[1].message)
        assertEquals("EMIs take 47% of your monthly income (keep under 40%)", r.alerts[3].message)
        assertEquals("1 of 2 goals is behind", r.alerts[4].message)
    }

    @Test fun missing_cover_and_no_income_data() {
        val r = healthy.copy(monthlyIncome = null, lifeCover = 0.0, healthCover = 0.0, debtToAssetPct = 55.0)
        assertEquals(
            listOf("No life cover recorded", "No health insurance recorded", "Loans are 55% of your assets"),
            r.alerts.map { it.message },
        )
    }
}
