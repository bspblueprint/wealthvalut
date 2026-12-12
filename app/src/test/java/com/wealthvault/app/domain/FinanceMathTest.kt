package com.wealthvault.app.domain

import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.GoalCalc
import com.wealthvault.app.domain.calc.LiabilityCalc
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.calc.Valuator
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.MarketContext
import com.wealthvault.app.domain.model.X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FinanceMathTest {

    private val today = LocalDate.of(2026, 12, 1)
    private val ctx = MarketContext(usdInr = 88.0, gold24kPerGram = 13_000.0, today = today)

    @Test fun emi_matches_bank_calculator() {
        // ₹50L @ 8.5% for 20 years → ₹43,391 (standard bank EMI)
        assertEquals(43_391.0, FinanceMath.emi(5_000_000.0, 8.5, 240), 1.0)
        assertEquals(1_000.0, FinanceMath.emi(12_000.0, 0.0, 12), 1e-9)
    }

    @Test fun outstanding_reaches_zero_at_end_of_tenure() {
        val emi = FinanceMath.emi(1_000_000.0, 9.0, 60)
        assertEquals(0.0, FinanceMath.outstandingAfter(1_000_000.0, 9.0, emi, 60), 1.0)
        assertEquals(60, FinanceMath.monthsToRepay(1_000_000.0, 9.0, emi))
    }

    @Test fun prepayment_reduces_tenure_and_interest() {
        val emi = FinanceMath.emi(5_000_000.0, 8.5, 240)
        val impact = FinanceMath.prepaymentImpact(5_000_000.0, 8.5, emi, 500_000.0)!!
        assertTrue(impact.monthsSaved > 30)
        assertTrue(impact.interestSaved > 1_000_000)
    }

    @Test fun fd_quarterly_compounding() {
        // ₹1L @ 7% quarterly for 1 year → 107,186
        assertEquals(107_186.0, FinanceMath.depositValue(100_000.0, 7.0, 1.0, 4), 1.0)
    }

    @Test fun required_sip_round_trips_with_fv() {
        val sip = FinanceMath.requiredSip(10_000_000.0, 12.0, 180)
        assertEquals(10_000_000.0, FinanceMath.sipFutureValue(sip, 12.0, 180), 1.0)
    }

    @Test fun epf_employer_split_respects_eps_ceiling() {
        // Basic 50,000: employer 12% = 6000, EPS = 1249.5, EPF = 4750.5
        assertEquals(4_750.5, FinanceMath.employerEpfShare(50_000.0), 0.01)
        val p = FinanceMath.epfProjection(500_000.0, 50_000.0, 8.25, 1)
        assertTrue(p.corpus > 500_000 + 12 * (6_000 + 4_750.5))
    }

    @Test fun esop_vesting_with_one_year_cliff() {
        val s = Valuator.vestingSchedule(4_800.0, LocalDate.of(2024, 1, 1), 12, 48, 3)
        assertEquals(1_200.0, s.first().units, 0.0) // 25% at cliff
        assertEquals(LocalDate.of(2025, 1, 1), s.first().date)
        assertEquals(4_800.0, s.last().cumulative, 0.0)
        assertEquals(13, s.size) // cliff + 12 quarterly events
    }

    @Test fun esop_value_counts_only_vested_in_net_worth() {
        val a = Asset(
            type = AssetType.ESOP_RSU, name = "Acme", quantity = 4_800.0, avgCost = 10.0, currentPrice = 30.0,
            currency = "USD", startDate = LocalDate.of(2024, 12, 1),
            extras = mapOf(X.GRANT_TYPE to "ESOP", X.CLIFF_MONTHS to "12", X.VESTING_MONTHS to "48", X.VEST_FREQUENCY to "3"),
        )
        val v = Valuator.value(a, ctx)
        // 2 years in: 50% vested = 2400 × (30-10) × 88
        assertEquals(2_400 * 20 * 88.0, v.current, 1.0)
        assertEquals(2_400 * 20 * 88.0, v.potential, 1.0)
    }

    @Test fun us_stock_uses_fx_and_buy_fx() {
        val a = Asset(type = AssetType.US_STOCK, name = "Apple", quantity = 10.0, avgCost = 150.0, currentPrice = 200.0, extras = mapOf(X.BUY_FX to "80"))
        val v = Valuator.value(a, ctx)
        assertEquals(10 * 200 * 88.0, v.current, 0.01)
        assertEquals(10 * 150 * 80.0, v.invested, 0.01)
    }

    @Test fun gold_22k_uses_purity_and_market_rate() {
        val a = Asset(type = AssetType.GOLD_PHYSICAL, name = "Jewellery", quantity = 100.0, extras = mapOf(X.PURITY to "22K"))
        assertEquals(100 * 13_000 * 0.916, Valuator.value(a, ctx).current, 0.01)
    }

    @Test fun mutual_fund_category_drives_asset_class() {
        val debt = Asset(type = AssetType.MUTUAL_FUND, name = "Liquid", extras = mapOf(X.MF_CATEGORY to "Liquid"))
        val intl = Asset(type = AssetType.MUTUAL_FUND, name = "Nasdaq FoF", extras = mapOf(X.MF_CATEGORY to "International"))
        assertEquals(AssetClass.DEBT, debt.assetClass)
        assertEquals(AssetClass.INTL_EQUITY, intl.assetClass)
    }

    @Test fun loan_status_midway() {
        val l = Liability(type = LiabilityType.HOME_LOAN, name = "Home", principal = 5_000_000.0, interestRate = 8.5, tenureMonths = 240, startDate = LocalDate.of(2021, 12, 1))
        val s = LiabilityCalc.status(l, today)
        assertEquals(60, s.paidMonths)
        assertEquals(180, s.remainingMonths)
        assertTrue(s.outstanding in 4_000_000.0..4_500_000.0)
    }

    @Test fun goal_on_track_when_sip_meets_requirement() {
        val g = Goal(name = "Education", targetAmount = 2_000_000.0, targetDate = today.plusYears(10), monthlyContribution = 0.0)
        val need = GoalCalc.status(g, today).requiredSip
        val s = GoalCalc.status(g.copy(monthlyContribution = need + 1), today)
        assertTrue(s.onTrack)
    }

    @Test fun summary_aggregates_net_worth() {
        val assets = listOf(
            Asset(type = AssetType.BANK_ACCOUNT, name = "HDFC", currentValue = 200_000.0),
            Asset(type = AssetType.EPF, name = "EPF", currentValue = 800_000.0),
        )
        val loans = listOf(Liability(type = LiabilityType.CREDIT_CARD, name = "Card", principal = 50_000.0))
        val s = PortfolioSummary.build(assets, loans, emptyList(), ctx)
        assertEquals(1_000_000.0, s.totalAssets, 0.01)
        assertEquals(950_000.0, s.netWorth, 0.01)
        assertEquals(800_000.0, s.retirementCorpus, 0.01)
        assertEquals(4.0, s.emergencyMonths(50_000.0)!!, 0.01)
    }

    @Test fun form_codec_round_trip() {
        val a = Asset(type = AssetType.MUTUAL_FUND, name = "Parag Parikh Flexi Cap", quantity = 123.456, avgCost = 55.5,
            startDate = LocalDate.of(2020, 4, 1), extras = mapOf(X.SCHEME_CODE to "122639", X.MF_CATEGORY to "Equity"))
        val back = FormCodec.formToAsset(a.type, 7, FormCodec.assetToForm(a), now = 0)
        assertEquals(a.copy(id = 7, updatedAt = 0), back)
        val errors = FormCodec.validate(AssetType.MUTUAL_FUND.fields, mapOf(AssetTypeKeys.NAME to "x", "quantity" to "abc"))
        assertNotNull(errors["quantity"])
        assertNotNull(errors["avgCost"])
        assertNull(errors["name"])
    }

    @Test fun indian_number_formatting() {
        assertEquals("₹1,23,45,678", Money.inr(12_345_678.0))
        assertEquals("₹999", Money.inr(999.0))
        assertEquals("₹1.23 Cr", Money.compact(12_345_678.0))
        assertEquals("₹45.6 L", Money.compact(4_560_000.0))
        assertEquals("-₹12.5K", Money.compact(-12_500.0))
    }
}

private object AssetTypeKeys { const val NAME = "name" }

class MoneyUnitsTest {
    @Test fun units_keep_integer_zeros() {
        assertEquals("1,200", Money.units(1200.0, 0))
        assertEquals("12.5", Money.units(12.5))
        assertEquals("10", Money.units(10.0))
    }
}
