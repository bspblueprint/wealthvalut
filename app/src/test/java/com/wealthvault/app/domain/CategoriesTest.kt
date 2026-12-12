package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CategoriesTest {

    @Test fun spend_list_is_exactly_as_asked_plus_other() {
        assertEquals(
            listOf(
                "Housing & Rent", "Food & Dining", "Groceries", "Transport", "Healthcare", "Education", "Insurance", "EMI & Loans",
                "Loan Interest", "Entertainment", "EB bill", "Broadband", "Mobile recharge", "Gas bill", "Utilities", "Shopping", "Investment", "Travel & Vacations", "Subscriptions",
                "Personal Care", "Credit Card Payment", "Taxes", "Car Cleaning", "Car Maintenance", "Bike Maintenance", "Milk Card", "Can Water", "Petrol", "Home Maintenance",
                "DIGI Gold", "Transfer to spouse", "Family support", "E-commerce", "Transfer to UPI Lite / Wallet", "Cash Withdrawal", "Self Transfer",
                "Repaid to friends", "Other spend",
            ),
            TxnCategory.spendChoices.map { it.label },
        )
    }

    @Test fun income_list_is_exactly_as_asked() {
        assertEquals(
            listOf("Salary", "Freelance", "Rental Income", "Dividend", "Interest", "Business", "Bonus", "Investment Proceeds",
                "Tax Refund", "Self Transfer", "Borrowed from friends", "Other Income"),
            TxnCategory.incomeChoices.map { it.label },
        )
    }

    @Test fun custom_categories_round_trip_and_count_as_their_type() {
        val gym = Cat.custom("  Gym   membership ", income = false)
        assertEquals("Gym membership", gym.label)
        assertEquals(TxnKind.SPEND, gym.kind)
        assertEquals(gym, Cat.parse(gym.key))
        val tuition = Cat.custom("Tuition classes", income = true)
        assertEquals(TxnKind.INCOME, tuition.kind)
        assertTrue(tuition.isIncome)
        assertEquals(tuition, Cat.parse(tuition.key))
        assertEquals(Cat(TxnCategory.MILK), Cat.parse("MILK"))
        assertNull(Cat.parse("CUSTOM_OUT:"))
        assertNull(Cat.parse("NOT_A_CATEGORY"))
        // offered after the built-ins of the same type only
        val choices = Cat.choices(income = false, customs = listOf(gym, tuition))
        assertEquals(gym, choices.last())
        assertFalse(tuition in choices)
    }

    @Test fun custom_spend_gets_its_own_line_in_the_breakdown() {
        val d = LocalDate.of(2026, 12, 2)
        val gym = Cat.custom("Gym", income = false)
        val txns = listOf(
            Transaction(id = 1, date = d, amount = 1500.0, direction = TxnDirection.OUT, category = TxnCategory.OTHER).withCat(gym),
            Transaction(id = 2, date = d, amount = 400.0, direction = TxnDirection.OUT, category = TxnCategory.OTHER),
            Transaction(id = 3, date = d, amount = 300.0, direction = TxnDirection.OUT, category = TxnCategory.MILK),
        )
        val m = CashFlow.month(txns, YearMonth.of(2026, 12))
        assertEquals(2200.0, m.spend, 0.0)
        assertEquals(listOf("Gym" to 1500.0, "Other spend" to 400.0, "Milk Card" to 300.0), m.byCategory.map { it.first.label to it.second })
    }

    @Test fun auto_categories_for_the_new_list() {
        fun out(m: String) = TxnCategorizer.categorize(TxnDirection.OUT, "debited", m)
        fun inc(m: String) = TxnCategorizer.categorize(TxnDirection.IN, "credited", m)
        assertEquals(TxnCategory.MILK, out("AAVIN MILK"))
        assertEquals(TxnCategory.ECOMMERCE, out("AMAZON SELLER SERVICES"))
        assertEquals(TxnCategory.ECOMMERCE, out("FLIPKART INTERNET"))
        assertEquals(TxnCategory.TRANSPORT, out("UBER INDIA"))
        assertEquals(TxnCategory.TRAVEL, out("MAKEMYTRIP"))
        assertEquals(TxnCategory.SUBSCRIPTIONS, out("TATA PLAY"))
        assertEquals(TxnCategory.HOME_MAINTENANCE, out("MYGATE"))
        assertEquals(TxnCategory.CAR_CLEANING, out("SPARKLE CAR WASH"))
        assertEquals(TxnCategory.DIGI_GOLD, out("SAFEGOLD DIGITAL GOLD"))
        assertEquals(TxnCategory.TAXES, out("INCOME TAX DEPT ADVANCE TAX"))
        assertEquals(TxnCategory.FUEL, out("HPCL PETROL PUMP"))
        assertEquals(TxnCategory.BONUS, inc("ACME CORP BONUS"))
        assertEquals(TxnCategory.TAX_REFUND, inc("CPC ITDTAX REFUND"))
        assertEquals(TxnCategory.INVESTMENT_PROCEEDS, inc("ICCL ZERODHA REDEMPTION"))
        // proceeds net against investing, not income
        assertEquals(TxnKind.INVEST, TxnCategory.INVESTMENT_PROCEEDS.kind)
    }
}
