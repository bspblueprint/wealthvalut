package com.wealthvault.app.data.family

import com.wealthvault.app.data.kite.KeystoreCipher
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.family.FamilyMember
import com.wealthvault.app.domain.family.FamilyShare
import com.wealthvault.app.domain.family.PendingShare
import com.wealthvault.app.domain.family.SharePacket
import com.wealthvault.app.domain.family.SharedBill
import com.wealthvault.app.domain.model.RecurringExpense
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** A received share ready to review: each bill and whether it's new or updates one you have. */
data class ShareReview(val pending: PendingShare, val packet: SharePacket, val rows: List<Pair<SharedBill, RecurringExpense>>) {
    fun isUpdate(i: Int) = rows[i].second.id != 0L
}

/**
 * Family group (Settings › Family group): members, the shared code, sending your bills by SMS and adding
 * the bills a member sent you after you review them.
 */
@Singleton
class FamilyGroup @Inject constructor(
    private val settings: SettingsStore,
    private val repo: FinanceRepository,
) {
    suspend fun setCode(code: String) = settings.setFamilyCode(FamilyShare.normalizeCode(code))

    /** False if the number isn't a 10-digit mobile number. */
    suspend fun addMember(label: String, number: String): Boolean {
        val hash = FamilyShare.phoneHash(number) ?: return false
        val key = FamilyShare.phoneKey(number)!!
        settings.putFamilyMember(FamilyMember(label.trim().ifBlank { "Family" }, hash, key.takeLast(4)), KeystoreCipher.encrypt(key))
        return true
    }

    suspend fun removeMember(label: String) = settings.removeFamilyMember(label)

    /** The member's number for sending (decrypted only when you tap send). */
    suspend fun numberOf(label: String): String? =
        settings.current().familyNumbers.firstOrNull { it.startsWith("$label|") }?.substringAfter('|')?.let { KeystoreCipher.decrypt(it) }

    suspend fun myBills(): List<SharedBill> =
        FamilyShare.billsToShare(repo.expensesFlow.first(), repo.expensePaymentsFlow.first(), LocalDate.now())

    /** The SMS text for [bills] (null without a group code). */
    suspend fun shareText(bills: List<SharedBill>): String? {
        val st = settings.current()
        if (st.familyCode.isBlank() || bills.isEmpty()) return null
        return FamilyShare.encode(st.userName.orEmpty().substringBefore(' '), bills, st.familyCode)
    }

    suspend fun reviews(): List<ShareReview> {
        val st = settings.current()
        val existing = repo.expensesFlow.first()
        val today = LocalDate.now()
        return st.familyPending.mapNotNull { p ->
            val packet = FamilyShare.decode(p.body, st.familyCode) ?: return@mapNotNull null
            ShareReview(p, packet, packet.bills.zip(FamilyShare.apply(packet.bills, p.member, existing, today)))
        }
    }

    /** Adds / updates the chosen bills; the share is then done. Returns how many. */
    suspend fun accept(r: ShareReview, chosen: Set<Int>): Int {
        var n = 0
        r.rows.forEachIndexed { i, (_, e) -> if (i in chosen) { repo.save(e); n++ } }
        settings.resolveFamilyPending(r.pending, r.packet.tag)
        return n
    }

    suspend fun dismiss(r: ShareReview) = settings.resolveFamilyPending(r.pending, r.packet.tag)

    /** A share pasted from another app (WhatsApp, email): checked with your group code, then waits for review like an SMS. */
    suspend fun paste(text: String, member: String): Boolean {
        val st = settings.current()
        val p = FamilyShare.decode(text, st.familyCode) ?: return false
        if (p.tag in st.familyHandled) return true
        settings.addFamilyPending(PendingShare(member, System.currentTimeMillis(), text.trim()))
        return true
    }
}
