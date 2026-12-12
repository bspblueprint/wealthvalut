package com.wealthvault.app.domain

import com.wealthvault.app.domain.kite.KiteHoldingsFile
import com.wealthvault.app.domain.kite.KiteMapping
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Holdings files downloaded from Kite Console / Kite. Made-up holdings. */
class KiteHoldingsFileTest {
    private fun cell(col: Int, row: Int, v: Any?): String {
        if (v == null) return ""
        val ref = ('A' + col).toString() + row
        return if (v is Number) """<c r="$ref"><v>$v</v></c>""" else """<c r="$ref" t="inlineStr"><is><t>$v</t></is></c>"""
    }
    private fun sheet(rows: List<List<Any?>>) = "<worksheet><sheetData>" + rows.mapIndexed { i, r ->
        """<row r="${i + 1}">""" + r.mapIndexed { c, v -> cell(c, i + 1, v) }.joinToString("") + "</row>"
    }.joinToString("") + "</sheetData></worksheet>"

    private fun xlsx(vararg sheets: List<List<Any?>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            sheets.forEachIndexed { i, s -> z.putNextEntry(ZipEntry("xl/worksheets/sheet${i + 1}.xml")); z.write(sheet(s).toByteArray()); z.closeEntry() }
        }
        return bos.toByteArray()
    }

    private val top = listOf(
        listOf(null, "Client ID", "AB1234"), listOf(null), listOf(null, "Equity Holdings Statement as on 2026-12-08"),
        listOf(null, "Summary"), listOf(null, "Invested Value", 1000), listOf(null),
    )
    private val equity = top + listOf(
        listOf(null, "Symbol", "ISIN", "Sector", "Quantity Available", "Quantity Discrepant", "Quantity Long Term", "Quantity Pledged (Margin)", "Quantity Pledged (Loan)", "Average Price", "Previous Closing Price", "Unrealized P&L", "Unrealized P&L Pct."),
        listOf(null, "TESTCO", "INE000A01011", "FMCG", 10, 0, 10, 2, 0, 100.5, 120, 195, 19.4),
        listOf(null, "SGBTEST", "IN0020000000", "-", 5, 0, 5, 0, 0, 5000, 7000, 10000, 40),
        listOf(null, "GOLDBEES", "INF000K01AA1", "-", 100, 0, 0, 0, 0, 60, 75, 1500, 25),
    )
    private val funds = top + listOf(
        listOf(null, "Symbol", "ISIN", "Instrument Type", "Quantity Available", "Quantity Discrepant", "Quantity Pledged (Margin)", "Quantity Pledged (Loan)", "Average Price", "Previous Closing Price", "Unrealized P&L", "Unrealized P&L Pct."),
        listOf(null, "TEST FLEXI CAP FUND - DIRECT PLAN", "INF000Z01ZZ9", "Equity", 123.456, 0, 0, 0, 40.5, 52.25, 1450, 29),
    )
    private val combined = top + listOf(
        listOf(null, "Symbol", "ISIN", "Sector", "Instrument Type", "Quantity Available", "Quantity Discrepant", "Quantity Long Term", "Quantity Pledged (Margin)", "Quantity Pledged (Loan)", "Average Price", "Previous Closing Price", "Unrealized P&L", "Unrealize P&L Pct."),
        listOf(null, "TESTCO", "INE000A01011", "FMCG", "-", 10, 0, 10, 2, 0, 100.5, 120, 195, 19.4),
        listOf(null, "TEST FLEXI CAP FUND - DIRECT PLAN", "INF000Z01ZZ9", "-", "Equity", 123.456, 0, 0, 0, 0, 40.5, 52.25, 1450, 29),
    )

    @Test fun console_xlsx_uses_equity_and_fund_sheets_once() {
        val f = KiteHoldingsFile.parse(xlsx(equity, funds, combined))
        assertEquals(listOf("TESTCO", "SGBTEST", "GOLDBEES"), f.stocks.map { it.symbol })
        assertEquals(12.0, f.stocks[0].quantity, 0.0) // 10 available + 2 pledged
        assertEquals(100.5, f.stocks[0].averagePrice, 0.0)
        assertEquals(120.0, f.stocks[0].lastPrice, 0.0)
        assertEquals("INE000A01011", f.stocks[0].isin)
        assertEquals(1, f.funds.size) // not counted again from the Combined sheet
        assertEquals("TEST FLEXI CAP FUND - DIRECT PLAN", f.funds[0].fund)
        assertEquals(123.456, f.funds[0].quantity, 1e-9)
        assertTrue(f.hasStocks && f.hasFunds)
        assertEquals("2026-12-08", f.asOn)
        // into assets: SGB and gold ETF get their own types
        val plan = KiteMapping.plan(emptyList(), f.stocks, f.funds, emptyMap(), 0L)
        assertEquals(listOf(AssetType.INDIAN_STOCK, AssetType.SGB, AssetType.GOLD_ETF, AssetType.MUTUAL_FUND), plan.upserts.map { it.type })
    }

    @Test fun combined_sheet_alone_splits_shares_and_funds() {
        val f = KiteHoldingsFile.parse(xlsx(combined))
        assertEquals(listOf("TESTCO"), f.stocks.map { it.symbol })
        assertEquals(1, f.funds.size)
    }

    @Test fun kite_web_csv_shares_only_keeps_your_funds() {
        val csv = """
            "Instrument","Qty.","Avg. cost","LTP","Invested","Cur. val","P&L","Net chg.","Day chg.",""
            "TESTCO","12","100.50","120.00","1206.00","1440.00","234.00","19.40","0.50",""
            "BAJAJ-AUTO","1","9000.00","9500.00","9000.00","9500.00","500.00","5.55","0.10",""
            "OLDCO-BE","3","50.00","40.00","150.00","120.00","-30.00","-20.00","0.00",""
        """.trimIndent()
        val f = KiteHoldingsFile.parse(csv.toByteArray())
        assertEquals(listOf("TESTCO", "BAJAJ-AUTO", "OLDCO"), f.stocks.map { it.symbol })
        assertTrue(f.hasStocks)
        assertFalse(f.hasFunds)
        val myFund = Asset(id = 7, type = AssetType.MUTUAL_FUND, name = "Fund", extras = mapOf(X.SOURCE to KiteMapping.SOURCE_KITE))
        val soldStock = Asset(id = 8, type = AssetType.INDIAN_STOCK, name = "SOLD", extras = mapOf(X.SOURCE to KiteMapping.SOURCE_KITE, X.SYMBOL to "SOLD"))
        val plan = KiteMapping.plan(listOf(myFund, soldStock), f.stocks, f.funds, emptyMap(), 0L, coversStocks = f.hasStocks, coversFunds = f.hasFunds)
        assertEquals(listOf(8L), plan.deleteIds) // the sold share goes; the fund stays
    }
}
