package com.wealthvault.app.invest

import com.wealthvault.app.domain.invest.Close
import com.wealthvault.app.domain.invest.InvestData
import com.wealthvault.app.domain.invest.PriceAlerts
import com.wealthvault.app.domain.invest.RiskQuiz
import com.wealthvault.app.domain.invest.StockStats
import com.wealthvault.app.domain.invest.SurplusCalc
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InvestTrialTest {

    private fun cat(kind: TxnKind) = TxnCategory.entries.first { it.kind == kind }

    @Test fun surplus_averages_last_complete_months() {
        val today = LocalDate.of(2026, 12, 12)
        val txns = (1..3).flatMap { m ->
            val d = today.minusMonths(m.toLong()).withDayOfMonth(5)
            listOf(
                Transaction(date = d, amount = 100_000.0, direction = TxnDirection.IN, category = cat(TxnKind.INCOME)),
                Transaction(date = d, amount = 60_000.0, direction = TxnDirection.OUT, category = cat(TxnKind.SPEND)),
                Transaction(date = d, amount = 10_000.0, direction = TxnDirection.OUT, category = cat(TxnKind.INVEST)),
            )
        } + Transaction(date = today, amount = 999_999.0, direction = TxnDirection.IN, category = cat(TxnKind.INCOME)) // current month ignored
        val s = SurplusCalc.compute(txns, today)!!
        assertEquals(3, s.months.size)
        assertEquals(30_000.0, s.monthly, 0.01)
        assertEquals(30.0, s.pctOfIncome!!, 0.01)
    }

    @Test fun surplus_null_without_income() {
        assertNull(SurplusCalc.compute(emptyList(), LocalDate.of(2026, 12, 12)))
    }

    @Test fun quiz_profiles_span_the_range() {
        val low = List(RiskQuiz.questions.size) { 0 }
        val high = RiskQuiz.questions.map { it.options.lastIndex }
        assertEquals(RiskQuiz.Profile.CONSERVATIVE, RiskQuiz.profile(RiskQuiz.score(low)!!))
        assertEquals(RiskQuiz.Profile.AGGRESSIVE, RiskQuiz.profile(RiskQuiz.score(high)!!))
        assertNull(RiskQuiz.score(listOf(0)))
        RiskQuiz.Profile.entries.forEach { assertEquals(100, it.stocksPct + it.fundsPct + it.fdPct) }
        val (a, b, c) = RiskQuiz.split(RiskQuiz.Profile.BALANCED, 10_000.0)
        assertEquals(10_000.0, a + b + c, 0.01)
    }

    @Test fun alerts_fire_once_in_the_right_direction() {
        val up = PriceAlerts.create(1, "infy", 2000.0, 1800.0, 0)
        assertTrue(up.above); assertEquals("INFY", up.symbol)
        assertFalse(PriceAlerts.hits(up, 1999.0))
        assertTrue(PriceAlerts.hits(up, 2000.5))
        val down = PriceAlerts.create(2, "TCS", 3000.0, 3500.0, 0)
        assertFalse(down.above)
        assertTrue(PriceAlerts.hits(down, 2990.0))
        assertFalse(PriceAlerts.hits(down.copy(triggeredAt = 1), 2990.0))
    }

    @Test fun fundamentals_from_nse_style_quote() {
        val tree = mapOf(
            "info" to mapOf("symbol" to "INFY", "companyName" to "Infosys Limited", "industry" to "IT - Software"),
            "metadata" to mapOf("pdSymbolPe" to "24.5", "pdSectorPe" to 30.1),
            "securityInfo" to mapOf("faceValue" to 5),
            "priceInfo" to mapOf("lastPrice" to 1850.0, "perChange365d" to "12.3"),
        )
        val f = StockStats.fundamentals(tree)
        assertEquals(24.5, f.pe!!, 0.0)
        assertEquals(30.1, f.sectorPe!!, 0.0)
        assertEquals(5.0, f.faceValue!!, 0.0)
        assertEquals(12.3, f.change365d!!, 0.0)
        assertEquals("IT - Software", f.industry)
        assertNull(f.dividendYield)
    }

    @Test fun history_parses_and_gives_returns() {
        val end = LocalDate.of(2026, 12, 11)
        val rows = (0..400).map { i ->
            val d = end.minusDays(i.toLong())
            mapOf("CH_TIMESTAMP" to d.toString(), "CH_CLOSING_PRICE" to (1000.0 + (400 - i)))
        }
        val closes = StockStats.closes(mapOf("data" to rows))
        assertEquals(401, closes.size)
        val p = StockStats.performance(closes, "NSE history")
        assertNotNull(p.y1)
        assertTrue(p.y1!! > 0)
        assertEquals(LocalDate.of(2026, 12, 10), StockStats.closes(listOf(mapOf("date" to "10-DEC-2026", "close" to "1,234.50"))).single().day)
    }

    @Test fun saved_closes_keep_one_per_day() {
        var d = InvestData()
        val day = LocalDate.of(2026, 12, 1)
        d = PriceAlerts.recordClose(d, "infy", day, 100.0)
        d = PriceAlerts.recordClose(d, "INFY", day, 101.0)
        d = PriceAlerts.recordClose(d, "INFY", day.plusDays(1), 102.0)
        assertEquals(listOf(Close(day, 101.0), Close(day.plusDays(1), 102.0)), PriceAlerts.savedCloses(d, "infy"))
    }
}
