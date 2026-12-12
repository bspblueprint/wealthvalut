package com.wealthvault.app.domain

import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.EpfoSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BankSmsParserTest {

    private fun check(body: String, sender: String?, bank: String?, last4: String?, balance: Double) {
        val r = BankSmsParser.parse(body, sender) ?: throw AssertionError("not parsed: $body")
        assertEquals(bank, r.bank)
        assertEquals(last4, r.accountLast4)
        assertEquals(balance, r.balance, 0.001)
    }

    @Test fun hdfc_debit_alert() = check(
        "Sent Rs.500.00 From HDFC Bank A/C *1234 To SWIGGY On 01/12/26 Ref 123456789. Avl bal:INR 52,345.67",
        "VM-HDFCBK", "HDFC Bank", "1234", 52345.67,
    )

    @Test fun sbi_credit_alert() = check(
        "Dear Customer, Your A/C XXXXX5678 has a credit by NEFT of Rs 1,20,000.00 on 01Dec26. Avl Bal Rs 3,45,678.90-SBI",
        "AD-SBIINB", "SBI", "5678", 345678.90,
    )

    @Test fun icici_balance_is() = check(
        "ICICI Bank Acct XX901 debited for Rs 2,000.00 on 01-Dec-26; Amazon credited. Avl Bal is INR 15,000.00",
        "JD-ICICIB", "ICICI Bank", "901", 15000.0,
    )

    @Test fun iob_without_sender_uses_text() = check(
        "Your a/c no. XXXXXXXX4321 is credited by Rs.25000.00 on 01-12-2026. Available Balance: Rs.75,500.00 - Indian Overseas Bank",
        null, "Indian Overseas Bank", "4321", 75500.0,
    )

    @Test fun kvb_generic_balance_with_currency() = check(
        "KVB: A/c XX7777 debited INR 1,500 for UPI. Bal INR 9,876.50",
        "BZ-KVBANK", "Karur Vysya Bank", "7777", 9876.50,
    )

    @Test fun credit_card_is_rejected() {
        assertNull(BankSmsParser.parse("Rs.999 spent on HDFC Bank Credit Card ending 1111 at AMAZON. Avl Lmt: Rs.1,50,000", "VM-HDFCBK"))
    }

    @Test fun otp_is_rejected() {
        assertNull(BankSmsParser.parse("123456 is your OTP for txn of Rs 500 on A/c XX1234. Do not share. Avl Bal Rs 100", "VM-HDFCBK"))
    }

    @Test fun epfo_sms_is_not_a_bank_balance() {
        val epfo = "Dear Member,Your UAN:XXXXXXXX0254,NAME:TEST,TOTAL BALANCE:986894. Team EPFO"
        assertNull(BankSmsParser.parse(epfo, "VM-EPFOHO"))
        assertEquals(986894.0, EpfoSmsParser.parse(epfo)!!.balance, 0.0)
    }

    @Test fun amount_without_balance_is_ignored() {
        assertNull(BankSmsParser.parse("Rs 500 debited from A/c XX1234 on 01-12-26 for UPI to merchant", "VM-HDFCBK"))
    }

    @Test fun premium_and_remittance_words_are_not_rejected() = check(
        "Your A/c XX2468 debited Rs 12,000 towards insurance premium; remittance ref 99. Avl Bal: Rs 40,000.00",
        "VM-HDFCBK", "HDFC Bank", "2468", 40000.0,
    )

    @Test fun emi_debit_is_still_rejected() {
        assertNull(BankSmsParser.parse("EMI of Rs 43,391 debited from A/c XX1234. Avl Bal Rs 10,000", "VM-HDFCBK"))
    }
}
