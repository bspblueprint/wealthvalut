package com.wealthvault.app.domain

import com.wealthvault.app.domain.market.ArgSpec
import com.wealthvault.app.domain.market.IndexArgs
import com.wealthvault.app.domain.market.NseQuoteParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexArgsTest {

    @Test fun enum_with_nse_spelling_is_used_verbatim() {
        // e.g. { index: enum["NIFTY 50", "NIFTY BANK", "SECURITIES IN F&O", …] }
        val args = listOf(ArgSpec("index", required = true, enum = listOf("NIFTY 50", "NIFTY BANK", "NIFTY NEXT 50", "SECURITIES IN F&O")))
        assertEquals(listOf(mapOf("index" to "NIFTY 50")), IndexArgs.plan("NIFTY 50", args))
        assertEquals(listOf(mapOf("index" to "NIFTY BANK")), IndexArgs.plan("NIFTY BANK", args))
    }

    @Test fun enum_with_compact_codes() {
        // the variations style: NIFTY, BANKNIFTY, NIFTYNEXT50
        val args = listOf(ArgSpec("index", required = true, enum = listOf("NIFTY", "BANKNIFTY", "NIFTYNEXT50", "allSec")))
        assertEquals(listOf(mapOf("index" to "NIFTY")), IndexArgs.plan("NIFTY 50", args))
        assertEquals(listOf(mapOf("index" to "BANKNIFTY")), IndexArgs.plan("NIFTY BANK", args))
        assertEquals(listOf(mapOf("index" to "NIFTYNEXT50")), IndexArgs.plan("NIFTY NEXT 50", args))
    }

    @Test fun picks_the_argument_whose_values_match_not_the_first_one() {
        // the old code sent the index name to the first string argument; here that's "category"
        val args = listOf(
            ArgSpec("category", required = true, enum = listOf("index", "variation"), default = null),
            ArgSpec("name", required = true, enum = listOf("Nifty 50", "Nifty Bank")),
        )
        assertEquals(listOf(mapOf("category" to "index", "name" to "Nifty 50")), IndexArgs.plan("NIFTY 50", args))
    }

    @Test fun values_quoted_in_the_description() {
        val args = listOf(ArgSpec("index", description = "Index name, e.g. 'NIFTY50', 'BANKNIFTY', 'NIFTYIT'"))
        val plan = IndexArgs.plan("NIFTY 50", args)
        assertEquals(mapOf("index" to "NIFTY50"), plan.first())
    }

    @Test fun free_text_argument_tries_each_spelling() {
        val plan = IndexArgs.plan("NIFTY 50", listOf(ArgSpec("index_name", required = true)))
        assertEquals(listOf("NIFTY 50", "NIFTY50", "NIFTY", "Nifty 50"), plan.map { it.getValue("index_name") })
    }

    @Test fun closed_list_without_the_index_means_skip() {
        val args = listOf(ArgSpec("variation", required = true, enum = listOf("gainers", "losers")))
        assertTrue(IndexArgs.plan("NIFTY 50", args).isEmpty())
    }

    @Test fun no_arguments() {
        assertEquals(listOf(emptyMap<String, String>()), IndexArgs.plan("NIFTY 50", emptyList()))
    }

    @Test fun nse_stock_indices_reply_gives_index_row_not_a_constituent() {
        // shape of NSE's live index reply: the index row (priority 1) then constituents, plus metadata
        val tree = mapOf(
            "name" to "NIFTY 50",
            "data" to listOf(
                mapOf("priority" to 1, "symbol" to "NIFTY 50", "identifier" to "NIFTY 50", "open" to 26050.1, "dayHigh" to 26190.4,
                    "dayLow" to 26010.6, "lastPrice" to 26150.35, "previousClose" to 26029.95, "change" to 120.4, "pChange" to 0.46),
                mapOf("priority" to 0, "symbol" to "RELIANCE", "lastPrice" to 1412.5, "change" to 11.0, "pChange" to 0.79),
            ),
            "metadata" to mapOf("indexName" to "NIFTY 50", "last" to 26150.35, "percChange" to 0.46, "change" to 120.4, "previousClose" to 26029.95),
        )
        val q = NseQuoteParser.parseRecord("NIFTY 50", tree)!!
        assertEquals(26150.35, q.lastPrice, 0.0)
        assertEquals(0.46, q.pChange!!, 0.0)
        assertEquals(26029.95, q.prevClose!!, 0.0)
    }

    @Test fun describe_for_diagnostics() {
        assertEquals("index*: A | B", IndexArgs.describe(listOf(ArgSpec("index", true, listOf("A", "B")))))
        assertEquals(listOf("NIFTY 50", "BANKNIFTY"), IndexArgs.quoted("""e.g. "NIFTY 50" or 'BANKNIFTY'"""))
    }
}
