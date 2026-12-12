package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.domain.calc.UpcomingKind
import com.wealthvault.app.domain.calc.UpcomingLines
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The upcoming widget's rows: type and last payment. Made-up bills. */
class UpcomingLinesTest {
    private val today = LocalDate.of(2026, 12, 6)

    @Test fun ten_rows_with_type_and_last_payment() {
        val bills = (1..12).map { i ->
            RecurringExpense(
                id = i.toLong(), name = "Bill $i", amount = 100.0 * i, anchorDate = today.plusDays(i.toLong()),
                category = if (i % 2 == 0) ExpenseCategory.MOBILE_PREPAID else ExpenseCategory.INTERNET_MOBILE,
                frequency = ExpenseFrequency.MONTHLY, person = if (i == 2) "Wife" else "Self", createdOn = today.minusYears(1),
            )
        }
        val pays = listOf(
            ExpensePayment(expenseId = 2, dueDate = today.minusDays(28), paidOn = today.minusDays(29), amount = 199.0, source = "SMS"),
            ExpensePayment(expenseId = 2, dueDate = today.minusDays(56), paidOn = today.minusDays(57), amount = 179.0, source = "SMS"),
        )
        val events = Upcoming.build(emptyList(), bills, pays, today) +
            UpcomingEvent(today.plusDays(40), "Term policy", "Premium", 12_000.0, UpcomingKind.INSURANCE)
        val lines = UpcomingLines.build(events, bills, pays)
        assertEquals(10, lines.size)
        assertEquals("Bill 1", lines[0].title)
        assertEquals("Internet", lines[0].type)
        assertNull(lines[0].lastPaidOn)
        assertEquals("Mobile · Wife", lines[1].type)
        assertEquals(today.minusDays(29), lines[1].lastPaidOn)
        assertEquals(199.0, lines[1].lastPaidAmount!!, 0.0)
        // portfolio items get a type from their kind
        assertEquals("Insurance", UpcomingLines.build(events.takeLast(1), bills, pays).single().type)
    }
}
