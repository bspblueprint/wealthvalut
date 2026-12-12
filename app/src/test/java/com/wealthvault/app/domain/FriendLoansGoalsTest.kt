package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.FriendLoans
import com.wealthvault.app.domain.calc.GoalCalc
import com.wealthvault.app.domain.calc.GoalFunding
import com.wealthvault.app.domain.calc.Insights
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.GoalLink
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Made-up friends, payees and amounts. */
class FriendLoansGoalsTest {
    private val today = LocalDate.of(2026, 12, 10)
    private var id = 0L
    private fun t(d: Int, amt: Double, cat: TxnCategory, who: String) = Transaction(
        id = ++id, date = LocalDate.of(2026, 11, d), amount = amt,
        direction = if (cat == TxnCategory.FRIEND_BORROW) TxnDirection.IN else TxnDirection.OUT, category = cat, merchant = who,
    )

    @Test fun utility_bills_get_their_own_categories() {
        fun c(m: String) = TxnCategorizer.categorize(TxnDirection.OUT, "UPI payment to $m", m)
        assertEquals(TxnCategory.ELECTRICITY, c("TNPDCL"))
        assertEquals(TxnCategory.ELECTRICITY, c("BESCOM BILL"))
        assertEquals(TxnCategory.BROADBAND, c("ACT Fibernet"))
        assertEquals(TxnCategory.BROADBAND, c("Airtel Xstream Fiber"))
        assertEquals(TxnCategory.MOBILE_RECHARGE, c("Airtel Prepaid"))
        assertEquals(TxnCategory.MOBILE_RECHARGE, c("Jio Recharge"))
        assertEquals(TxnCategory.GAS_BILL, c("Indane Gas"))
        assertEquals(TxnCategory.GROCERIES, c("JioMart"))
        assertEquals(TxnCategory.TRANSPORT, c("FASTag recharge"))
        assertEquals(TxnCategory.SUBSCRIPTIONS, c("Airtel DTH"))
    }

    @Test fun borrowed_and_repaid_are_not_income_or_spending() {
        val list = listOf(t(1, 50_000.0, TxnCategory.FRIEND_BORROW, "ARUN KUMAR"), t(5, 20_000.0, TxnCategory.FRIEND_REPAY, "KUMAR A"))
        val tot = Insights.aggregate(list, 1)
        assertEquals(0.0, tot.income, 0.0)
        assertEquals(0.0, tot.spend, 0.0)
        assertEquals(0.0, tot.transferred, 0.0)
    }

    @Test fun friend_loan_follows_the_transactions() {
        val borrow = t(1, 50_000.0, TxnCategory.FRIEND_BORROW, "ARUN KUMAR@okaxis")
        var plan = FriendLoans.plan(listOf(borrow), emptyList(), 1L)
        val created = plan.upserts.single()
        assertEquals(LiabilityType.HAND_LOAN, created.type)
        assertEquals("Loan from Arun Kumar", created.name)
        assertEquals(0.0, created.interestRate, 0.0)
        assertEquals(50_000.0, created.outstandingOverride!!, 0.0)

        // repaid in part, to the same friend written differently
        val saved = created.copy(id = 9)
        val part = t(5, 20_000.0, TxnCategory.FRIEND_REPAY, "UPI/DR/123456/KUMAR A")
        plan = FriendLoans.plan(listOf(borrow, part), listOf(saved), 2L)
        assertEquals(30_000.0, plan.upserts.single().outstandingOverride!!, 0.0)
        assertTrue(FriendLoans.plan(listOf(borrow, part), listOf(plan.upserts.single()), 3L).isEmpty) // nothing more to do

        // fully repaid: the liability goes
        val rest = t(9, 30_000.0, TxnCategory.FRIEND_REPAY, "Arun")
        assertEquals(listOf(9L), FriendLoans.plan(listOf(borrow, part, rest), listOf(saved), 4L).deleteIds)
        // the borrowed entry recategorised: the liability goes too
        assertEquals(listOf(9L), FriendLoans.plan(listOf(borrow.copy(category = TxnCategory.OTHER_INCOME)), listOf(saved), 5L).deleteIds)
    }

    @Test fun two_friends_are_kept_apart() {
        val txns = listOf(
            t(1, 10_000.0, TxnCategory.FRIEND_BORROW, "RAVI S"), t(2, 25_000.0, TxnCategory.FRIEND_BORROW, "MEENA K"),
            t(3, 10_000.0, TxnCategory.FRIEND_REPAY, "Ravi"),
        )
        val debts = FriendLoans.debts(txns).associateBy { it.name }
        assertEquals(0.0, debts["Ravi"]!!.outstanding, 0.0)
        assertEquals(25_000.0, debts["Meena"]!!.outstanding, 0.0)
        val plan = FriendLoans.plan(txns, emptyList(), 1L)
        assertEquals(listOf("Loan from Meena"), plan.upserts.map { it.name })
    }

    private fun valued(a: Asset, v: Double) = ValuedAsset(a, AssetValuation(v, v))

    @Test fun goal_with_a_sip_and_half_an_fd() {
        val sip = Asset(id = 1, type = AssetType.MUTUAL_FUND, name = "Index fund", extras = mapOf(X.SIP_AMOUNT to "10000"))
        val fd = Asset(id = 2, type = AssetType.FIXED_DEPOSIT, name = "Bank FD", interestRate = 7.0, maturityDate = LocalDate.of(2028, 1, 1))
        val assets = listOf(valued(sip, 200_000.0), valued(fd, 400_000.0))
        val goal = Goal(
            id = 5, name = "Car", targetAmount = 1_000_000.0, targetDate = today.plusYears(5), expectedReturn = 12.0, inflation = 6.0,
            links = listOf(GoalLink(1), GoalLink(2, 50.0)),
        )
        val st = GoalCalc.status(goal, today, assets)
        assertEquals(2, st.sources.size)
        assertEquals(400_000.0, st.linkedNow, 0.01)        // 2L fund + half of the 4L FD
        assertEquals(10_000.0, st.linkedMonthly, 0.01)
        val fdSource = st.sources.single { it.kind == "FD" }
        assertEquals(7.0, fdSource.rate, 0.0)               // FD grows at its own rate
        assertTrue(fdSource.note!!.contains("renew"))
        assertTrue(st.onTrack)
        assertTrue(st.reachDate!!.isBefore(goal.targetDate))

        // without the links it isn't on track, and says what would close the gap
        val bare = GoalCalc.status(goal.copy(links = emptyList()), today, assets)
        assertFalse(bare.onTrack)
        assertTrue(bare.extraSip > 0 && bare.lumpSumToday > 0 && bare.lumpSumToday < bare.shortfall)

        assertEquals("1:100,2:50", GoalFunding.encode(goal.links))
        assertEquals(goal.links, GoalFunding.decode("1:100,2:50,bad"))
        assertEquals(mapOf(2L to 150.0), GoalFunding.overAllocated(listOf(goal, goal.copy(id = 6, links = listOf(GoalLink(2, 100.0))))))
        assertNull(GoalFunding.overAllocated(listOf(goal))[1L])
    }
}
