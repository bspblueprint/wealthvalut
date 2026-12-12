package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.PayTone
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.UpcomingKind
import com.wealthvault.app.domain.calc.UpcomingLines
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PayToneTest {
    private val today = LocalDate.of(2026, 12, 10)
    private fun e(days: Long, amt: Double?, kind: UpcomingKind, tone: PayTone? = null) =
        UpcomingEvent(today.plusDays(days), "x", "", amt, kind, tone = tone)

    @Test fun colours_by_what_the_money_does() {
        assertEquals(PayTone.SPEND, UpcomingLines.toneOf(e(1, 2_000.0, UpcomingKind.BILL)))
        assertEquals(PayTone.SPEND, UpcomingLines.toneOf(e(1, 25_000.0, UpcomingKind.EMI)))       // loan EMI
        assertEquals(PayTone.SPEND, UpcomingLines.toneOf(e(1, 9_000.0, UpcomingKind.INSURANCE)))
        assertEquals(PayTone.INVEST, UpcomingLines.toneOf(e(1, 5_000.0, UpcomingKind.SIP)))
        assertEquals(PayTone.GOLD, UpcomingLines.toneOf(e(1, 1_000.0, UpcomingKind.SIP, PayTone.GOLD)))
        assertEquals(PayTone.INCOMING, UpcomingLines.toneOf(e(1, 100_000.0, UpcomingKind.MATURITY))) // FD matures
        assertEquals(PayTone.INFO, UpcomingLines.toneOf(e(1, null, UpcomingKind.POLICY_END)))

        val lines = UpcomingLines.build(listOf(e(1, 1_000.0, UpcomingKind.SIP, PayTone.GOLD)), emptyList(), emptyList())
        assertEquals("Gold SIP", lines.single().type)

        val totals = UpcomingLines.totals(
            listOf(e(1, 2_000.0, UpcomingKind.BILL), e(5, 3_000.0, UpcomingKind.EMI), e(2, 5_000.0, UpcomingKind.SIP), e(40, 9_000.0, UpcomingKind.BILL)),
            today,
        )
        assertEquals(mapOf(PayTone.SPEND to 5_000.0, PayTone.INVEST to 5_000.0), totals) // the bill in 40 days is outside 30
    }
}
