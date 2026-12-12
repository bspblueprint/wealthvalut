package com.wealthvault.app.domain

import com.wealthvault.app.domain.sms.SmsWindow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SmsWindowTest {
    @Test fun defaultIsThreeMonthsBack() {
        assertEquals(LocalDate.of(2026, 9, 12), SmsWindow.startDay(SmsWindow.DEFAULT_MONTHS, LocalDate.of(2026, 12, 12)))
    }

    @Test fun monthsAreClamped() {
        assertEquals(1, SmsWindow.clamp(0))
        assertEquals(12, SmsWindow.clamp(40))
        assertEquals("1 month", SmsWindow.label(1))
        assertEquals("6 months", SmsWindow.label(6))
    }
}
