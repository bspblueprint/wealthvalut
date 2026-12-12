package com.wealthvault.app.domain

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.BankBalanceSms
import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** SBI "BAL" reply; made-up account and amounts. */
class SbiBalanceTest {
    private val reply = "Avail Bal in A/c xxx123: Rs.\n12345.67 CR -SBI"

    @Test fun parses_balance_enquiry_reply() {
        val b = BankSmsParser.parse(reply, "AD-SBIBNK")!!
        assertEquals("SBI", b.bank)
        assertEquals("123", b.accountLast4)
        assertEquals(12345.67, b.balance, 0.0)
        assertEquals(-500.0, BankSmsParser.parse("Avail Bal in A/c xxx123: Rs. 500.00 DR -SBI", "AD-SBIBNK")!!.balance, 0.0)
    }

    @Test fun three_digits_match_a_four_digit_account() {
        assertTrue(BankBalanceSms.sameAccount("0123", "123"))
        assertFalse(BankBalanceSms.sameAccount("0124", "123"))
        assertFalse(BankBalanceSms.sameAccount("23", "0123"))

        val zone = ZoneOffset.UTC
        val now = LocalDate.of(2026, 12, 5).atTime(16, 0).toInstant(zone).toEpochMilli()
        val sbi = Asset(id = 7, type = AssetType.BANK_ACCOUNT, name = "SBI savings", institution = "SBI", currentValue = 30_000.0,
            extras = mapOf(X.ACCOUNT_LAST4 to "0123"), updatedAt = now - 86_400_000L)
        val metro = Asset(id = 8, type = AssetType.BANK_ACCOUNT, name = "SBI prepaid card ••4444", institution = "SBI", currentValue = 456.0,
            extras = mapOf(X.ACCOUNT_LAST4 to "4444"), updatedAt = now - 86_400_000L)
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("AD-SBIBNK", reply, now - 60_000)), listOf(sbi, metro), emptyList(), emptyMap(), emptySet(), zone, now)
        val up = plan.assetUpserts.single()
        assertEquals(7L, up.id)
        assertEquals(12345.67, up.currentValue!!, 0.0)
        assertTrue(plan.txns.isEmpty())
    }
}
