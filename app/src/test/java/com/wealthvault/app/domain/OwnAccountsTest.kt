package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.OwnAccounts
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Made-up accounts: salary 1111, others 2222 / 3333, metro card 4444. */
class OwnAccountsTest {
    private val zone = ZoneOffset.UTC
    private fun at(d: Int, h: Int) = LocalDate.of(2026, 12, d).atTime(h, 0).toInstant(zone).toEpochMilli()
    private val own = setOf("1111", "2222", "3333")
    private val metro = setOf("4444")

    private val metroSpend = "Dear Customer, Total amt debited from offline wallet of Prepaid card ending 4444 is Rs80.00 on 29-11-2026. Available offline balance is Rs456.00 -SBI"

    @Test fun finds_masked_numbers() {
        assertEquals(setOf("1111", "3333"), OwnAccounts.mentioned("Your A/C XXXXXXX1111 is debited by INR 20,000.00 towards IMPS to A/C XXXXXXX3333."))
        assertEquals(setOf("4444"), OwnAccounts.mentioned(metroSpend))
        assertEquals(setOf("1111", "2222"), OwnAccounts.parse("1111, 2222"))
    }

    @Test fun metro_card_spend_balance_and_transfers() {
        val inbox = listOf(
            SmsMessage("VM-SBIPSG", metroSpend, at(1, 8)),
            // salary stays income
            SmsMessage("VM-IDFCFB", "Your A/C XXXXXXX1111 is credited by INR 1,50,000.00 on 01/12/26 by NEFT SALARY ACME LTD. Avl Bal INR 2,00,000.00", at(1, 9)),
            // to own account, named in the SMS: transfer even without the other bank's SMS
            SmsMessage("VM-IDFCFB", "Your A/C XXXXXXX1111 is debited by INR 20,000.00 on 01/12/26 towards IMPS to A/C XXXXXXX3333. Avl Bal INR 1,80,000.00", at(1, 10)),
            // to own account by UPI: only the credit on the other side tells
            SmsMessage("VM-IDFCFB", "Your A/C XXXXXXX1111 is debited by INR 50,000.00 on 01/12/26 for UPI txn to A B. Avl Bal INR 1,30,000.00", at(1, 11)),
            SmsMessage("VM-HDFCBK", "Update! INR 50,000.00 deposited in HDFC Bank A/c XX2222 on 01-DEC-26 for UPI-A B-IDFB0000000. Avl bal INR 60,000.00.", at(1, 11)),
            // real spend stays spend
            SmsMessage("VM-HDFCBK", "Sent Rs.1,200.00 From HDFC Bank A/C *2222 To AAVIN On 01/12/26 Ref 1. Avl bal:INR 58,800.00", at(1, 12)),
        )
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), emptyList(), emptyMap(), emptySet(), zone, at(2, 9), own, metro)
        val t = plan.txns.map { it.txn }
        val metroT = t.single { it.accountLast4 == "4444" }
        assertEquals(TxnCategory.TRANSPORT, metroT.category)
        assertEquals("Metro card", metroT.merchant)
        assertEquals(TxnCategory.SALARY, t.single { it.amount == 150_000.0 }.category)
        assertEquals(TxnCategory.SELF_TRANSFER, t.single { it.amount == 20_000.0 }.category)
        assertTrue(t.single { it.amount == 1_200.0 }.category != TxnCategory.SELF_TRANSFER)
        // metro card balance becomes a tracked "prepaid card"
        val card = plan.assetUpserts.single { it.name.contains("prepaid card") }
        assertEquals(456.0, card.currentValue!!, 0.0)
        assertEquals(0.0, card.interestRate!!, 0.0)

        // after saving: the UPI pair (debit 1111 + credit 2222) becomes a transfer too
        val saved = t.mapIndexed { i, x -> x.copy(id = i + 1L) }
        val fixes = OwnAccounts.fixes(saved, own, metro)
        val pair = saved.filter { it.amount == 50_000.0 }.map { it.id }.toSet()
        assertEquals(pair, fixes[TxnCategory.SELF_TRANSFER])
    }

    @Test fun corrects_old_metro_entries_and_top_ups() {
        val d = LocalDate.of(2026, 11, 20)
        val txns = listOf(
            Transaction(id = 1, date = d, amount = 80.0, direction = TxnDirection.OUT, category = TxnCategory.WALLET, accountLast4 = "4444"),
            Transaction(id = 2, date = d, amount = 500.0, direction = TxnDirection.IN, category = TxnCategory.OTHER_INCOME, accountLast4 = "4444"),
            Transaction(id = 3, date = d, amount = 500.0, direction = TxnDirection.OUT, category = TxnCategory.OTHER, accountLast4 = "1111"),
            Transaction(id = 4, date = d, amount = 80.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD, accountLast4 = "4444", custom = null),
        )
        val f = OwnAccounts.fixes(txns, own, metro)
        assertEquals(setOf(1L), f[TxnCategory.TRANSPORT]) // id 4 was set to Food (by you): kept
        assertEquals(setOf(2L, 3L), f[TxnCategory.SELF_TRANSFER]) // top-up and the debit that paid for it
    }

    @Test fun prepaid_card_balance_parses() {
        val b = BankSmsParser.parse(metroSpend, "VM-SBIPSG")!!
        assertEquals("4444", b.accountLast4)
        assertEquals(456.0, b.balance, 0.0)
        assertTrue(b.prepaidCard)
    }
}

/** StanChart IMPS to your own IDFC account (made-up numbers): a transfer, not spending. */
class StanChartTransferTest {
    @org.junit.Test fun imps_to_own_account_is_a_transfer() {
        val zone = java.time.ZoneOffset.UTC
        val at = java.time.LocalDate.of(2026, 5, 20).atTime(10, 0).toInstant(zone).toEpochMilli()
        val sms = "Your a/c no. XX3333 is debited for INR 10,000.00 on  20-May-2026 and a/c XX1111 credited (IMPS Ref no  614000000000.). " +
            "Call 18002586465 if not done by you - StanChart"
        val plan = com.wealthvault.app.domain.sms.SmsSyncPlanner.plan(
            listOf(com.wealthvault.app.domain.sms.SmsMessage("VM-SCBANK", sms, at)), emptyList(), emptyList(), emptyMap(), emptySet(), zone, at + 60_000,
            ownAccounts = setOf("1111"),
        )
        val t = plan.txns.single().txn
        org.junit.Assert.assertEquals(10_000.0, t.amount, 0.0)
        org.junit.Assert.assertEquals("3333", t.accountLast4)
        org.junit.Assert.assertEquals("Standard Chartered", t.bank)
        org.junit.Assert.assertEquals(com.wealthvault.app.domain.model.TxnCategory.SELF_TRANSFER, t.category)
    }
}
