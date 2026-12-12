package com.wealthvault.app.domain.market

import java.util.Locale

/** One argument of an MCP tool, as its inputSchema describes it. */
data class ArgSpec(
    val name: String,
    val required: Boolean = false,
    /** Allowed values ("enum"), if the schema lists them. */
    val enum: List<String> = emptyList(),
    val description: String = "",
    val default: String? = null,
    val examples: List<String> = emptyList(),
)

/**
 * Works out what to pass to NSE's index tool (cm_get_live_market_data) for an index such as
 * "NIFTY 50", from the tool's own schema rather than a guess:
 *
 *  1. The argument whose allowed values (enum / examples / values quoted in its description)
 *     include the index under one of its NSE spellings, e.g. "NIFTY 50", "NIFTY50" or "NIFTY".
 *  2. Otherwise an argument named like "index", then "symbol"/"name"/"key"/"variation".
 *  3. Values: the exact allowed value when the schema lists them (case as NSE writes it);
 *     otherwise each spelling in turn.
 *
 * Other required arguments get their default, or an allowed value mentioning "index".
 */
object IndexArgs {

    /** NSE spellings for an index, most likely first. */
    fun aliases(name: String): List<String> {
        val n = name.trim().uppercase(Locale.ENGLISH)
        val known = when (norm(n)) {
            "NIFTY50", "NIFTY" -> listOf("NIFTY 50", "NIFTY50", "NIFTY", "Nifty 50")
            "NIFTYBANK", "BANKNIFTY" -> listOf("NIFTY BANK", "BANKNIFTY", "NIFTYBANK", "Nifty Bank")
            "NIFTYNEXT50", "JUNIORNIFTY" -> listOf("NIFTY NEXT 50", "NIFTYNEXT50", "NIFTY NEXT50", "Nifty Next 50")
            "NIFTYMIDCAP100" -> listOf("NIFTY MIDCAP 100", "NIFTYMIDCAP100", "NIFTY MIDCAP100", "Nifty Midcap 100")
            "INDIAVIX" -> listOf("INDIA VIX", "INDIAVIX", "India VIX")
            "NIFTYIT" -> listOf("NIFTY IT", "NIFTYIT", "Nifty IT")
            else -> listOf(n, n.replace(" ", ""))
        }
        return (listOf(name.trim()) + known).distinctBy { it }
    }

    /** Candidate argument maps for the tool, best first. Empty = this tool can't serve [index]. */
    fun plan(index: String, args: List<ArgSpec>): List<Map<String, String>> {
        if (args.isEmpty()) return listOf(emptyMap())
        val al = aliases(index)
        val target = args.firstOrNull { matches(it, al).isNotEmpty() }
            ?: args.firstOrNull { it.name.contains("index", true) }
            ?: args.firstOrNull { a -> listOf("symbol", "name", "key", "variation", "type").any { a.name.contains(it, true) } }
            ?: args.firstOrNull { it.required }
            ?: args.first()
        val listed = matches(target, al)
        val values = when {
            target.enum.isNotEmpty() -> listed // a closed list: only its own values are valid
            else -> (listed + al).distinct()
        }
        if (values.isEmpty()) return emptyList()
        val others = args.filter { it !== target && it.required }.mapNotNull { a ->
            (a.default ?: a.enum.firstOrNull { it.contains("index", true) } ?: a.enum.firstOrNull())?.let { a.name to it }
        }.toMap()
        return values.map { v -> others + (target.name to v) }
    }

    /** Allowed values of [a] that are spellings of the index, in alias order, written as the schema writes them. */
    private fun matches(a: ArgSpec, aliases: List<String>): List<String> {
        val pool = (a.enum + a.examples + quoted(a.description)).distinct()
        if (pool.isEmpty()) return emptyList()
        return aliases.map(::norm).flatMap { n -> pool.filter { norm(it) == n } }.distinct()
    }

    /** Values written in quotes in a description: "NIFTY 50", 'NIFTY BANK', `NIFTY IT`. */
    fun quoted(text: String): List<String> =
        Regex("[\"'`‘“]([^\"'`’”]{2,40})[\"'`’”]").findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()

    /** "index*: NIFTY 50 | NIFTY BANK | … (+48)" for diagnostics. */
    fun describe(args: List<ArgSpec>): String =
        if (args.isEmpty()) "no arguments" else args.joinToString(", ") { a ->
            a.name + (if (a.required) "*" else "") + when {
                a.enum.isNotEmpty() -> ": " + a.enum.take(6).joinToString(" | ") + if (a.enum.size > 6) " … (+${a.enum.size - 6})" else ""
                a.examples.isNotEmpty() -> " e.g. " + a.examples.take(3).joinToString(" | ")
                else -> ""
            }
        }

    private fun norm(s: String) = s.uppercase(Locale.ENGLISH).filter { it.isLetterOrDigit() }
}
