package com.wealthvault.app.domain

import com.wealthvault.app.domain.sms.EpfoSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpfoSmsParserTest {
    @Test fun parses_current_epfo_format() {
        val sms = "Dear Member,Your UAN:XXXXXXXX0254,NAME:TEST USER,DOB:01-JAN-1990,AADHAAR:12*****34567," +
            "PAN:AB******1C,Bank Details:Available, TOTAL BALANCE:986894. Team EPFO"
        val r = EpfoSmsParser.parse(sms)!!
        assertEquals(986894.0, r.balance, 0.0)
        assertEquals("0254", r.uanLast4)
    }

    @Test fun parses_rupee_and_commas() {
        val r = EpfoSmsParser.parse("EPFO: UAN 100200300400, TOTAL BALANCE: Rs. 9,86,894.50")!!
        assertEquals(986894.5, r.balance, 0.001)
        assertEquals("0400", r.uanLast4)
    }

    @Test fun ignores_unrelated_bank_sms() {
        assertNull(EpfoSmsParser.parse("Your A/c XX1234 is credited. Avl Bal: Rs 52,000. HDFC Bank"))
    }

    @Test fun epfo_message_without_balance_returns_null() {
        assertNull(EpfoSmsParser.parse("Dear Member, your UAN XXXXXXXX0254 is activated. Team EPFO"))
    }
}
