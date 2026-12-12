package com.wealthvault.app.domain

import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.MealCard
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Made-up card number, amounts and outlet. */
class MealCardTest {
    private val spend = "Rs. 90.00 spent from Pluxee  Meal Card wallet, card no.xx1234 on 3-12-2026 14:10:59 at Cafe Example . Avl bal Rs.4321.50. Not you call 18002106919"
    private val load = "Rs. 2200.00 credited to your Pluxee Meal Card wallet, card no.xx1234 on 01-12-2026. Avl bal Rs.6521.50"

    @Test fun reads_brand_card_and_balance() {
        assertEquals("Pluxee", MealCard.brand(spend))
        assertEquals("1234", MealCard.last4(spend))
        val b = BankSmsParser.parse(spend, "VM-PLUXEE")!!
        assertEquals(4321.50, b.balance, 0.0)
        assertEquals("1234", b.accountLast4)
        assertNull(MealCard.brand("Rs 500 debited from A/c XX1111 to Swiggy"))
    }

    @Test fun spend_is_food_load_is_income_and_balance_tracked() {
        val zone = ZoneOffset.UTC
        val at = LocalDate.of(2026, 12, 3).atTime(14, 11).toInstant(zone).toEpochMilli()
        val plan = SmsSyncPlanner.plan(
            listOf(SmsMessage("VM-PLUXEE", load, at - 86_400_000L * 2), SmsMessage("VM-PLUXEE", spend, at)),
            emptyList(), emptyList(), emptyMap(), emptySet(), zone, at + 60_000,
        )
        val out = plan.txns.single { it.txn.direction == TxnDirection.OUT }.txn
        assertEquals(TxnCategory.FOOD, out.category)
        assertEquals("Cafe Example", out.merchant)
        assertEquals("Pluxee", out.bank)
        assertEquals("1234", out.accountLast4)
        assertEquals(TxnCategory.OTHER_INCOME, plan.txns.single { it.txn.direction == TxnDirection.IN }.txn.category)
        val card = plan.assetUpserts.single()
        assertEquals("Pluxee Meal Card ••1234", card.name)
        assertEquals(AssetType.BANK_ACCOUNT, card.type)
        assertEquals(4321.50, card.currentValue!!, 0.0) // newest message wins
        assertEquals(0.0, card.interestRate!!, 0.0)
    }
}
