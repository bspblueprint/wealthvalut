package com.wealthvault.app.domain.sms

import com.wealthvault.app.domain.model.TxnDirection
import java.time.LocalDate

/**
 * Employer meal cards (Pluxee — formerly Sodexo — Zaggle, Edenred …): "Rs. 90.00 spent from Pluxee Meal Card
 * wallet, card no.xx1234 … at <outlet>. Avl bal Rs.4321.50". Spends are food, not wallet top-ups;
 * money loaded onto the card is part of your pay; the balance is tracked like an account.
 */
object MealCard {
    private val CARD = Regex("""meal\s*(?:card|wallet|voucher)|food\s*(?:card|wallet)""", RegexOption.IGNORE_CASE)
    private val BRAND = Regex("""\b(Pluxee|Sodexo|Zaggle|Zeta|Edenred|Ticket\s+Restaurant)\b""", RegexOption.IGNORE_CASE)
    private val LAST4 = Regex("""card\s*(?:no\.?|number|ending(?:\s+with)?)?\s*[:.]?\s*[Xx*]+(\d{3,4})""", RegexOption.IGNORE_CASE)
    private val BAL = Regex("""(?:avl|avbl|available|avail)\.?\s*bal(?:ance)?\s*(?:is|:|-)?\s*(?:INR|Rs\.?|₹)\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    /** "Pluxee" if this SMS is about a meal card, else null. */
    fun brand(body: String): String? {
        if (!CARD.containsMatchIn(body)) return null
        val b = BRAND.find(body)?.value ?: return "Meal card"
        return b.split(Regex("\\s+")).joinToString(" ") { w -> w.lowercase().replaceFirstChar(Char::uppercase) }
    }

    fun last4(body: String): String? = LAST4.find(body)?.groupValues?.get(1)

    fun balance(body: String): BankBalanceSms? {
        val brand = brand(body) ?: return null
        val bal = BAL.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull() ?: return null
        return BankBalanceSms(brand, last4(body), bal, label = "$brand Meal Card")
    }

    private val AMOUNT = Regex("""(?:INR|Rs\.?|₹)\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val OUT = Regex("""\b(?:spent|debited|paid|used|deducted|purchase)\b""", RegexOption.IGNORE_CASE)
    private val IN = Regex("""\b(?:credited|loaded|added|received|refund(?:ed)?|reversed|reversal)\b""", RegexOption.IGNORE_CASE)
    private val AT = Regex("""\bat\s+(.+?)\s*(?:\.\s|\.$|\bon\s+\d|\bavl|\bavail|,|$)""", RegexOption.IGNORE_CASE)

    /** A spend from, or a load / refund to, the meal card. */
    fun txn(body: String, date: LocalDate): TxnSms? {
        val brand = brand(body) ?: return null
        val amount = AMOUNT.findAll(body).firstOrNull { m ->
            !Regex("""(?:bal|balance)\s*(?:is|:|-)?\s*$""", RegexOption.IGNORE_CASE).containsMatchIn(body.substring(maxOf(0, m.range.first - 14), m.range.first))
        }?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val o = OUT.find(body)?.range?.first ?: Int.MAX_VALUE
        val i = IN.find(body)?.range?.first ?: Int.MAX_VALUE
        if (o == Int.MAX_VALUE && i == Int.MAX_VALUE) return null
        val dir = if (o < i) TxnDirection.OUT else TxnDirection.IN
        val merchant = if (dir == TxnDirection.OUT) AT.find(body)?.groupValues?.get(1)?.trim()?.trimEnd('.')?.take(40)?.ifBlank { null } else "$brand meal card"
        return TxnSms(dir, amount, merchant, last4(body), brand, date, body)
    }
}
