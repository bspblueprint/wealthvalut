package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.Attention
import com.wealthvault.app.domain.calc.AttentionKind
import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.BalancePoint
import com.wealthvault.app.domain.calc.BillsSummary
import com.wealthvault.app.domain.calc.Compare
import com.wealthvault.app.domain.calc.Fresh
import com.wealthvault.app.domain.calc.GoldSip
import com.wealthvault.app.domain.calc.Period
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.calc.PrepayVsInvest
import com.wealthvault.app.domain.calc.Reconcile
import com.wealthvault.app.domain.calc.Review
import com.wealthvault.app.domain.calc.Setup
import com.wealthvault.app.domain.calc.Tax
import com.wealthvault.app.domain.calc.TxnFilters
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.calc.Valuator
import com.wealthvault.app.domain.calc.Wealth
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.MarketContext
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The expert-review changes: restricted cash, digital gold, balance check, tax, compare, Home attention. Made-up numbers only. */
class ReviewItemsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 5)
    private val ctx = MarketContext(usdInr = 88.0, gold24kPerGram = 10_000.0, today = today)
    private fun at(d: LocalDate, h: Int = 10) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    // ------------------------------------------------------------------ restricted cash

    @Test fun meal_and_metro_cards_are_not_emergency_money() {
        val assets = listOf(
            Asset(id = 1, type = AssetType.BANK_ACCOUNT, name = "Bank ••1111", currentValue = 100_000.0),
            Asset(id = 2, type = AssetType.BANK_ACCOUNT, name = "Pluxee Meal Card ••2222", currentValue = 4_000.0),
            Asset(id = 3, type = AssetType.BANK_ACCOUNT, name = "Metro", currentValue = 500.0, extras = mapOf(X.RESTRICTED to "1")),
        )
        assertFalse(assets[0].isRestricted)
        assertTrue(assets[1].isRestricted) // by name
        assertTrue(assets[2].isRestricted) // by flag
        val s = PortfolioSummary.build(assets, emptyList(), emptyList(), ctx)
        assertEquals(104_500.0, s.totalAssets, 0.0)  // still net worth
        assertEquals(100_000.0, s.emergencyCorpus, 0.0)
        assertEquals(4_500.0, s.restrictedCash, 0.0)
        assertEquals(100_000.0, s.investableAssets, 0.0)
        assertEquals(10.0, s.emergencyMonths(10_000.0)!!, 1e-9)
    }

    @Test fun new_meal_card_from_sms_is_flagged_restricted() {
        val sms = "Rs. 90.00 spent from Pluxee Meal Card wallet, card no.xx9999 on 3-12-2026 14:10:59 at Cafe Test . Avl bal Rs.1234.50. Not you call 18000000000"
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("VM-PLUXEE", sms, at(today))), emptyList(), emptyList(), emptyMap(), emptySet(), zone, at(today, 12))
        val card = plan.assetUpserts.single()
        assertEquals("1", card.extra(X.RESTRICTED))
        assertTrue(card.isRestricted)
        // and every balance seen is kept for the balance check
        assertEquals(listOf(1234.5), plan.balancePoints.map { it.balance })
    }

    @Test fun vehicles_are_not_investable() {
        val car = ValuedAsset(Asset(type = AssetType.VEHICLE, name = "Car"), AssetValuation(500_000.0, 800_000.0))
        val fund = ValuedAsset(Asset(type = AssetType.MUTUAL_FUND, name = "Fund"), AssetValuation(100_000.0, 90_000.0))
        assertEquals(listOf("Fund"), Wealth.investable(listOf(car, fund)).map { it.asset.name })
    }

    // ------------------------------------------------------------------ digital gold

    @Test fun digital_gold_is_valued_at_sell_price() {
        val digital = Asset(type = AssetType.GOLD_ETF, name = "Digital gold", quantity = 10.0, avgCost = 10_300.0, extras = mapOf(X.GOLD_KIND to GoldSip.DIGITAL))
        assertEquals(10 * 10_000.0 * (1 - GoldSip.SELL_SPREAD), Valuator.value(digital, ctx).current, 1e-6)
        // an explicit price you entered wins
        assertEquals(98_000.0, Valuator.value(digital.copy(currentPrice = 9_800.0), ctx).current, 1e-6)
        // SGBs still at the market rate
        val sgb = Asset(type = AssetType.SGB, name = "SGB", quantity = 10.0)
        assertEquals(100_000.0, Valuator.value(sgb, ctx).current, 1e-6)
    }

    // ------------------------------------------------------------------ balance check

    private fun txn(d: LocalDate, amt: Double, dir: TxnDirection, h: Int = 11, last4: String = "1111", sms: Boolean = true) = Transaction(
        date = d, amount = amt, direction = dir, category = TxnCategory.OTHER, accountLast4 = last4,
        fingerprint = if (sms) "${at(d, h)}|$amt|${dir.name}|$last4" else null,
        source = if (sms) Transaction.SOURCE_SMS else Transaction.SOURCE_MANUAL,
    )

    @Test fun balance_check_finds_payments_without_sms() {
        val d1 = today.minusDays(10)
        val points = listOf(BalancePoint("1111", at(d1, 9), 50_000.0), BalancePoint("1111", at(today, 18), 41_000.0), BalancePoint("2222", at(today), 5.0))
        val txns = listOf(
            txn(d1, 2_000.0, TxnDirection.OUT, h = 8),            // before the first balance: not counted
            txn(d1.plusDays(2), 5_000.0, TxnDirection.OUT),
            txn(d1.plusDays(4), 1_000.0, TxnDirection.IN),
            txn(today, 3_000.0, TxnDirection.OUT, last4 = "9999"), // other account
        )
        val c = Reconcile.check("1111", points, txns, zone)!!
        assertEquals(-9_000.0, c.actualChange, 0.0)
        assertEquals(-4_000.0, c.recordedNet, 0.0)
        assertEquals(2, c.txnCount)
        assertEquals(-5_000.0, c.unexplained, 0.0)
        assertFalse(c.matches)
        // adding the gap as one entry of your own (no SMS time, dated the last balance's day) closes it
        val fixed = Reconcile.check("1111", points, txns + txn(today, 5_000.0, TxnDirection.OUT, sms = false), zone)!!
        assertTrue(fixed.matches)
        // a single balance: nothing to compare
        assertNull(Reconcile.check("2222", points, txns, zone))
    }

    @Test fun balance_check_matches_3_digit_masks_and_uses_a_30_day_window() {
        val old = today.minusDays(60)
        val points = listOf(
            BalancePoint("668", at(old), 1_000.0),
            BalancePoint("668", at(today.minusDays(40)), 2_000.0),
            BalancePoint("668", at(today.minusDays(20)), 3_000.0),
            BalancePoint("668", at(today), 2_500.0),
        )
        val c = Reconcile.check("9668", points, listOf(txn(today.minusDays(5), 500.0, TxnDirection.OUT, last4 = "9668")), zone)!!
        // from the last balance at or before 30 days back (40 days ago), to the newest
        assertEquals(2_000.0, c.from.balance, 0.0)
        assertEquals(500.0, c.actualChange, 0.0)
        assertEquals(1_000.0, c.unexplained, 0.0)
    }

    // ------------------------------------------------------------------ review & compare

    @Test fun uncategorised_entries_are_listed_for_review() {
        val list = listOf(
            txn(today, 100.0, TxnDirection.OUT),
            txn(today, 100.0, TxnDirection.IN).copy(category = TxnCategory.OTHER_INCOME),
            txn(today, 100.0, TxnDirection.OUT).copy(custom = "Pets"),           // your own category: done
            txn(today.minusDays(200), 100.0, TxnDirection.OUT),                     // too old
            txn(today, 100.0, TxnDirection.OUT).copy(category = TxnCategory.SALARY),
        )
        assertEquals(2, Review.pending(list, today).size)
        assertEquals(setOf(Cat(TxnCategory.OTHER).key, Cat(TxnCategory.OTHER_INCOME).key), Review.KEYS)
    }

    @Test fun compare_uses_same_days_elapsed_and_last_year() {
        fun spend(d: LocalDate, a: Double) = Transaction(date = d, amount = a, direction = TxnDirection.OUT, category = TxnCategory.GROCERIES)
        val txns = listOf(
            spend(LocalDate.of(2026, 12, 3), 1_200.0),
            spend(LocalDate.of(2026, 11, 4), 1_000.0),
            spend(LocalDate.of(2026, 11, 20), 9_000.0),   // after 5 Nov: not in the like-for-like comparison
            spend(LocalDate.of(2025, 12, 2), 600.0),
        )
        val dec = Period("Dec", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        val c = Compare.of(txns, dec, TxnFilters(), today)
        assertEquals(1_200.0, c.current.spend, 0.0)
        assertEquals(1_000.0, c.previous.spend, 0.0)
        assertEquals("last month", c.previousLabel)
        assertEquals(600.0, c.yearAgo!!.spend, 0.0)
        assertEquals(20.0, com.wealthvault.app.domain.calc.PeriodCompare.change(c.current.spend, c.previous.spend)!!, 1e-9)
        assertNull(com.wealthvault.app.domain.calc.PeriodCompare.change(5.0, 0.0))
        // a 12-month period: "previous" already is last year
        val year = Period("2026", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
        assertNull(Compare.of(txns, year, TxnFilters(), today).yearAgo)
    }

    // ------------------------------------------------------------------ Home

    @Test fun needs_attention_orders_urgent_first() {
        val upcoming = listOf(
            UpcomingEvent(today.plusDays(2), "Broadband", "Bill", 999.0),
            UpcomingEvent(today.plusDays(20), "DTH", "Bill", 300.0),
        )
        val items = Attention.build(today, BillsSummary(0.0, 0.0, 0.0, 1, 450.0), upcoming, toReview = 3, balanceGaps = emptyList(), staleHoldings = 0, healthAlerts = emptyList())
        assertEquals(listOf(AttentionKind.OVERDUE, AttentionKind.DUE_SOON, AttentionKind.REVIEW), items.map { it.kind })
        assertTrue(items[0].urgent)
        assertTrue(items[1].title.startsWith("1 payment due"))
        assertTrue(Attention.build(today, null, emptyList(), 0, emptyList(), 0, emptyList()).isEmpty())
    }

    @Test fun setup_checklist() {
        val s = Setup.steps(sms = true, ownAccounts = false, notifications = true, appLock = false, backup = false)
        assertEquals(5, s.size)
        assertEquals(listOf("sms", "notifications"), s.filter { it.done }.map { it.id })
    }

    @Test fun freshness_labels() {
        val nav = Asset(type = AssetType.MUTUAL_FUND, name = "Fund", currentPrice = 50.0, extras = mapOf(X.NAV_DATE to "04-Dec-2026"))
        assertEquals("price as of yesterday", Fresh.of(nav, today, zone)!!.label)
        assertFalse(Fresh.of(nav, today, zone)!!.stale)
        val old = nav.copy(extras = mapOf(X.NAV_DATE to "20-Nov-2026"))
        assertTrue(Fresh.of(old, today, zone)!!.stale)
        assertTrue(Fresh.of(Asset(type = AssetType.INDIAN_STOCK, name = "X", quantity = 1.0), today, zone)!!.estimated)
        val bank = Asset(type = AssetType.BANK_ACCOUNT, name = "B", updatedAt = at(today.minusDays(60)))
        assertTrue(Fresh.of(bank, today, zone)!!.stale)
    }

    // ------------------------------------------------------------------ tax

    @Test fun equity_gains_split_long_and_short_term() {
        fun eq(name: String, gain: Double, since: LocalDate?) =
            ValuedAsset(Asset(type = AssetType.INDIAN_STOCK, name = name, startDate = since), AssetValuation(100_000.0 + gain, 100_000.0))
        val g = Tax.unrealisedGains(
            listOf(eq("Old", 200_000.0, today.minusYears(2)), eq("New", 10_000.0, today.minusMonths(3)), eq("Unknown", 5_000.0, null)),
            today,
        )
        assertEquals(200_000.0, g.longTerm, 0.0)
        assertEquals(10_000.0, g.shortTerm, 0.0)
        assertEquals(5_000.0, g.unknown, 0.0)
        assertEquals(125_000.0, g.taxFreeRoom, 0.0)
        // (2,00,000 − 1,25,000) × 12.5% + 10,000 × 20%
        assertEquals(75_000.0 * 0.125 + 2_000.0, g.taxIfSoldNow, 1e-6)
        // debt funds aren't "equity" for these rates
        val debt = ValuedAsset(Asset(type = AssetType.MUTUAL_FUND, name = "Debt", extras = mapOf(X.MF_CATEGORY to "Debt")), AssetValuation(1.0, 1.0))
        assertFalse(Tax.isEquity(debt))
    }

    @Test fun old_regime_deductions() {
        val assets = listOf(
            ValuedAsset(Asset(type = AssetType.PPF, name = "PPF", extras = mapOf(X.YEARLY_CONTRIBUTION to "50000")), AssetValuation(1.0, 1.0)),
            ValuedAsset(Asset(type = AssetType.EPF, name = "EPF", extras = mapOf(X.MONTHLY_BASIC to "40000")), AssetValuation(1.0, 1.0)),
        )
        val policies = listOf(
            InsurancePolicy(type = InsuranceType.TERM_LIFE, insurer = "A", sumAssured = 1e7, premium = 12_000.0),
            InsurancePolicy(type = InsuranceType.HEALTH, insurer = "B", sumAssured = 5e5, premium = 18_000.0),
            InsurancePolicy(type = InsuranceType.CORPORATE_HEALTH, insurer = "C", sumAssured = 5e5, premium = 9_000.0),
        )
        val d = Tax.deductions(assets, policies, 250_000.0 to 60_000.0)
        // 12,000 life + 50,000 PPF + 57,600 EPF (12% of 40,000 × 12) + 60,000 principal
        assertEquals(179_600.0, d.sec123Total, 1e-6)
        assertEquals(150_000.0, d.sec123Used, 0.0)
        assertEquals(0.0, d.sec123Room, 0.0)
        assertEquals(18_000.0, d.sec126Total, 0.0) // employer cover left out
        assertEquals(200_000.0, d.homeInterestAllowed, 0.0)
    }

    @Test fun prepay_vs_invest() {
        // ₹30 L at 8.5%, ₹30k EMI; ₹5 L lump sum
        val low = PrepayVsInvest.compare(3_000_000.0, 8.5, 30_000.0, 500_000.0, 6.0, oldRegime = false, slabPct = 0.0, yearlyInterest = 250_000.0)!!
        assertTrue(low.prepayWins)
        assertTrue(low.monthsSaved > 0 && low.interestSaved > 0)
        val high = PrepayVsInvest.compare(3_000_000.0, 8.5, 30_000.0, 500_000.0, 14.0, oldRegime = false, slabPct = 0.0, yearlyInterest = 250_000.0)!!
        assertFalse(high.prepayWins)
        val be = high.breakEvenReturn!!
        assertTrue("break-even $be", be in 6.0..14.0)
        // the old-regime deduction lowers the loan's real cost
        val old = PrepayVsInvest.compare(3_000_000.0, 8.5, 30_000.0, 500_000.0, 10.0, oldRegime = true, slabPct = 30.0, yearlyInterest = 150_000.0)!!
        assertEquals(8.5 * 0.7, old.effectiveLoanRate, 1e-9)
        assertNull(PrepayVsInvest.compare(3_000_000.0, 8.5, 30_000.0, 0.0, 10.0, false, 0.0, 0.0))
        assertNotNull(old)
    }
}

class SmsExplainTest {
    @Test fun explains_an_airtel_recharge() {
        val today = java.time.LocalDate.of(2026, 12, 8)
        val sms = "வணக்கம், உங்கள் ஏர்டெல் எண் 9000000123 இல் ரூ1099 ரீசார்ஜ் வெற்றிகரமாக கிரெடிட் செய்யப்பட்டுள்ளது, உங்கள் பேக் 31-10-2026 லிருந்து தொடங்கும் மற்றும் 22-01-2027 வரை செல்லுபடியாகும்."
        val bill = com.wealthvault.app.domain.model.RecurringExpense(
            id = 5, name = "Airtel prepaid", category = com.wealthvault.app.domain.model.ExpenseCategory.MOBILE_PREPAID, amount = 349.0,
            frequency = com.wealthvault.app.domain.model.ExpenseFrequency.DAYS_28, anchorDate = java.time.LocalDate.of(2026, 10, 31),
            keywords = listOf("AIRTEL"), createdOn = java.time.LocalDate.of(2026, 1, 1),
        )
        val lines = com.wealthvault.app.domain.sms.SmsExplain.explain(sms, null, today, listOf(bill))
        assertTrue(lines.joinToString("\n"), lines.any { it.startsWith("Plan: AIRTEL mobile ••0123") && it.contains("84 days") })
        assertTrue(lines.joinToString("\n"), lines.any { it.startsWith("Updates “Airtel prepaid”") && it.contains("every 84 days") })
        assertEquals(listOf("Skipped: no amount, balance or validity words, so no reader looks at it."), com.wealthvault.app.domain.sms.SmsExplain.explain("Happy Deepavali", null, today, emptyList()))
    }
}
