package com.wealthvault.app.domain.statement

import com.wealthvault.app.domain.calc.OwnAccounts
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnDetails
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.model.merchantKey
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs

/** One line of a bank statement. Only date, amount, direction, balance and a short payee are kept. */
data class StatementRow(val date: LocalDate, val narration: String, val direction: TxnDirection, val amount: Double, val balance: Double?)

data class Statement(
    /** Last 4 digits of the account, when the file says. */
    val accountLast4: String?,
    /** Oldest first. */
    val rows: List<StatementRow>,
) {
    val from: LocalDate? get() = rows.firstOrNull()?.date
    val to: LocalDate? get() = rows.lastOrNull()?.date
    /** Balance after the last row (the newest one that has a balance). */
    val closing: Pair<LocalDate, Double>? get() = rows.lastOrNull { it.balance != null }?.let { it.date to it.balance!! }
}

class StatementException(message: String) : Exception(message)

/**
 * Reads bank statements downloaded from net banking: CSV / TXT (comma, tab, semicolon or "|"),
 * the ".xls" files many Indian banks send that are really tab-separated text or an HTML table, and
 * real Excel .xlsx. Old binary .xls (Excel 97) isn't readable on the phone: save it as CSV first.
 * Everything happens on the phone; the file isn't kept.
 */
object StatementParser {

    fun parse(bytes: ByteArray): Statement = fromTable(tables(bytes).first())

    /** Every table in a file: each worksheet of an .xlsx (in order), or the one table of a CSV / text / HTML file. */
    fun tables(bytes: ByteArray): List<List<List<String>>> {
        if (bytes.isEmpty()) throw StatementException("The file is empty.")
        return when {
            bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> xlsxSheets(bytes)
            bytes.size > 4 && (bytes[0].toInt() and 0xFF) == 0xD0 && (bytes[1].toInt() and 0xFF) == 0xCF ->
                throw StatementException("This is an old Excel (.xls) file. Open it and save as CSV or .xlsx, or download it as CSV.")
            bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF" ->
                throw StatementException("PDF files can't be read here. Download it as CSV or Excel instead.")
            else -> listOf(text(decode(bytes)))
        }
    }

    // ------------------------------------------------------------------ table → statement

    private val DATE_H = Regex("""date""", RegexOption.IGNORE_CASE)
    private val TXN_DATE_H = Regex("""(?:txn|tran|transaction|posting|post)\s*\.?\s*date""", RegexOption.IGNORE_CASE)
    private val VALUE_DATE_H = Regex("""value\s*\.?\s*(?:date|dt)""", RegexOption.IGNORE_CASE)
    private val NARR_H = Regex("""narration|description|particulars|remarks|details|transaction\s*details""", RegexOption.IGNORE_CASE)
    private val DEBIT_H = Regex("""withdrawal|debit|\bdr\b|paid\s*out""", RegexOption.IGNORE_CASE)
    private val CREDIT_H = Regex("""deposit|credit|\bcr\b|paid\s*in""", RegexOption.IGNORE_CASE)
    private val AMOUNT_H = Regex("""amount|amt""", RegexOption.IGNORE_CASE)
    private val TYPE_H = Regex("""dr\s*/\s*cr|cr\s*/\s*dr|\btype\b|debit\s*/\s*credit""", RegexOption.IGNORE_CASE)
    private val BALANCE_H = Regex("""balance|bal\b""", RegexOption.IGNORE_CASE)
    private val ACCOUNT = Regex("""(?:account|a/c|acct)\s*(?:no|number|num)?\.?\s*[:\-]?[\s_'"]*([Xx*\d][Xx*\d-]{5,24})""", RegexOption.IGNORE_CASE)

    private data class Cols(val date: Int, val narr: Int, val debit: Int, val credit: Int, val amount: Int, val type: Int, val balance: Int)

    private fun header(row: List<String>): Cols? {
        fun idx(r: Regex, not: Regex? = null, skip: Set<Int> = emptySet()) =
            row.indices.firstOrNull { i -> i !in skip && r.containsMatchIn(row[i]) && (not == null || !not.containsMatchIn(row[i])) } ?: -1
        val txnDate = idx(TXN_DATE_H)
        val date = if (txnDate >= 0) txnDate else idx(DATE_H, VALUE_DATE_H).takeIf { it >= 0 } ?: idx(DATE_H)
        if (date < 0) return null
        val balance = idx(BALANCE_H)
        val skip = setOf(date, balance)
        // "Debit card" / "Credit card" in a narration header isn't a column of amounts
        val card = Regex("""card|date|ref|no\.?$|count""", RegexOption.IGNORE_CASE)
        // a "Dr/Cr" column says which way a single Amount column went
        val type = idx(TYPE_H, null, skip)
        val debit = idx(DEBIT_H, card, skip + type)
        val credit = idx(CREDIT_H, card, skip + type + debit)
        val amount = if (debit >= 0 && credit >= 0) -1 else idx(AMOUNT_H, Regex("balance", RegexOption.IGNORE_CASE), skip)
        val ok = (debit >= 0 && credit >= 0) || (amount >= 0 && (type >= 0 || debit >= 0 || credit >= 0))
        if (!ok) return null
        return Cols(date, idx(NARR_H, null, skip), debit, credit, amount, type, balance)
    }

    fun fromTable(table: List<List<String>>): Statement {
        val h = table.take(80).indexOfFirst { header(it) != null }
        if (h < 0) throw StatementException("Couldn't find the columns (Date, Narration, Withdrawal / Deposit or Amount, Balance). Is this a bank statement?")
        val c = header(table[h])!!
        val last4 = table.take(h).firstNotNullOfOrNull { row ->
            ACCOUNT.find(row.joinToString(" "))?.groupValues?.get(1)?.filter(Char::isDigit)?.takeIf { it.length >= 3 }?.takeLast(4)
        }
        val rows = ArrayList<StatementRow>()
        table.drop(h + 1).forEach { r ->
            val d = r.getOrNull(c.date)?.let(::date) ?: return@forEach
            val narr = r.getOrNull(c.narr).orEmpty().replace(Regex("""\s+"""), " ").trim()
            val bal = r.getOrNull(c.balance)?.let(::amount)?.let { (v, dir) -> if (dir == TxnDirection.OUT) -v else v }
            val (dir, amt) = when {
                c.debit >= 0 && c.credit >= 0 -> {
                    val dr = r.getOrNull(c.debit)?.let(::amount)?.first ?: 0.0
                    val cr = r.getOrNull(c.credit)?.let(::amount)?.first ?: 0.0
                    if (dr > 0.0) TxnDirection.OUT to dr else if (cr > 0.0) TxnDirection.IN to cr else return@forEach
                }
                else -> {
                    val (v, sign) = r.getOrNull(c.amount)?.let(::amount) ?: return@forEach
                    val t = r.getOrNull(c.type).orEmpty()
                    val dir = when {
                        Regex("""\b(?:dr|debit|withdrawal)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) -> TxnDirection.OUT
                        Regex("""\b(?:cr|credit|deposit)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) -> TxnDirection.IN
                        sign != null -> sign
                        c.debit >= 0 -> TxnDirection.OUT
                        else -> TxnDirection.IN
                    }
                    if (v <= 0.0) return@forEach
                    dir to v
                }
            }
            rows += StatementRow(d, narr, dir, amt, bal)
        }
        if (rows.isEmpty()) throw StatementException("No transactions found under the header row.")
        // newest-first files are turned around; rows of one day keep their order
        val ordered = if (rows.first().date.isAfter(rows.last().date)) rows.reversed() else rows
        return Statement(last4, ordered)
    }

    // ------------------------------------------------------------------ cells

    private val FORMATS: List<DateTimeFormatter> = listOf(
        "d/M/uuuu", "d-M-uuuu", "d.M.uuuu", "d-MMM-uuuu", "d MMM uuuu", "d/MMM/uuuu", "uuuu-M-d", "d-MMMM-uuuu", "d MMMM uuuu", "MMM d uuuu",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) } +
        listOf("d/M/", "d-M-", "d.M.", "d-MMM-", "d MMM ", "d/MMM/").map { p ->
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(p).appendValueReduced(ChronoField.YEAR, 2, 2, 2000).toFormatter(Locale.ENGLISH)
        }

    fun date(raw: String): LocalDate? {
        var s = raw.trim().trim('\'', '"').replace(",", " ").replace(Regex("""\s+"""), " ")
        if (s.isEmpty()) return null
        // Excel serial day numbers (xlsx)
        s.toDoubleOrNull()?.let { n -> return if (n in 20_000.0..80_000.0) LocalDate.of(1899, 12, 30).plusDays(n.toLong()) else null }
        // drop a time part: "06/12/2026 14:03:22", "2026-12-06T10:00"
        s = s.replace(Regex("""[T ]\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp][Mm])?$"""), "").trim()
        s = s.replace(Regex("[A-Za-z]+")) { it.value.lowercase().replaceFirstChar(Char::uppercase) }
        FORMATS.forEach { f -> runCatching { return LocalDate.parse(s, f) } }
        return null
    }

    /** "1,23,456.78", "₹ 500", "250.00 Cr", "(120.00)", "-75" → value and, when written, the direction. */
    fun amount(raw: String): Pair<Double, TxnDirection?>? {
        val s = raw.trim().trim('\'', '"')
        if (s.isEmpty() || s == "-") return null
        val dir = when {
            Regex("""\b(?:cr|credit)\.?$""", RegexOption.IGNORE_CASE).containsMatchIn(s) -> TxnDirection.IN
            Regex("""\b(?:dr|debit)\.?$""", RegexOption.IGNORE_CASE).containsMatchIn(s) -> TxnDirection.OUT
            s.startsWith("-") || (s.startsWith("(") && s.endsWith(")")) -> TxnDirection.OUT
            else -> null
        }
        val num = s.replace(Regex("""[^\d.]"""), "")
        if (num.isEmpty() || num.count { it == '.' } > 1) return null
        return num.toDoubleOrNull()?.let { it to dir }
    }

    // ------------------------------------------------------------------ file formats

    private fun decode(bytes: ByteArray): String {
        // UTF-16 (some Excel "Unicode text" exports) or UTF-8 with / without BOM
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xFE) return String(bytes, Charsets.UTF_16LE).drop(1)
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF) return String(bytes, Charsets.UTF_16BE).drop(1)
        return String(bytes, Charsets.UTF_8).removePrefix("﻿")
    }

    fun text(s: String): List<List<String>> {
        if (Regex("""<\s*(?:table|tr)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) return html(s)
        val lines = s.lines().filter { it.isNotBlank() }
        val sample = lines.take(60)
        val delim = listOf('\t', ',', ';', '|').maxByOrNull { d -> sample.count { l -> l.count { it == d } >= 3 } } ?: ','
        return lines.map { splitLine(it, delim) }
    }

    private fun splitLine(line: String, d: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                ch == d && !q -> { out += sb.toString().trim(); sb.setLength(0) }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString().trim()
        return out
    }

    private fun unescape(s: String) = s.replace(Regex("""<[^>]+>"""), " ").replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("""\s+"""), " ").trim()

    private fun html(s: String): List<List<String>> =
        Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(s).map { tr ->
            Regex("""<t[dh]\b[^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(tr.groupValues[1])
                .map { unescape(it.groupValues[1]) }.toList()
        }.filter { it.isNotEmpty() }.toList()

    /** Every worksheet of an .xlsx, sheet1 first (shared strings, inline strings, numbers). */
    private fun xlsxSheets(bytes: ByteArray): List<List<List<String>>> {
        val files = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) files[e.name] = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        val names = files.keys.filter { Regex("""xl/worksheets/sheet\d+\.xml""").matches(it) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        if (names.isEmpty()) throw StatementException("No worksheet found in this Excel file.")
        val shared = files["xl/sharedStrings.xml"]?.let { x ->
            Regex("""<si>(.*?)</si>""", RegexOption.DOT_MATCHES_ALL).findAll(x).map { si ->
                Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1]).joinToString("") { unescape(it.groupValues[1]) }
            }.toList()
        } ?: emptyList()
        return names.map { sheetRows(files.getValue(it), shared) }
    }

    private fun sheetRows(sheet: String, shared: List<String>): List<List<String>> =
        Regex("""<row\b[^>]*>(.*?)</row>""", RegexOption.DOT_MATCHES_ALL).findAll(sheet).map { row ->
            val cells = sortedMapOf<Int, String>()
            Regex("""<c\b([^>]*?)(?:/>|>(.*?)</c>)""", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).forEach { c ->
                val attrs = c.groupValues[1]
                val ref = Regex("""r="([A-Z]+)\d+"""").find(attrs)?.groupValues?.get(1) ?: return@forEach
                val col = ref.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
                val type = Regex("""t="(\w+)"""").find(attrs)?.groupValues?.get(1)
                val inner = c.groupValues[2]
                val v = Regex("""<v>(.*?)</v>""", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
                cells[col] = when (type) {
                    "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    "inlineStr" -> Regex("""<t[^>]*>(.*?)</t>""", RegexOption.DOT_MATCHES_ALL).findAll(inner).joinToString("") { unescape(it.groupValues[1]) }
                    else -> v?.let(::unescape).orEmpty()
                }
            }
            val n = (cells.keys.maxOrNull() ?: -1) + 1
            List(n) { cells[it].orEmpty() }
        }.filter { r -> r.any { it.isNotBlank() } }.toList()
}

/** What importing a statement into one account would do. */
data class StatementPlan(
    val newTxns: List<Transaction>,
    /** Rows already in the app (from SMS or an earlier import). */
    val alreadyThere: Int,
    /** The account with the statement's closing balance, when the statement is newer than what the app has. */
    val balanceUpdate: Asset?,
    /** Each statement row that was already in the app, with the entry it matched. */
    val matched: List<StatementMatch> = emptyList(),
    /** Entries already in the app that get the statement's details (reference, mode, balance, payee, account). */
    val enriched: List<Transaction> = emptyList(),
)

/** A statement row and the entry already in the app for the same money; [byReference] = same reference number. */
data class StatementMatch(val row: StatementRow, val txn: Transaction, val byReference: Boolean)

object StatementImport {
    private val NOISE = setOf("upi", "dr", "cr", "imps", "neft", "rtgs", "p2a", "p2m", "mb", "ib", "inb", "trf", "transfer", "to", "from", "by", "payment", "pay", "ref", "txn", "the", "via", "bil", "onl", "ach", "nach", "ecs")

    /** A short payee from a narration: "UPI/DR/634010/SWIGGY/YESB/…" → "SWIGGY"; "NEFT-XYZ LTD-…" → "XYZ LTD". */
    fun payee(narration: String): String {
        val parts = narration.split('/', '-', ':', '*', '|').map { it.trim() }.filter { it.isNotEmpty() }
        fun noise(p: String) = p.lowercase().split(' ').filter { it.isNotBlank() }.all { it in NOISE }
        val pick = parts.firstOrNull { p -> p.count(Char::isLetter) >= 3 && !noise(p) && !p.contains('@') && p.count(Char::isDigit) < 4 }
        return (pick ?: narration).replace(Regex("""\s+"""), " ").trim().take(40)
    }

    fun plan(
        s: Statement,
        account: Asset,
        existing: List<Transaction>,
        rules: Map<String, Cat>,
        own: Set<String>,
        now: Long,
        zone: ZoneId,
    ): StatementPlan {
        val last4 = account.extra(X.ACCOUNT_LAST4) ?: s.accountLast4
        // entries for this account, plus ones whose account wasn't known (UPI app notifications, SMS without a number)
        val pool = existing.filter { t ->
            (last4 != null && OwnAccounts.same(t.accountLast4, last4)) || (t.accountLast4 == null && t.source != SOURCE_STATEMENT)
        }.toMutableList()
        val out = ArrayList<Transaction>()
        val matched = ArrayList<StatementMatch>()
        val enriched = LinkedHashMap<Long, Transaction>()
        val perDay = HashMap<String, Int>()
        s.rows.forEach { r ->
            val rowInfo = TxnDetails.fromText(r.narration)
            val m = bestMatch(r, rowInfo[TxnDetails.REF], last4, pool)
            if (m != null) {
                pool.remove(m.txn)
                matched += m
                val withMore = if (m.txn.source == Transaction.SOURCE_MANUAL) {
                    // an entry you added: only fill in what it doesn't have
                    m.txn.copy(
                        details = TxnDetails.merge(m.txn.details, rowDetails(r, rowInfo)),
                        merchant = m.txn.merchant.ifBlank { payee(r.narration) },
                        accountLast4 = m.txn.accountLast4 ?: last4,
                    )
                } else {
                    preferStatement(m.txn, r, rowDetails(r, rowInfo), last4, rules, own)
                }
                if (withMore != m.txn && m.txn.id != 0L) enriched[m.txn.id] = withMore
                return@forEach
            }
            val payee = payee(r.narration)
            val base = "stmt|${last4 ?: account.id}|${r.date}|${"%.2f".format(Locale.ROOT, r.amount)}|${r.direction.name}"
            val k = perDay.merge(base, 1, Int::plus)!!
            val self = OwnAccounts.isTransfer(last4, r.narration, own)
            val cat = rules[merchantKey(payee)]
                ?: Cat(if (self) TxnCategory.SELF_TRANSFER else TxnCategorizer.categorize(r.direction, r.narration, payee))
            out += Transaction(
                date = r.date, amount = r.amount, direction = r.direction, category = cat.base, custom = cat.custom,
                merchant = payee, accountLast4 = last4, bank = account.institution.takeIf { it.isNotBlank() },
                source = SOURCE_STATEMENT, note = "From bank statement",
                // the balance after the row makes the key unique for identical rows on the same day
                fingerprint = "$base|$k|${r.balance ?: ""}", createdAt = now,
                details = rowDetails(r, rowInfo),
            )
        }
        val closing = s.closing
        val update = closing?.let { (d, bal) ->
            val end = minOf(now, d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)
            if (end <= account.updatedAt) null
            else account.copy(currentValue = bal, updatedAt = end, extras = account.extras - X.BALANCE_EST)
        }
        return StatementPlan(out, matched.size, update, matched, enriched.values.toList())
    }

    /**
     * An SMS (or app-notification) entry meets its statement row: the statement wins on date, payee, reference,
     * mode and balance after; the SMS keeps its time and sender, and its payee is kept as "SMS payee".
     * A category you chose stays; an uncategorised ("Other") entry takes the statement's category.
     */
    fun preferStatement(t: Transaction, r: StatementRow, rowDetails: String, last4: String?, rules: Map<String, Cat>, own: Set<String>): Transaction {
        val stmtPayee = payee(r.narration).takeIf { p -> p.count(Char::isLetter) >= 3 }
        val sms = TxnDetails.decode(t.details)
        val row = TxnDetails.decode(rowDetails) - TxnDetails.VIA
        val extra = buildMap<String, String> {
            put(TxnDetails.ALSO, "Statement")
            if (stmtPayee != null && t.merchant.isNotBlank() && !t.merchant.equals(stmtPayee, true)) put(TxnDetails.SMS_PAYEE, t.merchant)
        }
        val details = TxnDetails.encode(sms + row + extra)
        val uncategorised = t.custom == null && (t.category == TxnCategory.OTHER || t.category == TxnCategory.OTHER_INCOME)
        val newCat = if (!uncategorised) t.cat else {
            val payeeName = stmtPayee ?: t.merchant
            rules[merchantKey(payeeName)]
                ?: Cat(if (OwnAccounts.isTransfer(last4, r.narration, own)) TxnCategory.SELF_TRANSFER else TxnCategorizer.categorize(r.direction, r.narration, payeeName))
        }
        return t.withCat(newCat).copy(
            date = r.date,
            merchant = stmtPayee ?: t.merchant,
            accountLast4 = last4 ?: t.accountLast4,
            details = details,
        )
    }

    /**
     * A statement row already saved for this new SMS payment: same direction and amount, and either the same
     * reference (up to a week apart) or the same account within 2 days. Then the SMS isn't added again.
     */
    fun statementTwin(t: Transaction, rows: List<Transaction>): Transaction? = rows.asSequence()
        .filter { it.source == SOURCE_STATEMENT && it.direction == t.direction && abs(it.amount - t.amount) < 0.01 }
        .mapNotNull { s ->
            val days = abs(ChronoUnit.DAYS.between(s.date, t.date))
            val a = t.info[TxnDetails.REF]
            val b = s.info[TxnDetails.REF]
            val sameRef = a != null && b != null && (a.equals(b, true) || a.endsWith(b, true) || b.endsWith(a, true))
            val ok = when {
                sameRef -> days <= 7
                a != null && b != null -> false
                OwnAccounts.same(s.accountLast4, t.accountLast4) -> days <= 2
                else -> false
            }
            if (ok) s to ((if (sameRef) 0L else 100L) + days) else null
        }
        .minByOrNull { it.second }?.first

    /** The statement row keeps its values (it has priority) and learns the SMS's time, sender and payee. */
    fun withSms(stmt: Transaction, sms: Transaction): Transaction {
        val s = TxnDetails.decode(sms.details)
        val extra = buildMap<String, String> {
            put(TxnDetails.ALSO, "SMS")
            s[TxnDetails.TIME]?.let { put(TxnDetails.TIME, it) }
            if (sms.merchant.isNotBlank() && !sms.merchant.equals(stmt.merchant, true)) put(TxnDetails.SMS_PAYEE, sms.merchant)
        }
        return stmt.copy(
            details = TxnDetails.encode(TxnDetails.decode(stmt.details) + (s - TxnDetails.VIA).filterKeys { it !in TxnDetails.decode(stmt.details) } + extra),
            accountLast4 = stmt.accountLast4 ?: sms.accountLast4,
        )
    }

    private fun rowDetails(r: StatementRow, info: Map<String, String>): String =
        TxnDetails.encode(info + listOfNotNull(r.balance?.let { TxnDetails.BALANCE to "%.2f".format(Locale.ROOT, it) }, TxnDetails.VIA to "Statement"))

    /**
     * The entry already in the app for this row: same direction and amount, and either the same reference number
     * (up to a week apart) or within 2 days (SMS date vs posting date; 1 day when the entry has no account).
     * Closest wins: reference, then same account, then nearest date, then a payee in common.
     */
    fun bestMatch(r: StatementRow, ref: String?, last4: String?, pool: List<Transaction>): StatementMatch? {
        val words = payee(r.narration).lowercase().split(' ').filter { it.length >= 3 }.toSet()
        return pool.asSequence()
            .filter { t -> t.direction == r.direction && abs(t.amount - r.amount) < 0.01 }
            .mapNotNull { t ->
                val days = abs(ChronoUnit.DAYS.between(t.date, r.date))
                val theirRef = t.info[TxnDetails.REF]
                val sameRef = ref != null && theirRef != null && (ref.equals(theirRef, true) || ref.endsWith(theirRef, true) || theirRef.endsWith(ref, true))
                val sameAccount = last4 != null && OwnAccounts.same(t.accountLast4, last4)
                val ok = when {
                    sameRef -> days <= 7
                    ref != null && theirRef != null -> false // both have references and they differ: different payments
                    sameAccount -> days <= 2
                    else -> days <= 1
                }
                if (!ok) return@mapNotNull null
                val payeeHit = words.any { t.merchant.contains(it, true) }
                val score = (if (sameRef) 0 else 100) + (if (sameAccount) 0 else 10) + days * 2 + (if (payeeHit) 0 else 1)
                Triple(t, score, sameRef)
            }
            .minByOrNull { it.second }
            ?.let { StatementMatch(r, it.first, it.third) }
    }

    const val SOURCE_STATEMENT = "STATEMENT"
}
