package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import java.time.LocalDate

/** What you owe one friend: everything marked Borrowed from friends minus Repaid to friends. */
data class FriendDebt(
    val key: String,
    val name: String,
    val borrowed: Double,
    val repaid: Double,
    val since: LocalDate,
) {
    val outstanding: Double get() = (borrowed - repaid).coerceAtLeast(0.0)
}

/**
 * Interest-free loans from friends and family, kept in step with your transactions:
 *  • a credit marked *Borrowed from friends* adds a "Loan from <name>" liability (or adds to it),
 *  • a debit marked *Repaid to friends* lowers it, and once it's fully repaid the liability is removed.
 * The balance is always worked out again from the transactions, so recategorising or deleting one fixes it.
 *
 * A repayment goes to the friend whose name shares a word with the payee ("V KUMAR" ↔ "KUMAR V"); failing
 * that, to the only friend you still owe, or else to the oldest open loan.
 */
object FriendLoans {
    /** Marks the liabilities this keeps up to date (in their notes). */
    const val TAG = "[auto:friend-loan:"

    data class Plan(val upserts: List<Liability>, val deleteIds: List<Long>) {
        val isEmpty: Boolean get() = upserts.isEmpty() && deleteIds.isEmpty()
    }

    private val NOISE = setOf("upi", "imps", "neft", "rtgs", "ift", "mr", "mrs", "ms", "the", "and", "from", "transfer", "payment", "paytm", "ybl", "okaxis", "oksbi", "okicici", "okhdfcbank", "ibl", "axl")

    /** Payee name without UPI handle, reference numbers or bank wording. */
    fun cleanName(merchant: String): String {
        val words = merchant.substringBefore('@').split(Regex("[^A-Za-z]+"))
            .filter { it.length >= 2 && it.lowercase() !in NOISE }
        return words.joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }.ifBlank { "Friend" }
    }

    fun tokens(name: String): Set<String> = name.lowercase().split(Regex("[^a-z]+")).filter { it.length >= 3 && it !in NOISE }.toSet()

    private class Acc(val key: String, val name: String, var tokens: Set<String>, val since: LocalDate) {
        var borrowed = 0.0
        var repaid = 0.0
        val open get() = borrowed - repaid > 0.5
    }

    fun debts(txns: List<Transaction>): List<FriendDebt> {
        val accs = ArrayList<Acc>()
        txns.filter { it.category == TxnCategory.FRIEND_BORROW || it.category == TxnCategory.FRIEND_REPAY }
            .sortedWith(compareBy({ it.date }, { it.id }))
            .forEach { t ->
                val name = cleanName(t.merchant)
                val tk = tokens(name)
                val match = accs.filter { tk.isNotEmpty() && (it.tokens intersect tk).isNotEmpty() }
                    .maxByOrNull { (it.tokens intersect tk).size }
                if (t.category == TxnCategory.FRIEND_BORROW) {
                    val acc = match ?: Acc(tk.sorted().joinToString("-").ifBlank { "friend" }, name, tk, t.date).also { accs += it }
                    acc.tokens = acc.tokens + tk
                    acc.borrowed += t.amount
                } else {
                    val open = accs.filter { it.open }
                    val acc = match ?: open.singleOrNull() ?: open.minByOrNull { it.since } ?: return@forEach
                    acc.repaid += t.amount
                }
            }
        return accs.map { FriendDebt(it.key, it.name, it.borrowed, it.repaid, it.since) }
    }

    fun tagOf(l: Liability): String? = l.notes.substringAfter(TAG, "").substringBefore(']', "").takeIf { l.notes.contains(TAG) && it.isNotBlank() }

    /** Changes that bring the friend-loan liabilities in line with [txns]; empty when nothing differs. */
    fun plan(txns: List<Transaction>, liabilities: List<Liability>, now: Long): Plan {
        val mine = liabilities.filter { tagOf(it) != null }.associateBy { tagOf(it)!! }
        val upserts = ArrayList<Liability>()
        val deletes = ArrayList<Long>()
        val debts = debts(txns).associateBy { it.key }
        debts.values.forEach { d ->
            val existing = mine[d.key]
            if (d.outstanding <= 0.5) {
                existing?.let { deletes += it.id }
                return@forEach
            }
            if (existing == null) {
                upserts += Liability(
                    type = LiabilityType.HAND_LOAN, name = "Loan from ${d.name}", lender = d.name,
                    principal = round2(d.borrowed), interestRate = 0.0, startDate = d.since, outstandingOverride = round2(d.outstanding),
                    notes = "Interest-free. Kept up to date from transactions marked Borrowed from friends / Repaid to friends; " +
                        "removed when fully repaid. $TAG${d.key}]",
                    updatedAt = now,
                )
            } else if (kotlin.math.abs((existing.outstandingOverride ?: existing.principal) - d.outstanding) > 0.5 ||
                kotlin.math.abs(existing.principal - d.borrowed) > 0.5 || existing.startDate != d.since
            ) {
                upserts += existing.copy(principal = round2(d.borrowed), outstandingOverride = round2(d.outstanding), startDate = d.since, updatedAt = now)
            }
        }
        // a friend loan whose transactions were all recategorised or deleted
        mine.forEach { (key, l) -> if (key !in debts) deletes += l.id }
        return Plan(upserts, deletes.distinct())
    }

    private fun round2(v: Double) = Math.round(v * 100) / 100.0
}
