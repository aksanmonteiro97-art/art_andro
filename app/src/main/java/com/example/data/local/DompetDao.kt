package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DompetDao {
    @Query("SELECT * FROM settings WHERE id = :id LIMIT 1")
    fun observeSettings(id: String = LOCAL_SETTINGS_ID): Flow<SettingsEntity?>

    @Query("SELECT * FROM accounts ORDER BY name COLLATE NOCASE ASC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM transactions ORDER BY date DESC, createdAtIso DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM recurring ORDER BY nextDate ASC, id ASC")
    fun observeRecurring(): Flow<List<RecurringEntity>>

    @Query("SELECT * FROM settings WHERE id = :id LIMIT 1")
    suspend fun getSettings(id: String = LOCAL_SETTINGS_ID): SettingsEntity?

    @Query("SELECT id FROM categories")
    suspend fun getCategoryIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: SettingsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(accounts: List<AccountEntity>)

    @Query("UPDATE accounts SET archived = :archived, archivedAt = :archivedAt WHERE id = :accountId")
    suspend fun updateAccountArchived(accountId: String, archived: Boolean, archivedAt: String?)

    @Query("UPDATE accounts SET lastAdminMonth = :month WHERE id = :accountId")
    suspend fun updateAccountLastAdminMonth(accountId: String, month: String)

    @Query("UPDATE accounts SET lastInterestMonth = :month WHERE id = :accountId")
    suspend fun updateAccountLastInterestMonth(accountId: String, month: String)

    @Query("UPDATE accounts SET lastInterestDate = :date WHERE id = :accountId")
    suspend fun updateAccountLastInterestDate(accountId: String, date: String)

    @Query("UPDATE accounts SET lastInterestDate = :date, accruedInterest = :accrued WHERE id = :accountId")
    suspend fun updateAccountInterestAccrual(accountId: String, date: String, accrued: Long)

    @Query("UPDATE accounts SET lastInterestDate = :date, accruedInterest = :accrued, lastInterestMonth = :month WHERE id = :accountId")
    suspend fun updateAccountInterestPayout(accountId: String, date: String, accrued: Long, month: String)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteAccountById(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :categoryId AND systemCategory = 0")
    suspend fun deleteCategoryById(categoryId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(txs: List<TransactionEntity>)

    @Query("DELETE FROM transactions WHERE id = :txId")
    suspend fun deleteTransactionById(txId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurring(rule: RecurringEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurringList(rules: List<RecurringEntity>)

    @Query("UPDATE recurring SET nextDate = :nextDate, lastProcessed = :lastProcessed WHERE id = :ruleId")
    suspend fun updateRecurringDates(ruleId: String, nextDate: String, lastProcessed: String)

    @Query("UPDATE recurring SET nextDate = :nextDate, lastProcessed = :lastProcessed, completedCount = :completedCount, active = :active WHERE id = :ruleId")
    suspend fun updateRecurringInstallment(
        ruleId: String,
        nextDate: String,
        lastProcessed: String,
        completedCount: Long,
        active: Boolean,
    )

    @Query("DELETE FROM recurring WHERE id = :ruleId")
    suspend fun deleteRecurringById(ruleId: String)

    @Query("DELETE FROM recurring")
    suspend fun clearRecurring()

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM accounts")
    suspend fun clearAccounts()

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Transaction
    suspend fun commitRecurringStepAtomic(
        ruleId: String,
        nextDate: String,
        lastProcessed: String,
        txToCreate: TransactionEntity?,
        newCompletedCount: Long?,
        newActive: Boolean?,
    ) {
        if (txToCreate != null) {
            upsertTransaction(txToCreate)
        }
        if (newCompletedCount != null && newActive != null) {
            updateRecurringInstallment(ruleId, nextDate, lastProcessed, newCompletedCount, newActive)
        } else {
            updateRecurringDates(ruleId, nextDate, lastProcessed)
        }
    }

    @Transaction
    suspend fun commitBankPeriodStepAtomic(
        accountId: String,
        periodField: String,
        periodValue: String,
        txToCreate: TransactionEntity?,
    ) {
        if (txToCreate != null) {
            upsertTransaction(txToCreate)
        }
        when (periodField) {
            "lastAdminMonth" -> updateAccountLastAdminMonth(accountId, periodValue)
            "lastInterestMonth" -> updateAccountLastInterestMonth(accountId, periodValue)
            "lastInterestDate" -> updateAccountLastInterestDate(accountId, periodValue)
            else -> throw IllegalArgumentException("Field periode tidak valid")
        }
    }

    @Transaction
    suspend fun commitInterestAccrualStepAtomic(
        accountId: String,
        lastInterestDate: String,
        accruedInterest: Long,
        lastInterestMonth: String?,
        txToCreate: TransactionEntity?,
    ) {
        if (txToCreate != null) {
            upsertTransaction(txToCreate)
        }
        if (lastInterestMonth != null) {
            updateAccountInterestPayout(accountId, lastInterestDate, accruedInterest, lastInterestMonth)
        } else {
            updateAccountInterestAccrual(accountId, lastInterestDate, accruedInterest)
        }
    }

    @Transaction
    suspend fun replaceAllAtomic(
        settings: SettingsEntity,
        categories: List<CategoryEntity>,
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        recurring: List<RecurringEntity>,
    ) {
        clearRecurring()
        clearTransactions()
        clearAccounts()
        clearCategories()
        upsertSettings(settings)
        upsertCategories(categories)
        upsertAccounts(accounts)
        upsertTransactions(transactions)
        upsertRecurringList(recurring)
    }
}
