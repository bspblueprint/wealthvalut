package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection

/**
 * Money moved between your own accounts is neither income nor spending. Your accounts are the
 * last 4 digits you list in Settings plus the bank accounts the app tracks. Metro / transit
 * cards are your own too: travel paid from them is Transport, money loaded onto them is a transfer.
 */
object OwnAccounts {
    /** Masked numbers in an SMS: "A/C XXXXXXX1234", "XX1234", "card ending 1234", "A/c no. 001234". */
    private val MASKED = Regex(
        // IDFC masks all but 3 digits: "a/c ending XXXXXXXX345"
        """[Xx*]{2,}[\s-]?\d{0,10}?(\d{3,4})\b""" +
            """|\b(?:a/?c|acct|account|card)\.?\s*(?:no\.?|number)?\s*(?:ending(?:\s+with)?|ending\s+in)?\s*[:\-]?\s*\d{0,14}?(\d{4})\b""" +
            """|\bending\s+(?:with\s+|in\s+)?(\d{4})\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Travel cards: "offline wallet of Prepaid card", "NCMC", "Metro card". */
    val TRANSIT = Regex("""offline\s+wallet|prepaid\s+card|\bncmc\b|metro\s*(?:rail|card)|\bcmrl\b|transit\s*card""", RegexOption.IGNORE_CASE)

    /** Same account when one number ends with the other (banks show 3 or 4 digits: "345" = "2345"). */
    fun same(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.length >= 3 && long.endsWith(short)
    }

    fun inSet(a: String?, set: Set<String>): Boolean = a != null && set.any { same(it, a) }

    /** Last-4 (or last-3) digits found in [text]. */
    fun mentioned(text: String): Set<String> =
        MASKED.findAll(text).mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } }.toSet()

    /** "1234, 5678 9012" → {1234, 5678, 9012}. */
    fun parse(s: String?): Set<String> =
        Regex("""\d{4,}""").findAll(s.orEmpty()).map { it.value.takeLast(4) }.toSet()

    /** The SMS moves money between [account] and another of your [own] accounts. */
    fun isTransfer(account: String?, text: String, own: Set<String>): Boolean =
        own.isNotEmpty() && mentioned(text).any { !same(it, account) && inSet(it, own) }

    /** The other own account an SMS names ("…and a/c ending XXX668 credited"), as written in the SMS. */
    fun counterpart(account: String?, text: String, own: Set<String>): String? =
        mentioned(text).firstOrNull { !same(it, account) && inSet(it, own) }

    /**
     * Category for a transaction on one of your [transit] cards: travel paid from the card is Transport,
     * money added to it is a transfer from your own money. Null when [account] isn't a transit card.
     */
    fun transitCategory(account: String?, direction: TxnDirection, transit: Set<String>): TxnCategory? =
        if (!inSet(account, transit)) null
        else if (direction == TxnDirection.OUT) TxnCategory.TRANSPORT else TxnCategory.SELF_TRANSFER

    /** Saved transactions to recategorise once your accounts/cards are known (e.g. right after you list them). */
    fun fixes(txns: List<Transaction>, own: Set<String>, transit: Set<String>): Map<TxnCategory, Set<Long>> {
        val out = HashMap<TxnCategory, MutableSet<Long>>()
        txns.filter { it.custom == null && inSet(it.accountLast4, transit) }.forEach { t ->
            val want = transitCategory(t.accountLast4, t.direction, transit) ?: return@forEach
            if (t.category != want && t.category in setOf(TxnCategory.WALLET, TxnCategory.OTHER, TxnCategory.OTHER_INCOME)) {
                out.getOrPut(want) { HashSet() } += t.id
            }
        }
        val candidates = txns.filter {
            it.custom == null && it.category in setOf(TxnCategory.OTHER, TxnCategory.OTHER_INCOME, TxnCategory.WALLET, TxnCategory.SELF_TRANSFER)
        }
        val pairs = CashFlow.selfTransferIds(candidates, own + transit) - candidates.filter { it.category == TxnCategory.SELF_TRANSFER }.map { it.id }.toSet()
        if (pairs.isNotEmpty()) out.getOrPut(TxnCategory.SELF_TRANSFER) { HashSet() } += pairs
        return out
    }
}
