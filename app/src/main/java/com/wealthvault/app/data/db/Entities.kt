package com.wealthvault.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.GoalCategory
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import com.wealthvault.app.domain.model.NetWorthSnapshot
import com.wealthvault.app.domain.model.PremiumFrequency
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.LocalDate

/*
 * Room entities double as the backup wire format (@Serializable), so a backup is a faithful
 * copy of the database. Dates are stored as epoch-day longs; enums by name.
 */

private val json = Json { ignoreUnknownKeys = true }
private val mapSer = MapSerializer(String.serializer(), String.serializer())

private fun LocalDate?.toDay(): Long? = this?.toEpochDay()
private fun Long?.toDate(): LocalDate? = this?.let(LocalDate::ofEpochDay)

@Serializable
@Entity(tableName = "assets", indices = [Index("type")])
data class AssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val name: String,
    val institution: String = "",
    val quantity: Double? = null,
    val avgCost: Double? = null,
    val currentPrice: Double? = null,
    val investedAmount: Double? = null,
    val currentValue: Double? = null,
    val currency: String = "INR",
    val fxRate: Double? = null,
    val interestRate: Double? = null,
    val startDate: Long? = null,
    val maturityDate: Long? = null,
    val notes: String = "",
    val extrasJson: String = "{}",
    val updatedAt: Long = 0,
) {
    fun toDomain(): Asset? {
        val t = runCatching { AssetType.valueOf(type) }.getOrNull() ?: return null
        return Asset(
            id, t, name, institution, quantity, avgCost, currentPrice, investedAmount, currentValue, currency, fxRate,
            interestRate, startDate.toDate(), maturityDate.toDate(), notes,
            runCatching { json.decodeFromString(mapSer, extrasJson) }.getOrDefault(emptyMap()), updatedAt,
        )
    }

    companion object {
        fun from(a: Asset) = AssetEntity(
            a.id, a.type.name, a.name, a.institution, a.quantity, a.avgCost, a.currentPrice, a.investedAmount, a.currentValue,
            a.currency, a.fxRate, a.interestRate, a.startDate.toDay(), a.maturityDate.toDay(), a.notes,
            json.encodeToString(mapSer, a.extras), a.updatedAt,
        )
    }
}

@Serializable
@Entity(tableName = "liabilities")
data class LiabilityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val name: String,
    val lender: String = "",
    val principal: Double,
    val interestRate: Double = 0.0,
    val tenureMonths: Int = 0,
    val startDate: Long? = null,
    val emi: Double? = null,
    val outstandingOverride: Double? = null,
    val emiDay: Int? = null,
    val creditLimit: Double? = null,
    val notes: String = "",
    val updatedAt: Long = 0,
    val emiStartDate: Long? = null,
    val calendarInterest: Boolean = false,
) {
    fun toDomain(): Liability = Liability(
        id, runCatching { LiabilityType.valueOf(type) }.getOrDefault(LiabilityType.OTHER), name, lender, principal, interestRate,
        tenureMonths, startDate.toDate(), emi, outstandingOverride, emiDay, creditLimit, notes, updatedAt, emiStartDate.toDate(),
        calendarInterest,
    )

    companion object {
        fun from(l: Liability) = LiabilityEntity(
            l.id, l.type.name, l.name, l.lender, l.principal, l.interestRate, l.tenureMonths, l.startDate.toDay(), l.emi,
            l.outstandingOverride, l.emiDay, l.creditLimit, l.notes, l.updatedAt, l.emiStartDate.toDay(), l.calendarInterest,
        )
    }
}

@Serializable
@Entity(tableName = "loan_events", indices = [Index("liabilityId")])
data class LoanEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val liabilityId: Long,
    val type: String,
    val date: Long,
    val value: Double,
    val adjust: String = LoanAdjust.REDUCE_TENURE.name,
    val note: String = "",
) {
    fun toDomain(): LoanEvent? {
        val t = runCatching { LoanEventType.valueOf(type) }.getOrNull() ?: return null
        return LoanEvent(id, liabilityId, t, LocalDate.ofEpochDay(date), value,
            runCatching { LoanAdjust.valueOf(adjust) }.getOrDefault(LoanAdjust.REDUCE_TENURE), note)
    }

    companion object {
        fun from(e: LoanEvent) = LoanEventEntity(e.id, e.liabilityId, e.type.name, e.date.toEpochDay(), e.value, e.adjust.name, e.note)
    }
}

@Serializable
@Entity(tableName = "insurance")
data class InsuranceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val insurer: String,
    val policyName: String = "",
    val sumAssured: Double,
    val premium: Double = 0.0,
    val frequency: String = PremiumFrequency.YEARLY.name,
    val startDate: Long? = null,
    val nextDueDate: Long? = null,
    val coverEndDate: Long? = null,
    val insured: String = "",
    val nominee: String = "",
    val cashValue: Double? = null,
    val notes: String = "",
    val updatedAt: Long = 0,
    val premiumEndDate: Long? = null,
) {
    fun toDomain() = InsurancePolicy(
        id, runCatching { InsuranceType.valueOf(type) }.getOrDefault(InsuranceType.OTHER), insurer, policyName, sumAssured, premium,
        runCatching { PremiumFrequency.valueOf(frequency) }.getOrDefault(PremiumFrequency.YEARLY),
        startDate.toDate(), nextDueDate.toDate(), coverEndDate.toDate(), insured, nominee, cashValue, notes, updatedAt,
        premiumEndDate.toDate(),
    )

    companion object {
        fun from(p: InsurancePolicy) = InsuranceEntity(
            p.id, p.type.name, p.insurer, p.policyName, p.sumAssured, p.premium, p.frequency.name, p.startDate.toDay(),
            p.nextDueDate.toDay(), p.coverEndDate.toDay(), p.insured, p.nominee, p.cashValue, p.notes, p.updatedAt,
            p.premiumEndDate.toDay(),
        )
    }
}

@Serializable
@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val targetAmount: Double,
    val targetDate: Long,
    val currentSaved: Double = 0.0,
    val monthlyContribution: Double = 0.0,
    val expectedReturn: Double = 12.0,
    val inflation: Double = 6.0,
    val notes: String = "",
    val updatedAt: Long = 0,
    /** Linked investments "assetId:share,…" (v16). */
    val links: String = "",
) {
    fun toDomain() = Goal(
        id, name, runCatching { GoalCategory.valueOf(category) }.getOrDefault(GoalCategory.OTHER), targetAmount,
        LocalDate.ofEpochDay(targetDate), currentSaved, monthlyContribution, expectedReturn, inflation, notes, updatedAt,
        links = com.wealthvault.app.domain.calc.GoalFunding.decode(links),
    )

    companion object {
        fun from(g: Goal) = GoalEntity(
            g.id, g.name, g.category.name, g.targetAmount, g.targetDate.toEpochDay(), g.currentSaved, g.monthlyContribution,
            g.expectedReturn, g.inflation, g.notes, g.updatedAt, com.wealthvault.app.domain.calc.GoalFunding.encode(g.links),
        )
    }
}

/** One row per day; the latest computation of the day wins. */
@Serializable
@Entity(tableName = "snapshots")
data class SnapshotEntity(
    @PrimaryKey val epochDay: Long,
    val totalAssets: Double,
    val totalLiabilities: Double,
) {
    fun toDomain() = NetWorthSnapshot(LocalDate.ofEpochDay(epochDay), totalAssets, totalLiabilities)
}

@Serializable
@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val amount: Double,
    val frequency: String,
    val anchorDate: Long,
    val keywords: String = "",
    val accountLast4: String? = null,
    val active: Boolean = true,
    val createdOn: Long,
    val notes: String = "",
    val updatedAt: Long = 0,
    val person: String = "Self",
    val reference: String? = null,
    val policyId: Long? = null,
    val cycleDays: Int? = null,
    val cycleMonths: Int? = null,
    val sharedBy: String? = null,
) {
    fun toDomain() = RecurringExpense(
        id = id, name = name,
        category = runCatching { ExpenseCategory.valueOf(category) }.getOrDefault(ExpenseCategory.OTHER),
        amount = amount,
        frequency = runCatching { ExpenseFrequency.valueOf(frequency) }.getOrDefault(ExpenseFrequency.MONTHLY),
        anchorDate = LocalDate.ofEpochDay(anchorDate), keywords = parseKeywords(keywords), accountLast4 = accountLast4,
        person = person, reference = reference,
        active = active, createdOn = LocalDate.ofEpochDay(createdOn), notes = notes, updatedAt = updatedAt,
        policyId = policyId, cycleDays = cycleDays, cycleMonths = cycleMonths, sharedBy = sharedBy,
    )

    companion object {
        fun from(e: RecurringExpense) = ExpenseEntity(
            e.id, e.name, e.category.name, e.amount, e.frequency.name, e.anchorDate.toEpochDay(), e.keywords.joinToString(", "),
            e.accountLast4, e.active, e.createdOn.toEpochDay(), e.notes, e.updatedAt, e.person, e.reference, e.policyId,
            e.cycleDays, e.cycleMonths, e.sharedBy,
        )
    }
}

/** One payment per expense per due date (unique index), so rescanning SMS never double-counts. */
@Serializable
@Entity(tableName = "expense_payments", indices = [Index(value = ["expenseId", "dueDate"], unique = true)])
data class ExpensePaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expenseId: Long,
    val dueDate: Long,
    val paidOn: Long,
    val amount: Double,
    val source: String,
    val note: String = "",
) {
    fun toDomain() = ExpensePayment(id, expenseId, LocalDate.ofEpochDay(dueDate), LocalDate.ofEpochDay(paidOn), amount, source, note)

    companion object {
        fun from(p: ExpensePayment) = ExpensePaymentEntity(p.id, p.expenseId, p.dueDate.toEpochDay(), p.paidOn.toEpochDay(), p.amount, p.source, p.note)
    }
}

/** Income / spending ledger. [fingerprint] is unique, so the same SMS is never imported twice. */
@Serializable
@Entity(tableName = "transactions", indices = [Index(value = ["fingerprint"], unique = true), Index(value = ["date"])])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val amount: Double,
    val direction: String,
    val category: String,
    val merchant: String = "",
    val accountLast4: String? = null,
    val bank: String? = null,
    val source: String = Transaction.SOURCE_MANUAL,
    val note: String = "",
    val fingerprint: String? = null,
    val createdAt: Long = 0,
    /** Mode, reference, balance after, time, sender (v17). */
    val details: String = "",
) {
    fun toDomain(): Transaction {
        val c = com.wealthvault.app.domain.model.Cat.parse(category) ?: com.wealthvault.app.domain.model.Cat(TxnCategory.OTHER)
        return Transaction(
            id = id, date = LocalDate.ofEpochDay(date), amount = amount,
            direction = runCatching { TxnDirection.valueOf(direction) }.getOrDefault(TxnDirection.OUT),
            category = c.base, custom = c.custom,
            merchant = merchant, accountLast4 = accountLast4, bank = bank, source = source, note = note,
            fingerprint = fingerprint, createdAt = createdAt, details = details,
        )
    }

    companion object {
        fun from(t: Transaction) = TransactionEntity(
            t.id, t.date.toEpochDay(), t.amount, t.direction.name, t.cat.key, t.merchant, t.accountLast4, t.bank,
            t.source, t.note, t.fingerprint, t.createdAt, t.details,
        )
    }
}

/** "Always put this payee in that category" — learnt when the user re-categorises a transaction. */
@Serializable
@Entity(tableName = "txn_rules")
data class TxnRuleEntity(
    @PrimaryKey val merchantKey: String,
    val category: String,
)


/** Money sent abroad under LRS. Amounts in rupees; [foreignAmount] in [currency]. */
@Serializable
@Entity(tableName = "remittances", indices = [Index("date")])
data class RemittanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val amountInr: Double,
    val foreignAmount: Double? = null,
    val currency: String = "USD",
    val purpose: String = "INVESTMENT",
    val via: String = "",
    val tcs: Double = 0.0,
    val fees: Double = 0.0,
    val notes: String = "",
) {
    fun toDomain() = com.wealthvault.app.domain.calc.Remittance(
        id, LocalDate.ofEpochDay(date), amountInr, foreignAmount, currency,
        runCatching { com.wealthvault.app.domain.calc.RemitPurpose.valueOf(purpose) }.getOrDefault(com.wealthvault.app.domain.calc.RemitPurpose.OTHER),
        via, tcs, fees, notes,
    )

    companion object {
        fun from(r: com.wealthvault.app.domain.calc.Remittance) = RemittanceEntity(
            r.id, r.date.toEpochDay(), r.amountInr, r.foreignAmount, r.currency.uppercase(), r.purpose.name, r.via, r.tcs, r.fees, r.notes,
        )
    }
}

/** A balance seen in a bank SMS at [at] (epoch ms). */
@Entity(tableName = "balance_points", indices = [Index(value = ["accountLast4", "at"], unique = true)])
data class BalancePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountLast4: String,
    val at: Long,
    val balance: Double,
) {
    fun toDomain() = com.wealthvault.app.domain.calc.BalancePoint(accountLast4, at, balance)

    companion object {
        fun from(p: com.wealthvault.app.domain.calc.BalancePoint) = BalancePointEntity(accountLast4 = p.accountLast4, at = p.at, balance = p.balance)
    }
}
