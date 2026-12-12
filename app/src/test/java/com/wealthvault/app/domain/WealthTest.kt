package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.AssetSort
import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.Bucket
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.calc.Wealth
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.NetWorthSnapshot
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class WealthTest {
    private fun va(id: Long, type: AssetType, name: String, current: Double, invested: Double, currency: String = "INR") =
        ValuedAsset(Asset(id = id, type = type, name = name, currency = currency), AssetValuation(current, invested))

    // made-up numbers, shaped like the reference screenshot
    private val assets = listOf(
        va(1, AssetType.INDIAN_STOCK, "Stock A", 600_000.0, 550_000.0),
        va(2, AssetType.MUTUAL_FUND, "Flexi cap fund", 931_000.0, 860_000.0),
        va(3, AssetType.EPF, "EPF", 893_000.0, 0.0),
        va(4, AssetType.NPS, "NPS Tier I", 212_000.0, 173_600.0),
        va(5, AssetType.REAL_ESTATE, "3BHK", 4_500_000.0, 4_500_000.0),
        va(6, AssetType.BANK_ACCOUNT, "Savings", 57_000.0, 0.0),
        va(7, AssetType.US_STOCK, "US ETF", 100_000.0, 90_000.0, "USD"),
    )

    @Test fun groups_by_bucket_biggest_first_with_gain_over_costed_holdings() {
        val g = Wealth.groups(assets)
        // US holdings are their own group
        assertEquals(listOf(Bucket.REAL_ESTATE, Bucket.EQUITY, Bucket.RETIREMENT, Bucket.US, Bucket.CASH), g.map { it.bucket })
        val equity = g.first { it.bucket == Bucket.EQUITY }
        assertEquals(2, equity.assets.size)
        assertEquals(1_531_000.0, equity.current, 0.0)
        assertEquals(121_000.0, equity.gain, 0.0)
        assertEquals(listOf("US ETF"), g.first { it.bucket == Bucket.US }.assets.map { it.asset.name })
        val retirement = g.first { it.bucket == Bucket.RETIREMENT }
        assertEquals(listOf("EPF", "NPS Tier I"), retirement.assets.map { it.asset.name })
        // EPF has no cost basis, so only NPS counts towards the gain %
        assertEquals(38_400.0 / 173_600.0 * 100, retirement.gainPct!!, 1e-9)
        assertNull(g.first { it.bucket == Bucket.CASH }.gainPct)
    }

    @Test fun sort_and_search() {
        val byName = Wealth.groups(assets, AssetSort.NAME).first { it.bucket == Bucket.EQUITY }.assets.map { it.asset.name }
        assertEquals(listOf("Flexi cap fund", "Stock A"), byName)
        assertEquals(listOf("EPF"), Wealth.groups(assets, query = "epf").flatMap { it.assets }.map { it.asset.name })
    }

    @Test fun allocation_counts_investable_assets_only() {
        // the 3BHK, EPF and NPS are net worth but can't be rebalanced: left out
        val inv = Wealth.investable(assets)
        assertEquals(listOf("Stock A", "Flexi cap fund", "Savings", "US ETF"), inv.map { it.asset.name })
        val total = inv.sumOf { it.valuation.current }
        assertEquals(1_688_000.0, total, 0.0)
        val rows = Wealth.allocation(Wealth.byBucket(inv), Wealth.DEFAULT_TARGET)
        val eq = rows.first { it.bucket == Bucket.EQUITY }
        assertEquals(1_631_000.0 / total * 100, eq.actualPct, 1e-9)
        assertEquals(total * 0.60 - 1_631_000.0, eq.move, 1e-6) // reduce equity
        // no Real Estate / Retirement rows at all
        assertEquals(emptyList<Bucket>(), rows.map { it.bucket }.filter { it == Bucket.REAL_ESTATE || it == Bucket.RETIREMENT })
        // equity 96.6% vs 60, debt 0 vs 25, gold 0 vs 10; cash 3.4% vs 5% is within the band
        assertEquals(listOf(Bucket.EQUITY, Bucket.DEBT, Bucket.COMMODITIES), Wealth.offTarget(rows).map { it.bucket })
        assertEquals(100.0, Wealth.DEFAULT_TARGET.values.sum(), 0.0)
    }

    @Test fun age_based_target() {
        fun eq(age: Int?) = Wealth.targetFor(age).getValue(Bucket.EQUITY)
        assertEquals(70.0, eq(30), 0.0)
        assertEquals(60.0, eq(37), 0.0)   // 63 → rounded down to a multiple of 5
        assertEquals(40.0, eq(65), 0.0)   // never below 40
        assertEquals(75.0, eq(22), 0.0)   // never above 75
        listOf(22, 30, 37, 50, 65, null).forEach { assertEquals(100.0, Wealth.targetFor(it).values.sum(), 0.0) }
        assertEquals(45.0, Wealth.targetFor(60).getValue(Bucket.DEBT), 0.0)
    }

    @Test fun old_saved_target_is_rescaled_to_investable_buckets() {
        val old = mapOf(Bucket.EQUITY to 55.0, Bucket.RETIREMENT to 10.0, Bucket.DEBT to 10.0, Bucket.REAL_ESTATE to 10.0, Bucket.COMMODITIES to 10.0, Bucket.CASH to 5.0)
        val t = Wealth.normalize(old)
        assertEquals(mapOf(Bucket.EQUITY to 69.0, Bucket.DEBT to 13.0, Bucket.COMMODITIES to 12.0, Bucket.CASH to 6.0), t)
        assertEquals(100.0, t.values.sum(), 0.0)
        // a target already on investable buckets is kept as is
        assertEquals(Wealth.DEFAULT_TARGET, Wealth.normalize(Wealth.DEFAULT_TARGET))
    }

    @Test fun target_round_trip_must_add_to_100() {
        val t = Wealth.DEFAULT_TARGET
        assertEquals(t, Wealth.decodeTarget(Wealth.encodeTarget(t)))
        assertNull(Wealth.decodeTarget("EQUITY=60;DEBT=20"))
        assertNull(Wealth.decodeTarget(null))
    }

    @Test fun monthly_investments_count_buys_only() {
        fun t(d: LocalDate, amt: Double, c: TxnCategory, dir: TxnDirection = TxnDirection.OUT) =
            Transaction(date = d, amount = amt, direction = dir, category = c)
        val txns = listOf(
            t(LocalDate.of(2026, 1, 5), 4_500.0, TxnCategory.INVESTMENT),
            t(LocalDate.of(2026, 6, 5), 4_000.0, TxnCategory.INVESTMENT),
            t(LocalDate.of(2026, 6, 20), 1_000.0, TxnCategory.DIGI_GOLD),
            t(LocalDate.of(2026, 6, 25), 9_000.0, TxnCategory.INVESTMENT_PROCEEDS, TxnDirection.IN),
            t(LocalDate.of(2026, 6, 2), 700.0, TxnCategory.FOOD),
            t(LocalDate.of(2025, 11, 1), 99_999.0, TxnCategory.INVESTMENT), // outside the 12 months
        )
        val m = Wealth.monthlyInvestments(txns, YearMonth.of(2026, 12))
        assertEquals(12, m.size)
        assertEquals(YearMonth.of(2026, 1), m.first().first)
        assertEquals(4_500.0, m.first().second, 0.0)
        assertEquals(5_000.0, m.first { it.first == YearMonth.of(2026, 6) }.second, 0.0)
        assertEquals(9_500.0, m.sumOf { it.second }, 0.0)
    }

    @Test fun month_end_snapshots_and_geography() {
        val snaps = listOf(
            NetWorthSnapshot(LocalDate.of(2026, 10, 3), 6_000_000.0, 900_000.0),
            NetWorthSnapshot(LocalDate.of(2026, 10, 30), 6_100_000.0, 890_000.0),
            NetWorthSnapshot(LocalDate.of(2026, 11, 29), 6_300_000.0, 885_000.0),
        )
        val ends = Wealth.monthEnds(snaps)
        assertEquals(LocalDate.of(2026, 11, 29), ends.first().first.date)
        assertEquals(205_000.0, ends.first().second!!, 0.0)
        assertNull(ends.last().second)
        val geo = Wealth.geography(assets).toMap()
        assertEquals(100_000.0, geo.getValue("International"), 0.0)
    }
}
