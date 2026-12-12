package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.categoryLabel
import com.wealthvault.app.domain.model.isPayback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** You pay ₹1,000 for dinner; a friend pays back ₹400 of it. */
class PaybackTest {
    private val d = LocalDate.of(2026, 12, 5)

    @Test fun friend_paying_back_lowers_that_spend_and_is_not_income() {
        val dinner = Transaction(id = 1, date = d, amount = 1_000.0, direction = TxnDirection.OUT, category = TxnCategory.FOOD, merchant = "Restaurant")
        val back = Transaction(id = 2, date = d.plusDays(1), amount = 400.0, direction = TxnDirection.IN, category = TxnCategory.FOOD, merchant = "Friend")
        val salary = Transaction(id = 3, date = d, amount = 50_000.0, direction = TxnDirection.IN, category = TxnCategory.SALARY)
        val m = CashFlow.month(listOf(dinner, back, salary), YearMonth.of(2026, 12))
        assertEquals(600.0, m.spend, 0.0)
        assertEquals(50_000.0, m.income, 0.0)
        assertEquals(600.0, m.byCategory.single { it.first == Cat(TxnCategory.FOOD) }.second, 0.0)
        assertTrue(back.isPayback)
        assertEquals("Food & Dining · paid back", back.categoryLabel)
    }

    @Test fun credit_choices_include_spend_categories_after_income() {
        val c = Cat.choicesForCredit(emptyList())
        assertTrue(c.indexOf(Cat(TxnCategory.SALARY)) < c.indexOf(Cat(TxnCategory.FOOD)))
        assertTrue(Cat(TxnCategory.REFUND) in c)
        assertTrue(Cat(TxnCategory.INVESTMENT) !in c) // not a spend
    }
}
