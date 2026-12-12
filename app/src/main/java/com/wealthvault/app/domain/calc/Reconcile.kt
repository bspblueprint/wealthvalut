package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.sms.BankBalanceSms
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** A balance seen in a bank SMS: account last-4 digits, time (epoch ms), balance. */
data class BalancePoint(val accountLast4: String, val at: Long, val balance: Double)

/**
 * Balance check for one account: how the balance moved between two bank SMS, against the transactions
 * recorded in between. A gap usually means payments without an SMS (banks may skip SMS for small UPI
 * payments), cash deposits, interest or charges.
 */
data class BalanceCheck(
    val accountLast4: String,
    val from: BalancePoint,
    val to: BalancePoint,
    /** Credits − debits recorded for this account in between. */
    val recordedNet: Double,
    val txnCount: Int,
) {
    val actualChange: Double get() = to.balance - from.balance
    /** Positive = more money arrived than recorded; negative = more went out than recorded. */
    val unexplained: Double get() = actualChange - recordedNet
    val matches: Boolean get() = abs(unexplained) < Reconcile.TOLERANCE
}

object Reconcile {
    const val TOLERANCE = 1.0
    const val WINDOW_DAYS = 30L

    /**
     * Checks [last4] over about the last [WINDOW_DAYS] days of balance SMS: from the oldest balance in that window
     * (or the one just before it) to the newest. Null with fewer than two balances.
     */
    fun check(last4: String, points: List<BalancePoint>, txns: List<Transaction>, zone: ZoneId): BalanceCheck? {
        val mine = points.filter { BankBalanceSms.sameAccount(it.accountLast4, last4) }.sortedBy { it.at }.distinctBy { it.at }
        if (mine.size < 2) return null
        val to = mine.last()
        val cutoff = to.at - WINDOW_DAYS * 86_400_000L
        val from = mine.lastOrNull { it.at <= cutoff } ?: mine.first()
        if (from.at >= to.at) return null
        // the balance SMS for a payment arrives with (or just after) it: count transactions in (from, to]
        val fromDay = date(from, zone)
        val toDay = date(to, zone)
        val between = txns.filter {
            if (!BankBalanceSms.sameAccount(it.accountLast4, last4)) return@filter false
            val at = it.fingerprint?.substringBefore('|')?.toLongOrNull()
            // SMS entries by their exact time; your own entries (no time) by date: after the first balance's day, up to the last's
            if (at != null) at > from.at && at <= to.at else it.date.isAfter(fromDay) && !it.date.isAfter(toDay)
        }
        val net = between.sumOf { if (it.direction == TxnDirection.IN) it.amount else -it.amount }
        return BalanceCheck(last4, from, to, net, between.size)
    }

    fun date(p: BalancePoint, zone: ZoneId): LocalDate = Instant.ofEpochMilli(p.at).atZone(zone).toLocalDate()
}
