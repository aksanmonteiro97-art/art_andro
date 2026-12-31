package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.AccountDoc
import com.example.data.CategoryDoc
import com.example.data.RecurringDoc
import com.example.data.TransactionDoc
import com.example.data.UserSettings

const val LOCAL_SETTINGS_ID = "preferences"

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: String = LOCAL_SETTINGS_ID,
    val allowNegative: Boolean = false,
    val showDecimals: Boolean = false,
    val initialized: Boolean = false,
    val schemaVersion: Long = 3L,
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val type: String,
    val name: String,
    val initialBalance: Long,
    val adminFee: Long,
    val interestRate: Double,
    val interestPeriod: String,
    val accruedInterest: Long = 0L,
    val taxWithheld: Boolean = false,
    val archived: Boolean = false,
    val archivedAt: String? = null,
    val lastAdminMonth: String,
    val lastInterestMonth: String,
    val lastInterestDate: String,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val systemCategory: Boolean = false,
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: String,
    val amount: Long,
    val date: String,
    val note: String,
    val categoryId: String? = null,
    val accountId: String? = null,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val fee: Long? = null,
    val adjustment: Boolean = false,
    val recurringId: String? = null,
    val createdAtIso: String,
)

@Entity(tableName = "recurring")
data class RecurringEntity(
    @PrimaryKey val id: String,
    val txType: String,
    val amount: Long,
    val categoryId: String,
    val accountId: String,
    val note: String,
    val frequency: String,
    val nextDate: String,
    val active: Boolean = true,
    val lastProcessed: String? = null,
    val totalCount: Long? = null,
    val completedCount: Long = 0L,
)

fun SettingsEntity.toDoc(): UserSettings = UserSettings(
    id = id,
    allowNegative = allowNegative,
    showDecimals = showDecimals,
    initialized = initialized,
    schemaVersion = schemaVersion,
)

fun UserSettings.toEntity(): SettingsEntity = SettingsEntity(
    id = id.ifBlank { LOCAL_SETTINGS_ID },
    allowNegative = allowNegative,
    showDecimals = showDecimals,
    initialized = initialized,
    schemaVersion = schemaVersion,
)

fun AccountEntity.toDoc(): AccountDoc = AccountDoc(
    id = id,
    type = type,
    name = name,
    initialBalance = initialBalance,
    adminFee = adminFee,
    interestRate = interestRate,
    interestPeriod = interestPeriod,
    accruedInterest = accruedInterest,
    taxWithheld = taxWithheld,
    archived = archived,
    archivedAt = archivedAt,
    lastAdminMonth = lastAdminMonth,
    lastInterestMonth = lastInterestMonth,
    lastInterestDate = lastInterestDate,
)

fun AccountDoc.toEntity(): AccountEntity = AccountEntity(
    id = id,
    type = type,
    name = name,
    initialBalance = initialBalance,
    adminFee = adminFee,
    interestRate = interestRate,
    interestPeriod = interestPeriod,
    accruedInterest = accruedInterest,
    taxWithheld = taxWithheld,
    archived = archived,
    archivedAt = archivedAt,
    lastAdminMonth = lastAdminMonth,
    lastInterestMonth = lastInterestMonth,
    lastInterestDate = lastInterestDate,
)

fun CategoryEntity.toDoc(): CategoryDoc = CategoryDoc(
    id = id,
    name = name,
    type = type,
    systemCategory = systemCategory,
)

fun CategoryDoc.toEntity(): CategoryEntity = CategoryEntity(
    id = id,
    name = name,
    type = type,
    systemCategory = systemCategory,
)

fun TransactionEntity.toDoc(): TransactionDoc = TransactionDoc(
    id = id,
    type = type,
    amount = amount,
    date = date,
    note = note,
    categoryId = categoryId,
    accountId = accountId,
    fromAccountId = fromAccountId,
    toAccountId = toAccountId,
    fee = fee,
    adjustment = adjustment,
    recurringId = recurringId,
    createdAtIso = createdAtIso,
)

fun TransactionDoc.toEntity(): TransactionEntity = TransactionEntity(
    id = id,
    type = type,
    amount = amount,
    date = date,
    note = note,
    categoryId = categoryId,
    accountId = accountId,
    fromAccountId = fromAccountId,
    toAccountId = toAccountId,
    fee = fee,
    adjustment = adjustment,
    recurringId = recurringId,
    createdAtIso = createdAtIso,
)

fun RecurringEntity.toDoc(): RecurringDoc = RecurringDoc(
    id = id,
    txType = txType,
    amount = amount,
    categoryId = categoryId,
    accountId = accountId,
    note = note,
    frequency = frequency,
    nextDate = nextDate,
    active = active,
    lastProcessed = lastProcessed,
    totalCount = totalCount,
    completedCount = completedCount,
)

fun RecurringDoc.toEntity(): RecurringEntity = RecurringEntity(
    id = id,
    txType = txType,
    amount = amount,
    categoryId = categoryId,
    accountId = accountId,
    note = note,
    frequency = frequency,
    nextDate = nextDate,
    active = active,
    lastProcessed = lastProcessed,
    totalCount = totalCount,
    completedCount = completedCount,
)
