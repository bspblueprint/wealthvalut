package com.wealthvault.app.domain

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDetails
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.statement.Statement
import com.wealthvault.app.domain.statement.StatementImport
import com.wealthvault.app.domain.statement.StatementRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Made-up accounts, references and amounts. */
class TxnDetailsStatementTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun details_from_an_sms() {
        val sms = "Rs.2,540.00 debited from A/c XX1234 on 06-Dec-26 to VPA shop@okaxis (UPI Ref No 512345678901). Avl Bal Rs.10,500.25 -Bank"
        val d = TxnDetails.fromText(sms)
        assertEquals("UPI", d[TxnDetails.MODE])
        assertEquals("512345678901", d[TxnDetails.REF])
        assertEquals("10500.25", d[TxnDetails.BALANCE])
        val enc = TxnDetails.forSms(sms, "VM-EXBANK-S", 1_765_000_000_000, zone)
        assertEquals("EXBANK", TxnDetails.decode(enc)[TxnDetails.VIA])
        assertTrue(TxnDetails.decode(enc)[TxnDetails.TIME]!!.matches(Regex("""\d{1,2}:\d{2} [AP]M""")))
        // a phone number is never kept as a reference, nor a numeric sender
        assertNull(TxnDetails.fromText("Ref 9876543210 call us")[TxnDetails.REF])
        assertNull(TxnDetails.senderName("+919876543210"))
        // statement narration
        assertEquals("612345678901", TxnDetails.fromText("UPI/DR/612345678901/SHOP/YESB/x")[TxnDetails.REF])
        assertEquals("Auto-debit", TxnDetails.fromText("ACH D- EXAMPLE FINANCE LTD")[TxnDetails.MODE])
        assertEquals("mode=UPI;ref=1", TxnDetails.merge("mode=UPI", "mode=IMPS;ref=1"))
    }

    private val acct = Asset(id = 1, type = AssetType.BANK_ACCOUNT, name = "Bank ••1234", institution = "Example Bank", extras = mapOf(X.ACCOUNT_LAST4 to "1234"))
    private fun row(d: Int, amt: Double, narr: String, dir: TxnDirection = TxnDirection.OUT) = StatementRow(LocalDate.of(2026, 12, d), narr, dir, amt, 5_000.0)
    private fun plan(rows: List<StatementRow>, existing: List<Transaction>) =
        StatementImport.plan(Statement("1234", rows), acct, existing, emptyMap(), emptySet(), 1L, zone)

    @Test fun same_reference_matches_even_days_apart_and_enriches() {
        val sms = Transaction(
            id = 7, date = LocalDate.of(2026, 12, 2), amount = 499.0, direction = TxnDirection.OUT, category = TxnCategory.SHOPPING,
            merchant = "", accountLast4 = "1234", source = Transaction.SOURCE_SMS, details = "ref=612345678901;time=10:00 AM",
        )
        val p = plan(listOf(row(6, 499.0, "UPI/DR/612345678901/SHOPNAME/YESB")), listOf(sms))
        assertEquals(0, p.newTxns.size)
        assertTrue(p.matched.single().byReference)
        val e = p.enriched.single()
        assertEquals("Shopname".lowercase(), e.merchant.lowercase()) // blank payee filled from the statement
        assertEquals("UPI", e.info[TxnDetails.MODE])
        assertEquals("10:00 AM", e.info[TxnDetails.TIME])          // kept
    }

    @Test fun different_references_are_different_payments() {
        val sms = Transaction(id = 7, date = LocalDate.of(2026, 12, 6), amount = 100.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD,
            accountLast4 = "1234", source = Transaction.SOURCE_SMS, details = "ref=600000000001")
        val p = plan(listOf(row(6, 100.0, "UPI/DR/600000000002/TEA STALL/X")), listOf(sms))
        assertEquals(1, p.newTxns.size)
    }

    @Test fun entries_without_an_account_are_not_added_twice() {
        val fromApp = Transaction(id = 9, date = LocalDate.of(2026, 12, 5), amount = 250.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD,
            merchant = "Cafe", accountLast4 = null, source = "NOTIFICATION")
        val p = plan(listOf(row(5, 250.0, "UPI/DR/633333333333/CAFE/X")), listOf(fromApp))
        assertEquals(0, p.newTxns.size)
        assertEquals("1234", p.enriched.single().accountLast4) // learns the account
        // but not when it's days away
        assertEquals(1, plan(listOf(row(9, 250.0, "UPI/DR/633333333333/CAFE/X")), listOf(fromApp)).newTxns.size)
    }

    @Test fun the_nearest_entry_wins() {
        val a = Transaction(id = 1, date = LocalDate.of(2026, 12, 3), amount = 50.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD, accountLast4 = "1234", source = "SMS")
        val b = a.copy(id = 2, date = LocalDate.of(2026, 12, 5))
        val p = plan(listOf(row(5, 50.0, "POS SHOP")), listOf(a, b))
        assertEquals(2L, p.matched.single().txn.id)
    }

    @Test fun meal_card_untick_sticks() {
        val card = Asset(id = 3, type = AssetType.BANK_ACCOUNT, name = "Metro prepaid card ••9012")
        assertTrue(card.isRestricted) // by name
        assertFalse(card.copy(extras = mapOf(X.RESTRICTED to "0")).isRestricted)
        assertTrue(Asset(id = 4, type = AssetType.BANK_ACCOUNT, name = "Savings", extras = mapOf(X.RESTRICTED to "1")).isRestricted)
    }
}
