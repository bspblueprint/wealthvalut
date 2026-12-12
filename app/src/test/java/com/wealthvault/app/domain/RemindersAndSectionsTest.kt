package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.Reminders
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.UpcomingKind
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Made-up payments. */
class RemindersAndSectionsTest {
    private val today = LocalDate.of(2026, 12, 5)
    private val events = listOf(
        UpcomingEvent(today.plusDays(1), "Jio prepaid (Wife)", "Mobile", 349.0, UpcomingKind.SUBSCRIPTION),
        UpcomingEvent(today.plusDays(2), "Electricity · TNPDCL", "Every 2 months", 2_600.0, UpcomingKind.BILL),
        UpcomingEvent(today.plusDays(5), "Home loan EMI", "EMI", 11_700.0, UpcomingKind.EMI),
        UpcomingEvent(today, "Milk card", "Monthly", 900.0, UpcomingKind.BILL),
    )

    @Test fun reminds_one_and_two_days_before_once() {
        val r = Reminders.due(events, today, Reminders.DEFAULT_DAYS, emptySet())
        assertEquals(listOf("Jio prepaid (Wife)", "Electricity · TNPDCL"), r.map { it.event.title })
        assertEquals(listOf("Due tomorrow", "Due in 2 days"), r.map { it.whenText() })
        // already sent → not again
        val again = Reminders.due(events, today, Reminders.DEFAULT_DAYS, r.map { it.key }.toSet())
        assertTrue(again.isEmpty())
        // next day: the TNPDCL bill gets its "tomorrow" reminder
        val next = Reminders.due(events, today.plusDays(1), Reminders.DEFAULT_DAYS, r.map { it.key }.toSet())
        assertEquals(listOf("Electricity · TNPDCL"), next.map { it.event.title })
        assertEquals("Jio prepaid (Wife) · ₹349", Reminders.line(r[0]) { "₹" + it.toInt() })
        // on the day, if asked for
        assertEquals(listOf("Milk card", "Jio prepaid (Wife)"), Reminders.due(events, today, setOf(0, 1), emptySet()).map { it.event.title })
    }

    @Test fun prunes_past_keys() {
        val keys = setOf("2026-12-04|Old bill|1", "2026-12-06|Jio prepaid (Wife)|1", "junk")
        assertEquals(setOf("2026-12-06|Jio prepaid (Wife)|1"), Reminders.prune(keys, today))
    }

    @Test fun picker_groups_are_the_same_for_every_entry() {
        val out = Cat.sections(false, emptyList())
        assertEquals(listOf("Spending", "Investing", "Moved, not spent", "Paying back a friend"), out.map { it.title })
        assertTrue(out[0].cats.all { it.kind == TxnKind.SPEND })
        assertTrue(Cat(TxnCategory.SELF_TRANSFER) in out[2].cats)
        val inn = Cat.sections(true, listOf(Cat.custom("Chit fund", income = true), Cat.custom("Pet care", income = false)))
        assertEquals(listOf("Income", "Paid back by a friend", "Refund / cashback", "Investing", "Moved, not income", "Borrowed from a friend"), inn.map { it.title })
        assertTrue(inn[0].cats.all { it.kind == TxnKind.INCOME })
        assertTrue(Cat.custom("Chit fund", income = true) in inn[0].cats)
        assertTrue(Cat(TxnCategory.FOOD) in inn[1].cats && Cat.custom("Pet care", income = false) in inn[1].cats)
        // nothing offered twice
        val flat = inn.flatMap { it.cats }
        assertEquals(flat.size, flat.distinct().size)
    }
}
