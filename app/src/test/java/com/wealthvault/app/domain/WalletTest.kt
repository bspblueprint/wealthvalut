package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import com.wealthvault.app.domain.sms.TxnSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Wallet loads (BHIM / UPI Lite, Paytm, Amazon Pay …). All numbers below are made up. */
class WalletTest {
    private val day = LocalDate.of(2026, 12, 3)
    private fun cat(sms: com.wealthvault.app.domain.sms.TxnSms) = TxnCategorizer.categorize(sms.direction, sms.text, sms.merchant)

    @Test fun upi_lite_load_worded_as_added_is_money_out() {
        val s = TxnSmsParser.parse("Rs.2000.00 added to UPI Lite from A/c XX4321 on 03-12-26 via BHIM. Ref 612345678901 -Canara Bank", "AX-CANBNK", day)!!
        assertEquals(TxnDirection.OUT, s.direction)
        assertEquals(2000.0, s.amount, 0.0)
        assertEquals("4321", s.accountLast4)
        assertEquals("UPI Lite top-up", s.merchant)
        assertEquals(TxnCategory.WALLET, cat(s))
    }

    @Test fun upi_lite_load_worded_as_debit() {
        val s = TxnSmsParser.parse("Your A/c XX4321 is debited for Rs 500.00 on 03-12-26 for UPI LITE top-up. Avl Bal Rs 12,345.00", "VM-SBIINB", day)!!
        assertEquals(TxnDirection.OUT, s.direction)
        assertEquals(500.0, s.amount, 0.0)
        assertEquals(TxnCategory.WALLET, cat(s))
    }

    @Test fun ordinary_wallet_top_up_by_upi() {
        val s = TxnSmsParser.parse("Rs.1,000.00 debited from A/c XX4321 on 03-12-26 to VPA add-money@paytm (Paytm Wallet). UPI Ref 612345678902", "JD-HDFCBK", day)!!
        assertEquals(TxnDirection.OUT, s.direction)
        assertEquals(TxnCategory.WALLET, cat(s))
    }

    @Test fun payment_from_the_wallet_is_not_counted_again() {
        assertNull(TxnSmsParser.parse("Rs.45.00 paid from UPI Lite to MURUGAN TEA STALL on 03-12-26. UPI Ref 612345678903", "AX-CANBNK", day))
    }

    @Test fun money_back_from_wallet_offsets_spending() {
        val s = TxnSmsParser.parse("Rs.300.00 credited to A/c XX4321 on 03-12-26 from UPI Lite (balance moved back). Ref 612345678904", "AX-CANBNK", day)!!
        assertEquals(TxnDirection.IN, s.direction)
        assertEquals(TxnCategory.REFUND, cat(s))
    }

    @Test fun wallet_is_a_spend_category_you_can_pick() {
        assertEquals(TxnKind.SPEND, TxnCategory.WALLET.kind)
        assertTrue(TxnCategory.WALLET in TxnCategory.spendChoices)
        assertEquals(TxnCategory.WALLET, TxnCategorizer.categorize(TxnDirection.OUT, "UPI payment", "Amazon Pay Balance"))
    }

    @Test fun amazon_is_e_commerce() {
        assertEquals(TxnCategory.ECOMMERCE, TxnCategorizer.categorize(TxnDirection.OUT, "debited", "AMAZON SELLER SERVICES"))
    }
}
