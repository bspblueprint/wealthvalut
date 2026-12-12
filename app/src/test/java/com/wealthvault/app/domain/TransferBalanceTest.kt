package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.OwnAccounts
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** A transfer SMS with no balance in it still moves both of your accounts. Made-up numbers. */
class TransferBalanceTest {
    private val zone = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 12, 6)
    private val now = day.atTime(12, 0).toInstant(zone).toEpochMilli()
    private val earlier = day.minusDays(1).atTime(9, 0).toInstant(zone).toEpochMilli()
    private val idfc = Asset(id = 1, type = AssetType.BANK_ACCOUNT, name = "IDFC FIRST ••2345", currentValue = 10_000.0, updatedAt = earlier, extras = mapOf(X.ACCOUNT_LAST4 to "2345"))
    private val sbi = Asset(id = 2, type = AssetType.BANK_ACCOUNT, name = "SBI ••789", currentValue = 5_000.0, updatedAt = earlier, extras = mapOf(X.ACCOUNT_LAST4 to "789"))
    private val sms = "Your a/c ending XXXXXXXX345 is debited by Rs. 2540.00 on 06-Dec-26 and a/c ending XXXXXXXX789 credited (IMPS Ref no 600000000000 ). Team IDFC FIRST Bank"

    @Test fun three_digit_masks_are_your_own_accounts() {
        assertTrue(OwnAccounts.same("345", "2345"))
        assertTrue(!OwnAccounts.same("45", "2345"))
        assertEquals(setOf("345", "789"), OwnAccounts.mentioned(sms))
        assertTrue(OwnAccounts.isTransfer("345", sms, setOf("2345", "789")))
        assertEquals("789", OwnAccounts.counterpart("345", sms, setOf("2345", "789")))
    }

    @Test fun idfc_transfer_moves_both_balances() {
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("AX-IDFCFB", sms, now - 60_000)), listOf(idfc, sbi), emptyList(), emptyMap(), emptySet(), zone, now)
        val t = plan.txns.single().txn
        assertEquals(TxnCategory.SELF_TRANSFER, t.category) // not spending
        val byId = plan.assetUpserts.associateBy { it.id }
        assertEquals(7_460.0, byId.getValue(1).currentValue!!, 0.001)
        assertEquals(7_540.0, byId.getValue(2).currentValue!!, 0.001)
        assertEquals("1", byId.getValue(1).extra(X.BALANCE_EST))
        assertTrue(plan.updated.any { it.contains("from transactions") })
    }

    @Test fun receiving_banks_own_sms_is_not_counted_twice() {
        val sbiSms = "Dear Customer, your A/C XXXXX789 has been credited by Rs.2540.00 on 06/12/26 by IMPS. -SBI"
        val plan = SmsSyncPlanner.plan(
            listOf(SmsMessage("AX-IDFCFB", sms, now - 120_000), SmsMessage("AX-SBIINB", sbiSms, now - 60_000)),
            listOf(idfc, sbi), emptyList(), emptyMap(), emptySet(), zone, now,
        )
        assertEquals(7_540.0, plan.assetUpserts.single { it.id == 2L }.currentValue!!, 0.001)
    }

    @Test fun a_later_balance_sms_wins_and_clears_the_estimate() {
        val bal = "Avl Bal in A/c xxx789: Rs. 9000.00 CR -SBI"
        val plan = SmsSyncPlanner.plan(
            listOf(SmsMessage("AX-IDFCFB", sms, now - 120_000), SmsMessage("AX-SBIINB", bal, now - 60_000)),
            listOf(idfc, sbi), emptyList(), emptyMap(), emptySet(), zone, now,
        )
        val s = plan.assetUpserts.single { it.id == 2L }
        assertEquals(9_000.0, s.currentValue!!, 0.001)
        assertNull(s.extra(X.BALANCE_EST))
    }

    @Test fun older_sms_than_the_last_update_change_nothing() {
        val old = idfc.copy(updatedAt = now)
        val plan = SmsSyncPlanner.plan(listOf(SmsMessage("AX-IDFCFB", sms, now - 60_000)), listOf(old, sbi.copy(updatedAt = now)), emptyList(), emptyMap(), emptySet(), zone, now)
        assertTrue(plan.assetUpserts.isEmpty())
    }
}
