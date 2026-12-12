package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.ExpenseState
import com.wealthvault.app.domain.family.FamilyMember
import com.wealthvault.app.domain.family.FamilyShare
import com.wealthvault.app.domain.family.PendingShare
import com.wealthvault.app.domain.family.SharedBill
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.sms.SmsPrefilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Sharing bills between two phones of a family group. Made-up numbers. */
class FamilyShareTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val code = "K7F2QX9M"
    private val bills = listOf(
        SharedBill("Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 1099.0, ExpenseFrequency.DAYS_84, null, null, LocalDate.of(2027, 1, 22), "Self"),
        SharedBill("School | van", ExpenseCategory.SCHOOL_FEES, 2500.5, ExpenseFrequency.CUSTOM, null, 2, LocalDate.of(2026, 12, 15), "Child"),
    )

    @Test fun round_trip_with_the_group_code() {
        val sms = FamilyShare.encode("Priya", bills, code)
        assertTrue(sms.startsWith("WealthVault bills from Priya (2)"))
        assertTrue(SmsPrefilter.relevant(sms)) // reaches the reader
        val p = FamilyShare.decode(sms, code.lowercase())!!
        assertEquals("Priya", p.from)
        assertEquals(2, p.bills.size)
        assertEquals(bills[0], p.bills[0])
        assertEquals("School / van", p.bills[1].name) // "|" can't break the format
        assertEquals(2, p.bills[1].cycleMonths)
        assertEquals(2500.5, p.bills[1].amount, 0.0)
    }

    @Test fun wrong_code_or_edited_message_is_rejected() {
        val sms = FamilyShare.encode("Priya", bills, code)
        assertNull(FamilyShare.decode(sms, "OTHERCODE"))
        assertNull(FamilyShare.decode(sms.replace("1099", "9999"), code))
        assertNull(FamilyShare.decode("Your OTP is 1234", code))
        assertNull(FamilyShare.decode(sms, ""))
    }

    @Test fun numbers_are_recognised_by_hash_only() {
        val h = FamilyShare.phoneHash("+91 90000 00456")!!
        assertEquals(h, FamilyShare.phoneHash("9000000456"))
        assertEquals(h, FamilyShare.phoneHash("+919000000456"))
        assertNotEquals(h, FamilyShare.phoneHash("9000000457"))
        assertNull(FamilyShare.phoneHash("AX-AIRTEL"))
        assertTrue(!h.contains("9000000456"))
        val m = FamilyMember("Wife", h, "0456")
        assertEquals(m, FamilyMember.decode(m.encode()))
        val p = PendingShare("Wife", 123L, "line1\nline2 | x")
        assertEquals(p, PendingShare.decode(p.encode()))
    }

    @Test fun accepted_bills_are_hers_and_update_on_the_next_share() {
        val added = FamilyShare.apply(bills, "Wife", emptyList(), today)
        assertEquals(listOf("Wife", "Child"), added.map { it.person })
        assertTrue(added.all { it.sharedBy == "Wife" && it.keywords.isEmpty() && it.id == 0L })
        assertEquals(LocalDate.of(2027, 1, 22), added[0].anchorDate)
        // shared again with a new date and price: the same bill is updated
        val saved = added.mapIndexed { i, e -> e.copy(id = 10L + i) }
        val again = FamilyShare.apply(listOf(bills[0].copy(amount = 1199.0, nextDue = LocalDate.of(2027, 4, 16))), "Wife", saved, today)
        assertEquals(10L, again.single().id)
        assertEquals(1199.0, again.single().amount, 0.0)
        // never overdue for you, never matched to your debits, not in your monthly totals
        val shared = saved[0].copy(anchorDate = LocalDate.of(2026, 12, 1), frequency = ExpenseFrequency.MONTHLY, createdOn = LocalDate.of(2026, 11, 1))
        assertTrue(ExpenseSchedule.status(shared, emptyList(), today).state != ExpenseState.OVERDUE)
        assertEquals(0, ExpenseSchedule.summary(listOf(shared), emptyList(), today).overdueCount)
        assertEquals(0.0, ExpenseSchedule.summary(listOf(shared), emptyList(), today).monthlyCommitment, 0.0)
    }

    @Test fun my_bills_to_share_skip_ones_shared_with_me() {
        val mine = RecurringExpense(id = 1, name = "Jio", category = ExpenseCategory.MOBILE_PREPAID, amount = 349.0, frequency = ExpenseFrequency.DAYS_28,
            anchorDate = LocalDate.of(2026, 12, 20), createdOn = today)
        val hers = mine.copy(id = 2, name = "Her Airtel", sharedBy = "Wife")
        val out = FamilyShare.billsToShare(listOf(mine, hers), emptyList(), today)
        assertEquals(listOf("Jio"), out.map { it.name })
        assertEquals(LocalDate.of(2026, 12, 20), out.single().nextDue)
    }
}
