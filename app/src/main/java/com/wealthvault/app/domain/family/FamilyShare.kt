package com.wealthvault.app.domain.family

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate

/** Someone in your family group: how their bills are labelled (e.g. "Wife") and their number, as a one-way hash + last 4. */
data class FamilyMember(val label: String, val numberHash: String, val last4: String) {
    fun encode() = "$label|$numberHash|$last4"

    companion object {
        fun decode(s: String): FamilyMember? = s.split('|').takeIf { it.size == 3 }?.let { FamilyMember(it[0], it[1], it[2]) }
    }
}

/** One bill as sent by a family member's WealthVault. */
data class SharedBill(
    val name: String,
    val category: ExpenseCategory,
    val amount: Double,
    val frequency: ExpenseFrequency,
    val cycleDays: Int?,
    val cycleMonths: Int?,
    val nextDue: LocalDate,
    /** Whose bill on the sender's phone ("Self", "Child"…). */
    val person: String,
)

data class SharePacket(val from: String, val bills: List<SharedBill>, val tag: String)

/** A received share waiting for you to review: who sent it, when, and the message. */
data class PendingShare(val member: String, val at: Long, val body: String) {
    fun encode() = "$member\u001F$at\u001F$body"

    companion object {
        fun decode(s: String): PendingShare? = s.split('\u001F', limit = 3).takeIf { it.size == 3 }
            ?.let { p -> p[1].toLongOrNull()?.let { PendingShare(p[0], it, p[2]) } }
    }
}

/**
 * Family group: share your upcoming bills with your wife (and she with you) by SMS between two phones with
 * WealthVault. Both phones set the same group code; each message carries a check made from that code, and
 * the receiving app reads it only when it comes from a number in your group and the check matches. Nothing
 * is added until you review it.
 *
 * Message:
 *   WealthVault bills from Priya (2)
 *   Airtel prepaid|MOBILE_PREPAID|1099|DAYS_84|||2027-01-22|Self
 *   TNPDCL|ELECTRICITY|3429|BI_MONTHLY|||2027-01-05|Self
 *   #WV1 3f9a2c1d
 */
object FamilyShare {
    const val MARK = "#WV1"
    const val MAX_BILLS = 15
    private const val HEADER = "WealthVault bills from "
    private val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val TAG_LINE = Regex("""^#WV1\s+([0-9a-f]{8})\s*$""")

    fun newCode(random: SecureRandom = SecureRandom()): String = (1..8).map { CODE_CHARS[random.nextInt(CODE_CHARS.length)] }.joinToString("")

    fun normalizeCode(s: String): String = s.uppercase().filter { it.isLetterOrDigit() }

    /** Last 10 digits of a phone number ("+91 98765 43210" → "9876543210"), or null if it isn't one. */
    fun phoneKey(number: String?): String? = number?.filter(Char::isDigit)?.takeIf { it.length >= 10 }?.takeLast(10)

    /** One-way hash of a phone number: lets the app recognise the sender without keeping their number in the clear. */
    fun phoneHash(number: String?): String? = phoneKey(number)?.let { sha("wv-family|$it").take(16) }

    fun looksShared(body: String): Boolean = body.contains(MARK)

    private fun sha(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun tag(code: String, payload: String): String = sha(normalizeCode(code) + "\n" + payload).take(8)

    private fun clean(s: String) = s.replace('|', '/').replace('\n', ' ').trim().take(30)

    fun encode(from: String, bills: List<SharedBill>, code: String): String {
        val lines = bills.take(MAX_BILLS).map { b ->
            listOf(
                clean(b.name), b.category.name, if (b.amount % 1.0 == 0.0) b.amount.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, b.amount),
                b.frequency.name, b.cycleDays?.toString().orEmpty(), b.cycleMonths?.toString().orEmpty(), b.nextDue.toString(), clean(b.person),
            ).joinToString("|")
        }
        val payload = lines.joinToString("\n")
        return HEADER + clean(from).ifBlank { "family" } + " (${lines.size})\n" + payload + "\n$MARK ${tag(code, payload)}"
    }

    /** The bills in a shared message, or null if it isn't one or wasn't made with this group code. */
    fun decode(body: String, code: String): SharePacket? {
        if (code.isBlank()) return null
        val lines = body.replace("\r", "").lines().map { it.trim() }.filter { it.isNotEmpty() }
        val head = lines.indexOfFirst { it.startsWith(HEADER) }
        val tagAt = lines.indexOfLast { TAG_LINE.matches(it) }
        if (head < 0 || tagAt <= head) return null
        val data = lines.subList(head + 1, tagAt)
        val payload = data.joinToString("\n")
        val t = TAG_LINE.find(lines[tagAt])!!.groupValues[1]
        if (t != tag(code, payload)) return null
        val bills = data.mapNotNull { l ->
            val f = l.split('|')
            if (f.size != 8) return@mapNotNull null
            val cat = runCatching { ExpenseCategory.valueOf(f[1]) }.getOrDefault(ExpenseCategory.OTHER)
            val freq = runCatching { ExpenseFrequency.valueOf(f[3]) }.getOrNull() ?: return@mapNotNull null
            val amount = f[2].toDoubleOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
            val due = runCatching { LocalDate.parse(f[6]) }.getOrNull() ?: return@mapNotNull null
            SharedBill(f[0].ifBlank { cat.label }, cat, amount, freq, f[4].toIntOrNull(), f[5].toIntOrNull(), due, f[7].ifBlank { "Self" })
        }
        if (bills.isEmpty()) return null
        val from = lines[head].removePrefix(HEADER).substringBeforeLast(" (").trim()
        return SharePacket(from, bills, t)
    }

    /**
     * Your bills to send: your own active bills (not ones others shared with you), each with its next unpaid
     * due date, soonest first.
     */
    fun billsToShare(expenses: List<RecurringExpense>, payments: List<ExpensePayment>, today: LocalDate): List<SharedBill> =
        expenses.filter { it.active && it.sharedBy == null }.map { e ->
            val st = ExpenseSchedule.status(e, payments, today)
            SharedBill(e.name, e.category, e.amount, e.frequency, e.cycleDays, e.cycleMonths, st.dueDate, e.person)
        }.sortedBy { it.nextDue }

    /**
     * What accepting [bills] from [member] does: each becomes (or updates) a bill labelled with whose it is.
     * The sender's "Self" bills become "[member]"'s ("Wife"); others keep their label ("Child").
     * The same bill shared again (same sender, name and type) is updated, not added twice.
     */
    fun apply(bills: List<SharedBill>, member: String, existing: List<RecurringExpense>, today: LocalDate): List<RecurringExpense> =
        bills.map { b ->
            val person = if (b.person.equals("Self", true)) member else b.person
            val old = existing.firstOrNull { it.sharedBy == member && it.name.equals(b.name, true) && it.category == b.category }
            val base = old ?: RecurringExpense(
                name = b.name, category = b.category, amount = b.amount, anchorDate = b.nextDue,
                notes = "Shared by $member's WealthVault", createdOn = today,
            )
            base.copy(
                amount = b.amount, frequency = b.frequency, cycleDays = b.cycleDays, cycleMonths = b.cycleMonths,
                anchorDate = b.nextDue, person = person, sharedBy = member,
                // their payments aren't in your SMS: no matching on your bank debits
                keywords = emptyList(), reference = null, accountLast4 = null,
                createdOn = minOf(base.createdOn, b.nextDue).let { if (it.isAfter(today)) today else it },
            )
        }
}
