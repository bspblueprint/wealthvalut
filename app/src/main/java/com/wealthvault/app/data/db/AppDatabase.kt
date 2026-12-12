package com.wealthvault.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets")
    suspend fun getAll(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE id = :id")
    fun observe(id: Long): Flow<AssetEntity?>

    @Query("SELECT * FROM assets WHERE id = :id")
    suspend fun get(id: Long): AssetEntity?

    @Upsert suspend fun upsert(entity: AssetEntity): Long
    @Upsert suspend fun upsertAll(entities: List<AssetEntity>)

    @Query("DELETE FROM assets WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM assets") suspend fun clear()
}

@Dao
interface LiabilityDao {
    @Query("SELECT * FROM liabilities ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<LiabilityEntity>>

    @Query("SELECT * FROM liabilities")
    suspend fun getAll(): List<LiabilityEntity>

    @Query("SELECT * FROM liabilities WHERE id = :id")
    fun observe(id: Long): Flow<LiabilityEntity?>

    @Query("SELECT * FROM liabilities WHERE id = :id")
    suspend fun get(id: Long): LiabilityEntity?

    @Upsert suspend fun upsert(entity: LiabilityEntity): Long
    @Upsert suspend fun upsertAll(entities: List<LiabilityEntity>)

    @Query("DELETE FROM liabilities WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM liabilities") suspend fun clear()
}

@Dao
interface InsuranceDao {
    @Query("SELECT * FROM insurance ORDER BY sumAssured DESC")
    fun observeAll(): Flow<List<InsuranceEntity>>

    @Query("SELECT * FROM insurance")
    suspend fun getAll(): List<InsuranceEntity>

    @Query("SELECT * FROM insurance WHERE id = :id")
    suspend fun get(id: Long): InsuranceEntity?

    @Upsert suspend fun upsert(entity: InsuranceEntity): Long
    @Upsert suspend fun upsertAll(entities: List<InsuranceEntity>)

    @Query("DELETE FROM insurance WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM insurance") suspend fun clear()
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY targetDate ASC")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun getAll(): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun get(id: Long): GoalEntity?

    @Upsert suspend fun upsert(entity: GoalEntity): Long
    @Upsert suspend fun upsertAll(entities: List<GoalEntity>)

    @Query("DELETE FROM goals WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM goals") suspend fun clear()
}

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM snapshots WHERE epochDay >= :fromDay ORDER BY epochDay ASC")
    fun observeSince(fromDay: Long): Flow<List<SnapshotEntity>>

    @Query("SELECT * FROM snapshots ORDER BY epochDay ASC")
    suspend fun getAll(): List<SnapshotEntity>

    @Upsert suspend fun upsert(entity: SnapshotEntity)
    @Upsert suspend fun upsertAll(entities: List<SnapshotEntity>)

    @Query("DELETE FROM snapshots") suspend fun clear()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses")
    suspend fun getAll(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun get(id: Long): ExpenseEntity?

    @Upsert suspend fun upsert(entity: ExpenseEntity): Long
    @Upsert suspend fun upsertAll(entities: List<ExpenseEntity>)

    @Query("DELETE FROM expenses WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM expenses") suspend fun clear()

    @Query("SELECT * FROM expense_payments ORDER BY paidOn DESC")
    fun observePayments(): Flow<List<ExpensePaymentEntity>>

    @Query("SELECT * FROM expense_payments")
    suspend fun getPayments(): List<ExpensePaymentEntity>

    /** Ignores a second payment for the same expense + due date. Returns -1 when ignored. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPayment(entity: ExpensePaymentEntity): Long

    @Upsert suspend fun upsertPayments(entities: List<ExpensePaymentEntity>)
    @Query("DELETE FROM expense_payments WHERE id = :id") suspend fun deletePayment(id: Long)
    @Query("DELETE FROM expense_payments WHERE expenseId = :expenseId") suspend fun deletePaymentsFor(expenseId: Long)
    @Query("DELETE FROM expense_payments") suspend fun clearPayments()
}

@Dao
interface LoanEventDao {
    @Query("SELECT * FROM loan_events ORDER BY date ASC")
    fun observeAll(): Flow<List<LoanEventEntity>>

    @Query("SELECT * FROM loan_events WHERE liabilityId = :liabilityId ORDER BY date ASC")
    fun observeFor(liabilityId: Long): Flow<List<LoanEventEntity>>

    @Query("SELECT * FROM loan_events")
    suspend fun getAll(): List<LoanEventEntity>

    @Upsert suspend fun upsert(entity: LoanEventEntity): Long
    @Upsert suspend fun upsertAll(entities: List<LoanEventEntity>)
    @Query("DELETE FROM loan_events WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM loan_events WHERE liabilityId = :liabilityId") suspend fun deleteFor(liabilityId: Long)
    @Query("DELETE FROM loan_events") suspend fun clear()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions")
    suspend fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE date >= :fromDay")
    suspend fun since(fromDay: Long): List<TransactionEntity>

    /** -1 when the fingerprint already exists (already imported). */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(entity: TransactionEntity): Long
    @Upsert suspend fun upsert(entity: TransactionEntity): Long
    @Upsert suspend fun upsertAll(entities: List<TransactionEntity>)

    @Query("UPDATE transactions SET category = :category WHERE id IN (:ids)") suspend fun setCategory(ids: List<Long>, category: String)

    @Query("DELETE FROM transactions WHERE id = :id") suspend fun delete(id: Long)
    /** Removes entries from [source] dated before [beforeDay] (epoch day), except those in [keepCategories]. */
    @Query("DELETE FROM transactions WHERE source = :source AND date < :beforeDay AND category NOT IN (:keepCategories)")
    suspend fun deleteSourceBefore(source: String, beforeDay: Long, keepCategories: List<String>): Int
    @Query("DELETE FROM transactions") suspend fun clear()

    @Query("SELECT * FROM txn_rules") suspend fun rules(): List<TxnRuleEntity>
    @Upsert suspend fun upsertRule(rule: TxnRuleEntity)
    @Upsert suspend fun upsertRules(rules: List<TxnRuleEntity>)
    @Query("DELETE FROM txn_rules") suspend fun clearRules()
}

@Dao
interface RemittanceDao {
    @Query("SELECT * FROM remittances ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<RemittanceEntity>>

    @Query("SELECT * FROM remittances")
    suspend fun getAll(): List<RemittanceEntity>

    @Upsert suspend fun upsert(entity: RemittanceEntity): Long
    @Upsert suspend fun upsertAll(list: List<RemittanceEntity>)

    @Query("DELETE FROM remittances WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM remittances")
    suspend fun clear()
}

/** Balances seen in bank SMS over time, for the balance check. Only last-4 digits, time and amount. */
@Dao
interface BalancePointDao {
    @Query("SELECT * FROM balance_points WHERE at >= :since ORDER BY at")
    fun observeSince(since: Long): Flow<List<BalancePointEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<BalancePointEntity>)

    @Query("DELETE FROM balance_points WHERE at < :before") suspend fun prune(before: Long)
    @Query("DELETE FROM balance_points") suspend fun clear()
}

@Database(
    entities = [
        AssetEntity::class, LiabilityEntity::class, InsuranceEntity::class, GoalEntity::class, SnapshotEntity::class,
        ExpenseEntity::class, ExpensePaymentEntity::class, LoanEventEntity::class, TransactionEntity::class, TxnRuleEntity::class,
        RemittanceEntity::class, BalancePointEntity::class,
    ],
    version = 17,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun liabilityDao(): LiabilityDao
    abstract fun insuranceDao(): InsuranceDao
    abstract fun goalDao(): GoalDao
    abstract fun snapshotDao(): SnapshotDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun loanEventDao(): LoanEventDao
    abstract fun transactionDao(): TransactionDao
    abstract fun remittanceDao(): RemittanceDao
    abstract fun balancePointDao(): BalancePointDao

    companion object {
        const val NAME = "wealthvault.db"

        /** v2 adds recurring expenses. Existing data is untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, `amount` REAL NOT NULL, `frequency` TEXT NOT NULL, `anchorDate` INTEGER NOT NULL, " +
                        "`keywords` TEXT NOT NULL, `accountLast4` TEXT, `active` INTEGER NOT NULL, `createdOn` INTEGER NOT NULL, " +
                        "`notes` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expense_payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`expenseId` INTEGER NOT NULL, `dueDate` INTEGER NOT NULL, `paidOn` INTEGER NOT NULL, `amount` REAL NOT NULL, " +
                        "`source` TEXT NOT NULL, `note` TEXT NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_expense_payments_expenseId_dueDate` ON `expense_payments` (`expenseId`, `dueDate`)",
                )
            }
        }

        /** v3: whose bill + reference on expenses, pre-EMI start on loans, and dated loan events. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `person` TEXT NOT NULL DEFAULT 'Self'")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `reference` TEXT")
                db.execSQL("ALTER TABLE `liabilities` ADD COLUMN `emiStartDate` INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `loan_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `liabilityId` INTEGER NOT NULL, " +
                        "`type` TEXT NOT NULL, `date` INTEGER NOT NULL, `value` REAL NOT NULL, `adjust` TEXT NOT NULL, `note` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_events_liabilityId` ON `loan_events` (`liabilityId`)")
            }
        }
        /** v4: income / spending ledger and payee → category rules. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, " +
                        "`amount` REAL NOT NULL, `direction` TEXT NOT NULL, `category` TEXT NOT NULL, `merchant` TEXT NOT NULL, " +
                        "`accountLast4` TEXT, `bank` TEXT, `source` TEXT NOT NULL, `note` TEXT NOT NULL, `fingerprint` TEXT, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_fingerprint` ON `transactions` (`fingerprint`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_date` ON `transactions` (`date`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `txn_rules` (`merchantKey` TEXT NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`merchantKey`))")
            }
        }

        /** v5: bank-style (calendar-month) interest cycle for loans. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE liabilities ADD COLUMN calendarInterest INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v6: stock watchlist. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `watchlist` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `symbol` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `targetPrice` REAL, `note` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, " +
                        "`addedPrice` REAL, `lastPrice` REAL, `change` REAL, `pChange` REAL, `prevClose` REAL, `dayHigh` REAL, `dayLow` REAL, " +
                        "`yearHigh` REAL, `yearLow` REAL, `quoteAt` INTEGER, `quoteTime` TEXT)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_watchlist_symbol` ON `watchlist` (`symbol`)")
            }
        }

        /** v7: watchlist groups (tabs) and BSE listings. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watchlist ADD COLUMN grp TEXT NOT NULL DEFAULT 'Watchlist'")
                db.execSQL("ALTER TABLE watchlist ADD COLUMN exchange TEXT NOT NULL DEFAULT 'NSE'")
                db.execSQL("DROP INDEX IF EXISTS `index_watchlist_symbol`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_watchlist_grp_exchange_symbol` ON `watchlist` (`grp`, `exchange`, `symbol`)")
            }
        }

        /** v8: today's open on watchlist rows (change from open). */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watchlist ADD COLUMN dayOpen REAL")
            }
        }

        /** v13: the watchlist was removed. */
        /** v15: bills shared by a family member. */
        /** v17: transaction details (mode, reference, balance after, time, sender). */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN details TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v16: investments linked to a goal. */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE goals ADD COLUMN links TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN sharedBy TEXT")
            }
        }

        /** v14: balances seen in bank SMS, for the per-account balance check. */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `balance_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`accountLast4` TEXT NOT NULL, `at` INTEGER NOT NULL, `balance` REAL NOT NULL)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_balance_points_accountLast4_at` ON `balance_points` (`accountLast4`, `at`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `watchlist`")
            }
        }

        /** v12: bills with a custom cycle (prepaid packs in days, ACT's 7-month plan…). */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN cycleDays INTEGER")
                db.execSQL("ALTER TABLE expenses ADD COLUMN cycleMonths INTEGER")
            }
        }

        /** v11: money sent abroad under LRS. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `remittances` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, " +
                        "`amountInr` REAL NOT NULL, `foreignAmount` REAL, `currency` TEXT NOT NULL, `purpose` TEXT NOT NULL, `via` TEXT NOT NULL, " +
                        "`tcs` REAL NOT NULL, `fees` REAL NOT NULL, `notes` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_remittances_date` ON `remittances` (`date`)")
            }
        }

        /** v10: a regular bill can be an insurance policy's premium. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN policyId INTEGER")
            }
        }

        /** v9: insurance premium-paying term end (last premium). */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE insurance ADD COLUMN premiumEndDate INTEGER")
            }
        }
    }
}
