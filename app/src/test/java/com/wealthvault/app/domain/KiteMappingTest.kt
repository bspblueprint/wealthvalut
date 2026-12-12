package com.wealthvault.app.domain

import com.wealthvault.app.domain.kite.KiteHolding
import com.wealthvault.app.domain.kite.KiteMapping
import com.wealthvault.app.domain.kite.KiteMfHolding
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.X
import org.junit.Assert.assertEquals
import org.junit.Test

class KiteMappingTest {
    private val infy = KiteHolding("INFY", "NSE", "INE009A01021", 10.0, 1400.0, 1550.0, 1540.0)
    private val gold = KiteHolding("GOLDBEES", "NSE", "INF204KB17I5", 100.0, 55.0, 0.0, 62.0)
    private val sgb = KiteHolding("SGBAUG28V", "NSE", "IN0020200153", 4.0, 5100.0, 7400.0, 7390.0)
    private val ppfas = KiteMfHolding("INF879O01027", "Parag Parikh Flexi Cap Fund - Direct Plan", "1234567", 250.5, 60.0, 85.0)

    @Test fun classifies_symbols() {
        assertEquals(AssetType.INDIAN_STOCK, KiteMapping.typeFor("INFY"))
        assertEquals(AssetType.GOLD_ETF, KiteMapping.typeFor("GOLDBEES"))
        assertEquals(AssetType.SGB, KiteMapping.typeFor("SGBAUG28V"))
        assertEquals("ELSS", KiteMapping.mfCategory("Mirae Asset ELSS Tax Saver Fund"))
        assertEquals("International", KiteMapping.mfCategory("Motilal Oswal Nasdaq 100 FOF"))
    }

    @Test fun adds_new_and_updates_existing_keeping_user_name() {
        val mine = Asset(id = 7, type = AssetType.INDIAN_STOCK, name = "Infosys (long term)", quantity = 5.0, avgCost = 1300.0,
            extras = mapOf(X.SYMBOL to "INFY", X.SECTOR to "IT"))
        val plan = KiteMapping.plan(listOf(mine), listOf(infy, gold, sgb), listOf(ppfas), mapOf("INF879O01027" to "122639"), now = 1)
        assertEquals(4, plan.upserts.size)
        assertEquals(3, plan.added)
        assertEquals(1, plan.updated)
        val updated = plan.upserts.first { it.id == 7L }
        assertEquals("Infosys (long term)", updated.name)
        assertEquals(10.0, updated.quantity!!, 0.0)
        assertEquals(1550.0, updated.currentPrice!!, 0.0)
        assertEquals("IT", updated.extra(X.SECTOR))
        assertEquals(KiteMapping.SOURCE_KITE, updated.extra(X.SOURCE))
        assertEquals(62.0, plan.upserts.first { it.type == AssetType.GOLD_ETF }.currentPrice!!, 0.0) // close price fallback
        val mf = plan.upserts.first { it.type == AssetType.MUTUAL_FUND }
        assertEquals("122639", mf.extra(X.SCHEME_CODE))
        assertEquals("Direct", mf.extra(X.PLAN))
    }

    @Test fun removes_only_kite_managed_holdings_that_were_sold() {
        val soldKite = Asset(id = 1, type = AssetType.INDIAN_STOCK, name = "TCS", extras = mapOf(X.SYMBOL to "TCS", X.SOURCE to "kite"))
        val manual = Asset(id = 2, type = AssetType.INDIAN_STOCK, name = "Unlisted", extras = mapOf(X.SYMBOL to "XYZ"))
        val plan = KiteMapping.plan(listOf(soldKite, manual), listOf(infy), emptyList(), emptyMap(), now = 1)
        assertEquals(listOf(1L), plan.deleteIds)
    }

    @Test fun editor_round_trip_keeps_kite_extras() {
        val a = Asset(type = AssetType.MUTUAL_FUND, name = "PPFAS", quantity = 1.0, avgCost = 1.0,
            extras = mapOf(X.SOURCE to "kite", X.ISIN to "INF879O01027", X.SCHEME_CODE to "122639"))
        val back = FormCodec.formToAsset(a.type, 0, FormCodec.assetToForm(a), now = 0)
        assertEquals("kite", back.extra(X.SOURCE))
        assertEquals("INF879O01027", back.extra(X.ISIN))
    }
}
