package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.model.merchantKey
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import com.wealthvault.app.domain.sms.TxnSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class TxnSmsParserTest {
    private val day = LocalDate.of(2026, 12, 1)

    @Test fun upi_debit() {
        val t = TxnSmsParser.parse("Sent Rs.450.00 From HDFC Bank A/C *1234 To SWIGGY On 01/12/26 Ref 123456789. Avl bal:INR 52,345.67", "VM-HDFCBK", day)!!
        assertEquals(TxnDirection.OUT, t.direction); assertEquals(450.0, t.amount, 0.0)
        assertEquals("1234", t.accountLast4); assertEquals("SWIGGY", t.merchant)
    }

    @Test fun salary_credit() {
        val t = TxnSmsParser.parse(
            "Your A/c XX5678 is credited with INR 1,50,000.00 on 30-Nov-26 by NEFT-ACME TECH SALARY NOV. Avl Bal INR 2,10,000.00", "AD-ICICIB", day,
        )!!
        assertEquals(TxnDirection.IN, t.direction); assertEquals(150000.0, t.amount, 0.0); assertEquals("5678", t.accountLast4)
        assertEquals(TxnCategory.SALARY, TxnCategorizer.categorize(t.direction, t.text, t.merchant))
    }

    @Test fun sbi_credit_by_neft() {
        val t = TxnSmsParser.parse("Dear Customer, Your A/C XXXXX5678 has a credit by NEFT of Rs 1,20,000.00 on 01Dec26. Avl Bal Rs 3,45,678.90-SBI", "AD-SBIINB", day)!!
        assertEquals(TxnDirection.IN, t.direction); assertEquals(120000.0, t.amount, 0.0)
    }

    @Test fun icici_debit_with_payee_credited() {
        val t = TxnSmsParser.parse("ICICI Bank Acct XX901 debited for Rs 2,000.00 on 01-Dec-26; Amazon credited. UPI:123. Call 1800 if not you", "JD-ICICIB", day)!!
        assertEquals(TxnDirection.OUT, t.direction); assertEquals(2000.0, t.amount, 0.0); assertEquals("901", t.accountLast4)
        assertEquals(TxnCategory.ECOMMERCE, TxnCategorizer.categorize(t.direction, t.text, t.merchant))
    }

    @Test fun card_spend() {
        val t = TxnSmsParser.parse("Rs.1,299.00 spent on your HDFC Bank Credit Card ending 4455 at NETFLIX on 2026-12-01. Avl Lmt Rs 1,80,000", "VM-HDFCBK", day)!!
        assertEquals(TxnDirection.OUT, t.direction); assertEquals(1299.0, t.amount, 0.0); assertEquals("4455", t.accountLast4)
        assertEquals(TxnCategory.SUBSCRIPTIONS, TxnCategorizer.categorize(t.direction, t.text, t.merchant))
    }

    @Test fun card_bill_payment_is_a_transfer() {
        val t = TxnSmsParser.parse("Rs 25,000.00 debited from A/c XX1234 towards payment of your Credit Card XX4455 via CRED on 01-12-26", "VM-HDFCBK", day)!!
        assertEquals(TxnCategory.CARD_PAYMENT, TxnCategorizer.categorize(t.direction, t.text, t.merchant))
    }

    @Test fun ignores_offers_otp_and_card_payment_receipts() {
        assertNull(TxnSmsParser.parse("Get 10% cashback on purchase above Rs 5000 with HDFC Bank cards. T&C", "VM-HDFCBK", day))
        assertNull(TxnSmsParser.parse("OTP for txn of Rs 2,000 at AMAZON on card XX4455 is 123456. Do not share", "VM-HDFCBK", day))
        assertNull(TxnSmsParser.parse("Payment of Rs 25,000 received towards your Credit Card XX4455. Thank you", "VM-HDFCBK", day))
        assertNull(TxnSmsParser.parse("Rs 5,000 will be debited from A/c XX1234 on 05-12-26 for NACH HDFC LTD", "VM-HDFCBK", day))
    }

    @Test fun epf_and_nps_are_not_transactions() {
        assertNull(TxnSmsParser.parse("Dear Member, contribution of Rs 3,600 for due month 112026 has been received. UAN XXXXXXXX0001 EPFO", "EPFOHO", day))
    }
}

class CashFlowTest {
    private val nov = YearMonth.of(2026, 11)
    private fun t(day: Int, amt: Double, dir: TxnDirection, c: TxnCategory, id: Long = 0, acct: String? = null) =
        Transaction(id = id, date = nov.atDay(day), amount = amt, direction = dir, category = c, accountLast4 = acct)

    @Test fun month_totals_exclude_transfers_and_net_refunds() {
        val txns = listOf(
            t(1, 150_000.0, TxnDirection.IN, TxnCategory.SALARY),
            t(2, 43_391.0, TxnDirection.OUT, TxnCategory.EMI),
            t(3, 2_000.0, TxnDirection.OUT, TxnCategory.SHOPPING),
            t(4, 500.0, TxnDirection.IN, TxnCategory.REFUND),
            t(5, 25_000.0, TxnDirection.OUT, TxnCategory.CARD_PAYMENT),
            t(6, 20_000.0, TxnDirection.OUT, TxnCategory.INVESTMENT),
            t(7, 999.0, TxnDirection.OUT, TxnCategory.FOOD),
        )
        val m = CashFlow.month(txns, nov)
        assertEquals(150_000.0, m.income, 0.001)
        assertEquals(43_391.0 + 2_000 - 500 + 999, m.spend, 0.001)
        assertEquals(20_000.0, m.invested, 0.001)
        assertEquals(TxnCategory.EMI, m.byCategory.first().first.base)
        assertEquals((150_000 - m.spend) / 150_000 * 100, m.savingsRate!!, 0.001)
    }

    @Test fun self_transfer_pairs_on_own_accounts() {
        val txns = listOf(
            t(10, 50_000.0, TxnDirection.OUT, TxnCategory.OTHER, id = 1, acct = "1111"),
            t(11, 50_000.0, TxnDirection.IN, TxnCategory.OTHER_INCOME, id = 2, acct = "2222"),
            t(11, 50_000.0, TxnDirection.IN, TxnCategory.OTHER_INCOME, id = 3, acct = "9999"),
        )
        assertEquals(setOf(1L, 2L), CashFlow.selfTransferIds(txns, setOf("1111", "2222")))
    }

    @Test fun average_spend_uses_complete_months() {
        val txns = listOf(
            Transaction(date = LocalDate.of(2026, 11, 5), amount = 30_000.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD),
            Transaction(date = LocalDate.of(2026, 10, 5), amount = 50_000.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD),
            Transaction(date = LocalDate.of(2026, 12, 1), amount = 99_000.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD),
        )
        assertEquals(40_000.0, CashFlow.averageMonthlySpend(txns, LocalDate.of(2026, 12, 2))!!, 0.001)
    }

    @Test fun merchant_key_ignores_vpa_domain_and_case() {
        assertEquals(merchantKey("swiggy.stores@axisbank"), merchantKey("SWIGGY STORES"))
    }
}

class SmsSyncPlannerTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private fun at(d: Int, h: Int = 10) = LocalDate.of(2026, 12, d).atTime(h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val now = at(2, 12)

    private val epf = Asset(id = 1, type = AssetType.EPF, name = "EPF", currentValue = 900_000.0, extras = mapOf(X.UAN to "XXXXXXXX0254"), updatedAt = at(1, 1))
    private val nps = Asset(id = 2, type = AssetType.NPS, name = "NPS Tier I", quantity = 10_000.0, currentPrice = 80.0, extras = mapOf(X.TIER to "Tier I"), updatedAt = at(1, 1))
    private val hdfc = Asset(id = 3, type = AssetType.BANK_ACCOUNT, name = "HDFC salary", institution = "HDFC Bank", currentValue = 10_000.0,
        extras = mapOf(X.ACCOUNT_LAST4 to "1234"), updatedAt = at(1, 1))
    private val milk = RecurringExpense(
        id = 7, name = "Milk card", category = ExpenseCategory.MILK, amount = 1_200.0, anchorDate = LocalDate.of(2026, 12, 1),
        keywords = parseKeywords("AAVIN"), createdOn = LocalDate.of(2026, 1, 1),
    )

    private val inbox = listOf(
        SmsMessage("EPFOHO", "Dear Member,Your UAN:XXXXXXXX0254,NAME:A B,TOTAL BALANCE:986894. Team EPFO", at(1, 9)),
        SmsMessage("KFNCRA", "Dear Subscriber, PRAN XXXXXXXX1234 against your mobile 9XXXXXXXXX has a value of Rs 8,23,606.22 in Tier I  and Rs 2,933.62 in Tier II - KFNCRA", at(1, 11)),
        SmsMessage("VM-HDFCBK", "Sent Rs.1,200.00 From HDFC Bank A/C *1234 To AAVIN On 01/12/26 Ref 1. Avl bal:INR 52,345.67", at(1, 12)),
        SmsMessage("AD-SBIINB", "Your A/C XXXXX5678 has a credit by NEFT of Rs 1,20,000.00 on 01Dec26 SALARY. Avl Bal Rs 3,45,678.90-SBI", at(1, 13)),
        SmsMessage("Friend", "Hey, dinner was Rs 500 each", at(1, 14)),
    )

    @Test fun nps_contribution_sms_updates_value_and_invested() {
        val mine = nps.copy(investedAmount = 600_000.0)
        val sms = SmsMessage("VM-KFNCRA", "Your contribution of Rs.5,000.00 has been credited to your NPS Tier-I a/c on 2-Dec-26 " +
            "and valuation of your Tier-I a/c is Rs.8,40,000.00 - KFNCRA", at(2, 9))
        val plan = SmsSyncPlanner.plan(listOf(sms), listOf(mine), emptyList(), emptyMap(), emptySet(), zone, now)
        val t1 = plan.assetUpserts.single()
        assertEquals(84.0, t1.currentPrice!!, 1e-9) // 8,40,000 / 10,000 units
        assertEquals(605_000.0, t1.investedAmount!!, 0.0)
        assertTrue(plan.txns.isEmpty()) // the contribution isn't income
    }

    @Test fun plans_balances_and_transactions() {
        val plan = SmsSyncPlanner.plan(inbox, listOf(epf, nps, hdfc), listOf(milk), emptyMap(), emptySet(), zone, now)
        val byType = plan.assetUpserts.groupBy { it.type }

        assertEquals(986894.0, byType[AssetType.EPF]!!.single().currentValue!!, 0.0)
        val npsList = byType[AssetType.NPS]!!
        val t1 = npsList.single { it.id == 2L }
        assertEquals(10_000.0, t1.quantity!!, 0.0)                // units kept
        assertEquals(82.360622, t1.currentPrice!!, 1e-6)          // NAV recalculated
        assertTrue(npsList.any { it.id == 0L && it.extra(X.TIER) == "Tier II" && it.currentValue == 2933.62 })

        val banks = byType[AssetType.BANK_ACCOUNT]!!
        assertEquals(52345.67, banks.single { it.id == 3L }.currentValue!!, 0.0)
        val sbi = banks.single { it.id == 0L }
        assertEquals("5678", sbi.extra(X.ACCOUNT_LAST4)); assertEquals(345678.90, sbi.currentValue!!, 0.0)

        assertEquals(2, plan.txns.size)
        val milkTxn = plan.txns.first { it.txn.direction == TxnDirection.OUT }
        assertEquals(TxnCategory.MILK, milkTxn.txn.category)
        assertEquals(7L, milkTxn.bills.first().expense.id)
        assertEquals(TxnCategory.SALARY, plan.txns.first { it.txn.direction == TxnDirection.IN }.txn.category)
        assertEquals(at(1, 14), plan.newestAt)
    }

    @Test fun never_overwrites_a_newer_manual_edit_or_recreates_deleted_accounts() {
        val editedLater = hdfc.copy(updatedAt = at(1, 23))
        val plan = SmsSyncPlanner.plan(inbox, listOf(editedLater), emptyList(), emptyMap(), setOf("5678"), zone, now)
        assertTrue(plan.assetUpserts.none { it.type == AssetType.BANK_ACCOUNT })
    }

    @Test fun user_rule_wins_over_keywords() {
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), emptyList(), mapOf(merchantKey("AAVIN") to com.wealthvault.app.domain.model.Cat(TxnCategory.FAMILY)), emptySet(), zone, now)
        assertEquals(TxnCategory.FAMILY, plan.txns.first { it.txn.direction == TxnDirection.OUT }.txn.category)
    }

    @Test fun fingerprint_is_stable() {
        val a = SmsSyncPlanner.plan(inbox, emptyList(), emptyList(), emptyMap(), emptySet(), zone, now).txns.map { it.txn.fingerprint }
        val b = SmsSyncPlanner.plan(inbox, emptyList(), emptyList(), emptyMap(), emptySet(), zone, now).txns.map { it.txn.fingerprint }
        assertEquals(a, b)
    }
}
