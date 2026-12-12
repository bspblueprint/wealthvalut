package com.wealthvault.app.domain

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.statement.StatementException
import com.wealthvault.app.domain.statement.StatementImport
import com.wealthvault.app.domain.statement.StatementParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Statement files in the shapes banks use. Made-up accounts and amounts. */
class StatementTest {
    private val zone = ZoneOffset.UTC

    private val hdfcCsv = """
        HDFC BANK Ltd.,,,,,,
        Account No :50100000001234,,,,,,
        Statement From : 01/11/2026 To : 05/12/2026,,,,,,
        Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
        01/11/26,SALARY NOV 2026 ACME LTD,0000123,01/11/26,,"1,00,000.00","1,20,000.00"
        03/11/26,UPI-SWIGGY-SWIGGY@YBL-YESB0000001-600000000001-FOOD,0000600000000001,03/11/26,450.00,,"1,19,550.00"
        05/12/26,NEFT DR-SBIN0000001-SELF-XXXXXXX789,N000000001,05/12/26,"20,000.00",,"99,550.00"
        ,,,,,,
        STATEMENT SUMMARY :-,,,,,,
    """.trimIndent()

    @Test fun hdfc_csv() {
        val s = StatementParser.parse(hdfcCsv.toByteArray())
        assertEquals("1234", s.accountLast4)
        assertEquals(3, s.rows.size)
        assertEquals(TxnDirection.IN, s.rows[0].direction)
        assertEquals(100_000.0, s.rows[0].amount, 0.0)
        assertEquals(LocalDate.of(2026, 11, 3), s.rows[1].date)
        assertEquals(TxnDirection.OUT, s.rows[1].direction)
        assertEquals(LocalDate.of(2026, 12, 5) to 99_550.0, s.closing)
    }

    @Test fun sbi_tab_text_saved_as_xls_newest_first() {
        val t = listOf(
            "Account Name\t:Test User",
            "Account Number\t:_00000012345789",
            "Txn Date\tValue Date\tDescription\tRef No./Cheque No.\tDebit\tCredit\tBalance",
            "6 Dec 2026\t6 Dec 2026\tBY TRANSFER-IMPS/600000000002/IDFC/XX345\tTRANSFER FROM 1234\t\t2,540.00\t7,540.00",
            "2 Dec 2026\t2 Dec 2026\tTO TRANSFER-UPI/DR/600000000003/MILK SHOP/SBIN/xx@okaxis\tTRANSFER TO 4897\t60.00\t\t5,000.00",
        ).joinToString("\n")
        val s = StatementParser.parse(t.toByteArray())
        assertEquals("5789", s.accountLast4)
        assertEquals(listOf(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 6)), s.rows.map { it.date }) // oldest first
        assertEquals(LocalDate.of(2026, 12, 6) to 7_540.0, s.closing)
        assertEquals("MILK SHOP", StatementImport.payee(s.rows[0].narration))
    }

    @Test fun single_amount_with_dr_cr_column_and_html_xls() {
        val html = """
            <html><body><table>
            <tr><td>Account Number</td><td>XXXXXXXX2345</td></tr>
            <tr><th>Transaction Date</th><th>Particulars</th><th>Amount (INR)</th><th>Dr/Cr</th><th>Balance (INR)</th></tr>
            <tr><td>04-Dec-2026 10:15</td><td>UPI/CAFE TEST/600000000004</td><td>120.00</td><td>DR</td><td>9,880.00</td></tr>
            <tr><td>05-Dec-2026 09:00</td><td>INTEREST CREDIT</td><td>12.50</td><td>CR</td><td>9,892.50</td></tr>
            </table></body></html>
        """.trimIndent()
        val s = StatementParser.parse(html.toByteArray())
        assertEquals("2345", s.accountLast4)
        assertEquals(listOf(TxnDirection.OUT, TxnDirection.IN), s.rows.map { it.direction })
        assertEquals(9_892.5, s.closing!!.second, 0.0)
    }

    @Test fun xlsx_with_shared_strings_and_serial_dates() {
        fun zip(vararg files: Pair<String, String>): ByteArray {
            val bos = ByteArrayOutputStream()
            ZipOutputStream(bos).use { z -> files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
            return bos.toByteArray()
        }
        val shared = """<sst><si><t>Date</t></si><si><t>Narration</t></si><si><t>Withdrawal</t></si><si><t>Deposit</t></si><si><t>Balance</t></si><si><t>UPI-GROCER</t></si></sst>"""
        // 46362 = 6 Dec 2026
        val sheet = """<worksheet><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c><c r="E1" t="s"><v>4</v></c></row>
            <row r="2"><c r="A2"><v>46362</v></c><c r="B2" t="s"><v>5</v></c><c r="C2"><v>300.5</v></c><c r="E2"><v>4699.5</v></c></row>
            </sheetData></worksheet>"""
        val s = StatementParser.parse(zip("xl/sharedStrings.xml" to shared, "xl/worksheets/sheet1.xml" to sheet))
        assertEquals(LocalDate.of(2026, 12, 6), s.rows.single().date)
        assertEquals(300.5, s.rows.single().amount, 0.0)
        assertEquals(TxnDirection.OUT, s.rows.single().direction)
    }

    @Test fun unreadable_files_say_why() {
        listOf(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0), "%PDF-1.7".toByteArray(), "hello,world\n1,2".toByteArray()).forEach {
            try { StatementParser.parse(it); fail() } catch (e: StatementException) { assertTrue(e.message!!.isNotBlank()) }
        }
    }

    @Test fun import_skips_what_sms_already_added_and_sets_the_balance() {
        val acct = Asset(id = 9, type = AssetType.BANK_ACCOUNT, name = "HDFC ••1234", institution = "HDFC Bank", currentValue = 1.0,
            updatedAt = LocalDate.of(2026, 12, 1).atStartOfDay(zone).toInstant().toEpochMilli(), extras = mapOf(X.ACCOUNT_LAST4 to "1234", X.BALANCE_EST to "1"))
        // the salary came by SMS a day before it was posted
        val sms = Transaction(id = 1, date = LocalDate.of(2026, 10, 31), amount = 100_000.0, direction = TxnDirection.IN, category = TxnCategory.SALARY, accountLast4 = "1234")
        val now = LocalDate.of(2026, 12, 6).atTime(10, 0).toInstant(zone).toEpochMilli()
        val p = StatementImport.plan(StatementParser.parse(hdfcCsv.toByteArray()), acct, listOf(sms), emptyMap(), setOf("1234", "789"), now, zone)
        assertEquals(1, p.alreadyThere)
        assertEquals(2, p.newTxns.size)
        assertEquals(TxnCategory.SELF_TRANSFER, p.newTxns.last().category) // NEFT to your own SBI ••789
        assertTrue(p.newTxns.all { it.accountLast4 == "1234" && it.source == StatementImport.SOURCE_STATEMENT })
        assertEquals(99_550.0, p.balanceUpdate!!.currentValue!!, 0.0)
        assertNull(p.balanceUpdate!!.extra(X.BALANCE_EST))
        // importing the same file again adds the same keys (the database ignores them)
        val again = StatementImport.plan(StatementParser.parse(hdfcCsv.toByteArray()), acct, listOf(sms), emptyMap(), setOf("1234"), now, zone)
        assertEquals(p.newTxns.map { it.fingerprint }, again.newTxns.map { it.fingerprint })
        // a statement older than the app's balance doesn't change it
        assertNull(StatementImport.plan(StatementParser.parse(hdfcCsv.toByteArray()), acct.copy(updatedAt = now), emptyList(), emptyMap(), emptySet(), now, zone).balanceUpdate)
    }
}
