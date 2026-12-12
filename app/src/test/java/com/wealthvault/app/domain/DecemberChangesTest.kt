package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.Bucket
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.calc.Usd
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.calc.Wealth
import com.wealthvault.app.domain.market.FxRates
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecemberChangesTest {
    @Test fun new_spending_categories() {
        assertTrue(TxnCategory.CAR_MAINTENANCE in TxnCategory.spendChoices)
        assertTrue(TxnCategory.BIKE_MAINTENANCE in TxnCategory.spendChoices)
        assertTrue(TxnCategory.CAN_WATER in TxnCategory.spendChoices)
        fun c(m: String) = TxnCategorizer.categorize(TxnDirection.OUT, "UPI payment to $m", m)
        assertEquals(TxnCategory.CAN_WATER, c("SRI WATER CAN SUPPLY"))
        assertEquals(TxnCategory.CAN_WATER, c("BISLERI DISTRIBUTOR"))
        assertEquals(TxnCategory.CAR_MAINTENANCE, c("GOMECHANIC"))
        assertEquals(TxnCategory.CAR_MAINTENANCE, c("ABC TYRES"))
        assertEquals(TxnCategory.BIKE_MAINTENANCE, c("ROYAL ENFIELD SERVICE"))
        assertEquals(TxnCategory.BIKE_MAINTENANCE, c("TVS MOTOR CO"))
        // milk and car wash unchanged
        assertEquals(TxnCategory.MILK, c("AAVIN"))
        assertEquals(TxnCategory.CAR_CLEANING, c("CAR WASH POINT"))
    }

    @Test fun usd_inr_from_rate_services() {
        val f = """{"amount":1.0,"base":"USD","date":"2026-12-04","rates":{"INR":92.98}}"""
        assertEquals(92.98, FxRates.inr(f)!!, 0.0)
        assertEquals(java.time.LocalDate.of(2026, 12, 4), FxRates.date(f))
        assertEquals(93.155299, FxRates.inr("""{"result":"success","rates":{"EUR":0.9,"INR":93.155299,"JPY":150}}""")!!, 1e-9)
        assertNull(FxRates.inr("""{"rates":{"INR":0.012}}""")) // INR→USD by mistake: not believable
        assertNull(FxRates.inr("""{"error":"x"}"""))
    }

    @Test fun us_investments_are_their_own_group_but_equity_in_the_target() {
        val us = ValuedAsset(Asset(type = AssetType.US_STOCK, name = "US ETF", quantity = 10.0, fxRate = 90.0), AssetValuation(90_000.0, 80_000.0))
        val in_ = ValuedAsset(Asset(type = AssetType.INDIAN_STOCK, name = "Stock"), AssetValuation(50_000.0, 40_000.0))
        assertEquals(listOf(Bucket.US, Bucket.EQUITY), Wealth.groups(listOf(us, in_)).map { it.bucket })
        assertEquals(mapOf(Bucket.EQUITY to 140_000.0), Wealth.byBucket(listOf(us, in_)))
        assertEquals(1_000.0, Usd.current(us, 85.0), 1e-9) // its own rate (90) wins over today's
        assertEquals("$1,000.00", Usd.format(1_000.0))
        assertEquals("$12.5K", Usd.format(12_500.0))
        assertEquals(Bucket.US, Bucket.forClass(com.wealthvault.app.domain.model.AssetClass.INTL_EQUITY))
    }
}
