package com.wealthvault.app.domain

import com.wealthvault.app.domain.market.MarketHours
import com.wealthvault.app.domain.market.NseQuoteParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class NseQuoteTest {

    @Test fun nse_quote_equity_layout() {
        val tree = mapOf(
            "info" to mapOf("symbol" to "INFY", "companyName" to "Infosys Limited"),
            "priceInfo" to mapOf(
                "lastPrice" to 1612.4, "change" to -12.6, "pChange" to -0.775, "previousClose" to 1625.0, "open" to 1620,
                "intraDayHighLow" to mapOf("min" to 1601.1, "max" to 1630.0),
                "weekHighLow" to mapOf("min" to 1350.0, "max" to 2006.45),
            ),
            "metadata" to mapOf("lastUpdateTime" to "03-Dec-2026 10:41:12"),
        )
        val q = NseQuoteParser.parse("infy", tree)!!
        assertEquals("INFY", q.symbol)
        assertEquals(1612.4, q.lastPrice, 0.0)
        assertEquals(-0.775, q.pChange!!, 0.0)
        assertEquals(1630.0, q.high!!, 0.0); assertEquals(1601.1, q.low!!, 0.0)
        assertEquals(2006.45, q.yearHigh!!, 0.0)
        assertEquals("Infosys Limited", q.name); assertEquals("03-Dec-2026 10:41:12", q.asOf)
    }

    @Test fun flat_layout_with_strings_and_computed_change() {
        val tree = mapOf("data" to listOf(mapOf("symbol" to "TCS", "ltp" to "3,450.50", "prev_close" to "3,400.50", "day_high" to "3460")))
        val q = NseQuoteParser.parse("TCS", tree)!!
        assertEquals(3450.5, q.lastPrice, 0.0)
        assertEquals(50.0, q.change!!, 0.001)
        assertEquals(50.0 / 3400.5 * 100, q.pChange!!, 0.0001)
        assertEquals(3460.0, q.high!!, 0.0)
    }

    @Test fun errors_inside_result_are_not_quotes() {
        assertNull(NseQuoteParser.parse("XYZ", mapOf("error" to "Symbol not found")))
        assertEquals("Symbol not found", NseQuoteParser.error(mapOf("error" to "Symbol not found")))
        assertNull(NseQuoteParser.parse("XYZ", mapOf("symbol" to "XYZ")))
    }

    @Test fun sse_and_plain_json_bodies() {
        val sse = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":[]}}\n\n"
        assertEquals("{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":[]}}", NseQuoteParser.jsonRpcBody(sse, "text/event-stream"))
        assertEquals("{\"a\":1}", NseQuoteParser.jsonRpcBody("{\"a\":1}", "application/json"))
    }

    @Test fun market_hours_ist() {
        assertTrue(MarketHours.isOpen(ZonedDateTime.parse("2026-12-03T10:00:00+05:30[Asia/Kolkata]")))
        assertFalse(MarketHours.isOpen(ZonedDateTime.parse("2026-12-03T15:31:00+05:30[Asia/Kolkata]")))
        assertFalse(MarketHours.isOpen(ZonedDateTime.parse("2026-12-05T11:00:00+05:30[Asia/Kolkata]")))  // Saturday
        assertTrue(MarketHours.isOpen(ZonedDateTime.parse("2026-12-03T04:00:00Z")))                     // 09:30 IST
    }

}

class NseListParsingTest {
    @Test fun index_row_is_picked_from_a_list() {
        val tree = mapOf(
            "name" to "NIFTY 50",
            "data" to listOf(
                mapOf("symbol" to "NIFTY 50", "lastPrice" to 25670.0, "change" to -223.25, "pChange" to -0.86),
                mapOf("symbol" to "RELIANCE", "lastPrice" to 1400.0, "change" to 5.0, "pChange" to 0.36),
            ),
        )
        val q = com.wealthvault.app.domain.market.NseQuoteParser.parseRecord("NIFTY 50", tree)!!
        assertEquals(25670.0, q.lastPrice, 0.0); assertEquals(-0.86, q.pChange!!, 0.0)
        val r = com.wealthvault.app.domain.market.NseQuoteParser.parseRecord("reliance", tree)!!
        assertEquals(1400.0, r.lastPrice, 0.0)
    }

    @Test fun symbol_directory() {
        val tree = mapOf("data" to listOf(
            mapOf("symbol" to "INFY", "meta" to mapOf("companyName" to "Infosys Limited")),
            mapOf("symbol" to "TCS", "companyName" to "Tata Consultancy Services"),
            mapOf("symbol" to "NIFTY 50"),
        ))
        assertEquals(
            listOf("INFY" to "Infosys Limited", "TCS" to "Tata Consultancy Services"),
            com.wealthvault.app.domain.market.NseQuoteParser.symbolList(tree),
        )
    }

    @Test fun nifty_container_with_constituents_uses_index_values() {
        // index record whose constituents come first in the map: must not read a stock's price
        val tree = mapOf(
            "name" to "NIFTY 50",
            "data" to listOf(
                mapOf("symbol" to "RELIANCE", "lastPrice" to 1412.5, "pChange" to 0.8),
                mapOf("symbol" to "TCS", "lastPrice" to 3020.0, "pChange" to -0.2),
            ),
            "metadata" to mapOf("indexName" to "NIFTY 50", "last" to 26150.35, "variation" to 120.4, "percChange" to 0.46, "previousClose" to 26029.95),
        )
        val q = NseQuoteParser.parseRecord("NIFTY 50", tree)!!
        assertEquals(26150.35, q.lastPrice, 0.0)
        assertEquals(0.46, q.pChange!!, 0.0)
        assertEquals(120.4, q.change!!, 0.0)
    }

    @Test fun all_indices_list_picks_matching_row() {
        val tree = mapOf("data" to listOf(
            mapOf("index" to "NIFTY NEXT 50", "last" to 69000.0, "percentChange" to 0.1),
            mapOf("index" to "NIFTY 50", "last" to 26150.35, "variation" to 120.4, "percentChange" to 0.46),
            mapOf("index" to "NIFTY BANK", "last" to 59200.0, "percentChange" to -0.3),
        ))
        val q = NseQuoteParser.parseRecord("NIFTY 50", tree)!!
        assertEquals(26150.35, q.lastPrice, 0.0)
        assertEquals(0.46, q.pChange!!, 0.0)
    }
}
