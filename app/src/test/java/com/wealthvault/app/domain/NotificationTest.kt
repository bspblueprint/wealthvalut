package com.wealthvault.app.domain

import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.sms.NotificationTwins
import com.wealthvault.app.domain.sms.NotificationTxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** UPI / bank app notifications. Made-up payees and amounts. */
class NotificationTest {
    private val d = LocalDate.of(2026, 12, 6)
    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"

    private fun p(pkg: String, title: String?, text: String, label: String? = null) = NotificationTxnParser.parse(pkg, label, title, text, d)

    @Test fun which_apps_are_read() {
        assertTrue(NotificationTxnParser.allowed(gpay, "Google Pay"))
        assertTrue(NotificationTxnParser.allowed("com.example.bankapp", "IDFC FIRST Bank"))
        assertTrue(NotificationTxnParser.allowed("com.example.yono", "YONO SBI"))
        assertFalse(NotificationTxnParser.allowed("com.google.android.apps.messaging", "Messages"))
        assertFalse(NotificationTxnParser.allowed("com.truecaller", "Truecaller"))
        assertFalse(NotificationTxnParser.allowed("com.example.game", "Some Game"))
    }

    @Test fun upi_app_payments() {
        val a = p(phonepe, "Paid ₹250 to Test Cafe", "Paid from HDFC Bank a/c ending 1234")!!
        assertEquals(TxnDirection.OUT, a.direction)
        assertEquals(250.0, a.amount, 0.0)
        assertEquals("Test Cafe", a.merchant)
        assertEquals("1234", a.accountLast4)

        val b = p(gpay, "Payment received", "Ravi Test sent you ₹1,500")!!
        assertEquals(TxnDirection.IN, b.direction)
        assertEquals(1500.0, b.amount, 0.0)
        assertEquals("Ravi Test", b.merchant)

        val c = p("net.one97.paytm", null, "Received Rs.75 from Asha Test in your bank account")!!
        assertEquals(TxnDirection.IN, c.direction)
        assertEquals("Asha Test", c.merchant)

        val e = p(gpay, null, "You paid ₹99 to Test Store using UPI")!!
        assertEquals("Test Store", e.merchant)
    }

    @Test fun requests_offers_and_failures_are_ignored() {
        assertNull(p(gpay, "Ravi requested ₹500", "Tap to pay"))
        assertNull(p(phonepe, null, "Payment of ₹200 to Test Cafe failed"))
        assertNull(p(gpay, null, "You won ₹10 cashback! Scratch now"))
        assertNull(p(phonepe, null, "Your electricity bill of ₹900 is due. Pay now"))
    }

    @Test fun bank_app_notifications_read_like_sms() {
        val t = p("com.example.bankapp", null, "Rs. 500.00 debited from A/c XX1234 on 06-12-26 to VPA test@okicici (UPI Ref 600000000005)", label = "Test Bank")!!
        assertEquals(TxnDirection.OUT, t.direction)
        assertEquals(500.0, t.amount, 0.0)
    }

    @Test fun sms_and_notification_for_the_same_payment_are_one() {
        val at = 1_765_000_000_000L
        val sms = Transaction(id = 1, date = d, amount = 250.0, direction = TxnDirection.OUT, category = TxnCategory.OTHER, fingerprint = "${at + 60_000}|250.0|OUT|1234")
        val notif = Transaction(id = 2, date = d, amount = 250.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD,
            source = NotificationTwins.SOURCE, fingerprint = NotificationTwins.fingerprint(at, 250.0, TxnDirection.OUT, phonepe))
        assertEquals(at, NotificationTwins.timeOf(notif))
        assertEquals(sms, NotificationTwins.twin(TxnDirection.OUT, 250.0, at, listOf(sms)))
        assertEquals(notif, NotificationTwins.twin(TxnDirection.OUT, 250.0, at + 60_000, listOf(notif)))
        assertNull(NotificationTwins.twin(TxnDirection.OUT, 250.0, at + 3_600_000, listOf(notif)))
        assertNull(NotificationTwins.twin(TxnDirection.IN, 250.0, at, listOf(notif)))
    }
}
