package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.Insights
import com.wealthvault.app.domain.calc.Periods
import com.wealthvault.app.domain.calc.TxnFilters
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Made-up accounts 1111 (salary) and 2222. */
class InsightsTest {
    private val today = LocalDate.of(2026, 12, 5)
    private var id = 0L
    private fun t(d: LocalDate, amt: Double, dir: TxnDirection, cat: TxnCategory, acct: String? = "1111") =
        Transaction(id = ++id, date = d, amount = amt, direction = dir, category = cat, accountLast4 = acct)

    private val txns = listOf(
        t(LocalDate.of(2026, 4, 30), 100_000.0, TxnDirection.IN, TxnCategory.SALARY),
        t(LocalDate.of(2026, 5, 1), 40_000.0, TxnDirection.OUT, TxnCategory.SELF_TRANSFER),
        t(LocalDate.of(2026, 5, 1), 40_000.0, TxnDirection.IN, TxnCategory.SELF_TRANSFER, "2222"),
        t(LocalDate.of(2026, 5, 3), 2_000.0, TxnDirection.OUT, TxnCategory.FOOD, "2222"),
        t(LocalDate.of(2026, 5, 9), 5_000.0, TxnDirection.OUT, TxnCategory.INVESTMENT),
        t(LocalDate.of(2026, 8, 2), 3_500.0, TxnDirection.OUT, TxnCategory.TRAVEL),
        t(LocalDate.of(2026, 2, 2), 1_000.0, TxnDirection.OUT, TxnCategory.FOOD),
        t(LocalDate.of(2025, 11, 2), 500.0, TxnDirection.OUT, TxnCategory.FOOD),
    )

    @Test fun periods() {
        assertEquals(LocalDate.of(2026, 4, 1), Periods.fy(2026).from)
        assertEquals("FY 2026-27", Periods.fy(2026).label)
        val q = Periods.quarter(2026, 3, fy = true)
        assertEquals(LocalDate.of(2026, 10, 1), q.from)
        assertEquals(LocalDate.of(2026, 12, 31), q.to)
        assertEquals("Q3 FY 2026-27 · Oct–Dec", q.label)
        assertEquals(LocalDate.of(2026, 4, 1), Periods.quarter(2026, 2, fy = false).from)
        assertEquals(12, Periods.lastMonths(12, today).months(today))
        assertEquals(9, Periods.fy(2026).months(today)) // Apr–Dec so far
    }

    @Test fun transfers_are_neither_income_nor_spend() {
        val y = Insights.totals(txns, Periods.calendarYear(2026), TxnFilters(), today)
        assertEquals(100_000.0, y.income, 0.0)
        assertEquals(6_500.0, y.spend, 0.0)
        assertEquals(5_000.0, y.invested, 0.0)
        assertEquals(40_000.0, y.transferred, 0.0)
        assertEquals(5.0, y.investedPctOfIncome!!, 1e-9)
        assertEquals(listOf(TxnCategory.TRAVEL, TxnCategory.FOOD), y.byCategory.map { it.first.base })
        assertEquals(6_500.0 / 12, y.spendPerMonth, 1e-9) // 12 months
    }

    @Test fun filters_years_and_quarters() {
        val acct = Insights.totals(txns, Periods.calendarYear(2026), TxnFilters(accounts = setOf("2222")), today)
        assertEquals(2_000.0, acct.spend, 0.0)
        assertEquals(0.0, acct.income, 0.0)
        val food = Insights.totals(txns, Periods.calendarYear(2026), TxnFilters(categories = setOf(Cat(TxnCategory.FOOD).key)), today)
        assertEquals(3_000.0, food.spend, 0.0)

        val cal = Insights.years(txns, fy = false, TxnFilters(), today)
        assertEquals(listOf("2026", "2025"), cal.map { it.first.label })
        assertEquals(500.0, cal[1].second.spend, 0.0)
        val fys = Insights.years(txns, fy = true, TxnFilters(), today)
        assertEquals(listOf("FY 2026-27", "FY 2025-26"), fys.map { it.first.label })
        assertEquals(1_500.0, fys[1].second.spend, 0.0) // Nov 2025 + Feb 2026

        val q = Insights.quarters(txns, 2026, fy = true, TxnFilters(), today)
        assertEquals(listOf(2_000.0, 3_500.0, 0.0, 0.0), q.map { it.second.spend })
    }

    @Test fun finds_the_other_side_of_a_transfer() {
        val out = txns[1]
        assertEquals(txns[2].id, Insights.counterpart(out, txns)!!.id)
        assertNull(Insights.counterpart(txns[3], txns)) // ₹2,000 food has no mirror
        assertEquals(125L, Insights.daysSinceLast(txns, setOf(com.wealthvault.app.domain.model.TxnKind.SPEND), today))
    }

    @Test fun lifetime_totals_and_monthly_averages() {
        val (p, t) = Insights.lifetime(txns, TxnFilters(), today)!!
        assertEquals(LocalDate.of(2025, 11, 2), p.from)
        assertEquals("All time", p.label)
        assertEquals(14, t.months) // Nov 2025 to Dec 2026
        assertEquals(100_000.0, t.income, 0.01)
        assertEquals(7_000.0, t.spend, 0.01) // self-transfers and the investment aren't spending
        assertEquals(5_000.0, t.invested, 0.01)
        val food = Insights.monthlyAverages(t).first { it.cat == Cat(TxnCategory.FOOD) }
        assertEquals(3_500.0, food.total, 0.01)
        assertEquals(250.0, food.perMonth, 0.01)
        assertEquals(Cat(TxnCategory.SALARY), Insights.monthlyAverages(t, income = true).single().cat)

        // with an account filter it starts at that account's first entry
        val (p2, t2) = Insights.lifetime(txns, TxnFilters(accounts = setOf("2222")), today)!!
        assertEquals(LocalDate.of(2026, 5, 1), p2.from)
        assertEquals(8, t2.months)
        assertEquals(2_000.0, t2.spend, 0.01)
        assertNull(Insights.lifetime(emptyList(), TxnFilters(), today))
    }

    @Test fun biggest_single_expenses() {
        val p = Periods.lastMonths(12, today)
        val top = Insights.biggest(txns, p, TxnFilters(), n = 2)
        // the 40k own-account transfer and the 5k investment aren't spends
        assertEquals(listOf(3_500.0, 2_000.0), top.map { it.amount })
        assertEquals(TxnCategory.TRAVEL, top[0].category)
        assertEquals(listOf(2_000.0), Insights.biggest(txns, p, TxnFilters(accounts = setOf("2222"))).map { it.amount })
    }
}
