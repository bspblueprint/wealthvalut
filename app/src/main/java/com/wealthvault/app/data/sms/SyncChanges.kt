package com.wealthvault.app.data.sms

import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.RecurringExpense

/** One line of "What changed" after an SMS sync. */
data class ChangeLine(val kind: Kind, val text: String) {
    enum class Kind(val label: String) { BALANCE("Balances"), TXN("New transactions"), BILL("Bills"), CATEGORY("Categorised") }
}

/**
 * Everything one SMS sync changed, with what's needed to put it back. Kept in memory until the next sync
 * (or until the app is closed). SMS text is never kept here either: only amounts, payees and ids.
 */
data class SyncChangeSet(
    val at: Long,
    val lines: List<ChangeLine>,
    /** Accounts / EPF / NPS as they were before (restored on undo). */
    val assetsBefore: List<Asset> = emptyList(),
    /** Accounts the sync created (removed on undo). */
    val assetsCreated: List<Long> = emptyList(),
    /** New transactions: id + SMS fingerprint (fingerprint is remembered on undo, so they aren't re-imported). */
    val txns: List<Pair<Long, String?>> = emptyList(),
    val paymentIds: List<Long> = emptyList(),
    val billsBefore: List<RecurringExpense> = emptyList(),
    val billsCreated: List<Long> = emptyList(),
    /** Earlier transactions given a category by a biller SMS: id + category before. */
    val recategorized: List<Pair<Long, Cat>> = emptyList(),
    val undone: Boolean = false,
    /** Where it came from: "SMS sync", "Statement import", "App notification". */
    val title: String = "SMS sync",
) {
    val count: Int get() = lines.size
    val canUndo: Boolean get() = !undone && (assetsBefore.isNotEmpty() || assetsCreated.isNotEmpty() || txns.isNotEmpty() ||
        paymentIds.isNotEmpty() || billsBefore.isNotEmpty() || billsCreated.isNotEmpty() || recategorized.isNotEmpty())

    fun grouped(): List<Pair<ChangeLine.Kind, List<String>>> =
        ChangeLine.Kind.entries.mapNotNull { k -> lines.filter { it.kind == k }.map { it.text }.takeIf { it.isNotEmpty() }?.let { k to it } }
}
