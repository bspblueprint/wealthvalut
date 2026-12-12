package com.wealthvault.app.domain.sms

import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.TxnDirection
import java.time.LocalDate

/**
 * "Check an SMS" (Settings › SMS): what the app understands from one pasted message, and which bill or
 * account it would change. Nothing is saved.
 */
object SmsExplain {
    fun explain(body: String, sender: String?, today: LocalDate, bills: List<RecurringExpense>): List<String> {
        val text = body.trim()
        if (text.isEmpty()) return listOf("Paste an SMS to check.")
        if (!SmsPrefilter.relevant(text)) return listOf("Skipped: no amount, balance or validity words, so no reader looks at it.")
        val out = ArrayList<String>()
        TxnSmsParser.parse(text, sender, today)?.let { t ->
            out += "Transaction: " + (if (t.direction == TxnDirection.IN) "+" else "−") + Money.inr(t.amount) +
                (t.merchant?.let { " · $it" } ?: "") + (t.accountLast4?.let { " · a/c ••$it" } ?: "")
        }
        BankSmsParser.parse(text, sender)?.let { b ->
            out += "Balance: ${Money.inr(b.balance)}" + (b.accountLast4?.let { " for ••$it" } ?: "") + (b.bank?.let { " ($it)" } ?: "")
        }
        BillPaySmsParser.parse(text)?.let { p -> out += "Bill paid: ${p.short} ${Money.inr(p.amount)}" + (p.refLast4?.let { " · ref ••$it" } ?: "") }
        EpfoSmsParser.parse(text)?.let { out += "EPF passbook update" }
        NpsSmsParser.parse(text)?.let { out += "NPS balance update" }
        PlanExpirySmsParser.parse(text, sender, today)?.let { x ->
            out += "Plan: ${x.operator}" + (if (x.dth) " DTH" else if (x.broadband) " broadband" else " mobile") +
                (x.numberLast4?.let { " ••$it" } ?: "") + " · valid till ${Dates.dayMonth(x.date)} ${x.date.year}" +
                (x.amount?.let { " · ${Money.inr(it)}" } ?: "") + (x.validityDays?.let { " · $it days" } ?: "") +
                if (x.recharge) " · recharge done" else " · reminder"
            val bill = PlanExpirySmsParser.billFor(x, bills)
            out += when {
                bill != null -> PlanExpirySmsParser.apply(bill, x, today)?.let { u ->
                    "Updates “${bill.name}”" + (if (!bill.person.equals("Self", true)) " (${bill.person})" else "") +
                        ": next due ${Dates.dayMonth(u.anchorDate)} ${u.anchorDate.year}, ${Money.inr(u.amount)}, every ${u.stepDays} days"
                } ?: "“${bill.name}” is already up to date"
                PlanExpirySmsParser.newBill(x, today) != null -> "No bill of yours matches: adds “${PlanExpirySmsParser.newBill(x, today)!!.name}”"
                else -> "No bill of yours matches. Add a ${x.operator.lowercase()} bill in Money › Bills (set the number's last 4 digits)."
            }
        }
        if (out.isEmpty()) out += "Not recognised. Send me this SMS (with numbers changed) to add a reader for it."
        return out
    }
}
