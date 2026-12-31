package com.example.data

import com.example.data.local.DompetDao
import com.example.data.local.LOCAL_SETTINGS_ID
import com.example.data.local.SettingsEntity
import com.example.data.local.toDoc
import com.example.data.local.toEntity
import com.example.domain.DompetEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.UUID

class LocalDompetRepository(
    private val dao: DompetDao,
) {
    fun observeSnapshot(): Flow<DompetSnapshot> = combine(
        dao.observeSettings(),
        dao.observeAccounts(),
        dao.observeCategories(),
        dao.observeTransactions(),
        dao.observeRecurring(),
    ) { settings, accounts, categories, transactions, recurring ->
        DompetSnapshot(
            settings = settings?.toDoc() ?: UserSettings(
                id = LOCAL_SETTINGS_ID,
                schemaVersion = DompetEngine.SCHEMA_VERSION,
            ),
            accounts = accounts.map { it.toDoc() },
            categories = categories.map { it.toDoc() },
            transactions = transactions.map { it.toDoc() },
            recurring = recurring.map { it.toDoc() },
        )
    }

    suspend fun ensureInitialized(): Result<Unit> = runLocal {
        val existingSettings = dao.getSettings()
        val existingCatIds = dao.getCategoryIds().toSet()

        if (existingSettings == null) {
            dao.upsertSettings(
                SettingsEntity(
                    id = LOCAL_SETTINGS_ID,
                    allowNegative = false,
                    showDecimals = false,
                    initialized = true,
                    schemaVersion = DompetEngine.SCHEMA_VERSION,
                )
            )
        } else if (!existingSettings.initialized || existingSettings.schemaVersion != DompetEngine.SCHEMA_VERSION) {
            dao.upsertSettings(
                existingSettings.copy(
                    initialized = true,
                    schemaVersion = DompetEngine.SCHEMA_VERSION,
                )
            )
        }

        val missingSysCats = DompetEngine.systemCategoryDefs
            .filter { it.id !in existingCatIds }
            .map { def ->
                CategoryDoc(
                    id = def.id,
                    name = def.name,
                    type = def.type.wireValue,
                    systemCategory = true,
                ).toEntity()
            }
        if (missingSysCats.isNotEmpty()) {
            dao.upsertCategories(missingSysCats)
        }

        if (existingSettings == null && existingCatIds.isEmpty()) {
            dao.upsertCategories(DompetEngine.starterCategoryDefs.map { it.toEntity() })
        }
    }

    suspend fun loadSampleData(existingCategoryIds: Set<String>): Result<Unit> = runLocal {
        val missingStarter = DompetEngine.starterCategoryDefs
            .filter { it.id !in existingCategoryIds }
            .map { it.toEntity() }
        if (missingStarter.isNotEmpty()) {
            dao.upsertCategories(missingStarter)
        }
        dao.upsertAccounts(DompetEngine.sampleAccounts().map { it.toEntity() })
        dao.upsertTransactions(DompetEngine.sampleTransactions().map { it.toEntity() })
    }

    suspend fun setAllowNegative(allowNegative: Boolean): Result<Unit> = runLocal {
        val current = dao.getSettings() ?: SettingsEntity(
            id = LOCAL_SETTINGS_ID,
            initialized = true,
            schemaVersion = DompetEngine.SCHEMA_VERSION,
        )
        dao.upsertSettings(current.copy(allowNegative = allowNegative, initialized = true))
    }

    suspend fun setShowDecimals(showDecimals: Boolean): Result<Unit> = runLocal {
        val current = dao.getSettings() ?: SettingsEntity(
            id = LOCAL_SETTINGS_ID,
            initialized = true,
            schemaVersion = DompetEngine.SCHEMA_VERSION,
        )
        dao.upsertSettings(current.copy(showDecimals = showDecimals, initialized = true))
    }

    suspend fun saveAccount(account: AccountDoc, isNew: Boolean): Result<String> = runLocalValue {
        val docId = if (isNew || account.id.isBlank()) "acc-${UUID.randomUUID()}" else account.id
        val supportsInterest = account.accountType == AccountType.BANK || account.accountType == AccountType.EWALLET
        val cleanRate = if (supportsInterest) DompetEngine.sanitizeInterestRate(account.interestRate) else 0.0
        val cleanAccrued = if (supportsInterest && cleanRate > 0.0 && account.period == InterestPeriod.DAILY_MONTHLY_28) {
            account.accruedInterest.coerceIn(0L, DompetEngine.MAX_AMOUNT)
        } else 0L
        val clean = account.copy(
            id = docId,
            name = account.name.trim().take(60),
            adminFee = if (account.accountType == AccountType.BANK) account.adminFee.coerceIn(0L, DompetEngine.MAX_AMOUNT) else 0L,
            interestRate = cleanRate,
            accruedInterest = cleanAccrued,
            taxWithheld = supportsInterest && account.taxWithheld,
            lastAdminMonth = account.lastAdminMonth.takeIf { DompetEngine.isValidMonth(it) } ?: DompetEngine.localMonth(),
            lastInterestMonth = account.lastInterestMonth.takeIf { DompetEngine.isValidMonth(it) } ?: DompetEngine.localMonth(),
            lastInterestDate = account.lastInterestDate.takeIf { DompetEngine.isValidDate(it) } ?: DompetEngine.localDate(),
        )
        require(clean.name.isNotBlank()) { "Masukkan nama akun" }
        require(clean.initialBalance in -DompetEngine.MAX_AMOUNT..DompetEngine.MAX_AMOUNT) { "Saldo awal di luar batas wajar" }
        dao.upsertAccount(clean.toEntity())
        docId
    }

    suspend fun setAccountArchived(accountId: String, archived: Boolean): Result<Unit> = runLocal {
        val archivedAt = if (archived) DompetEngine.nowIso().take(40) else null
        dao.updateAccountArchived(accountId, archived, archivedAt)
    }

    suspend fun deleteAccount(accountId: String): Result<Unit> = runLocal {
        dao.deleteAccountById(accountId)
    }

    suspend fun addCategory(name: String, type: CategoryType): Result<String> = runLocalValue {
        val docId = "cat-${UUID.randomUUID()}"
        val cleanName = name.trim().take(40)
        require(cleanName.isNotBlank()) { "Nama kategori wajib" }
        dao.upsertCategory(
            CategoryDoc(
                id = docId,
                name = cleanName,
                type = type.wireValue,
                systemCategory = false,
            ).toEntity()
        )
        docId
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> = runLocal {
        dao.deleteCategoryById(categoryId)
    }

    suspend fun saveTransaction(tx: TransactionDoc, isNew: Boolean): Result<String> = runLocalValue {
        val docId = if (isNew || tx.id.isBlank()) "tx-${UUID.randomUUID()}" else tx.id
        val clean = tx.copy(
            id = docId,
            note = tx.note.trim().take(200),
            createdAtIso = tx.createdAtIso.ifBlank { DompetEngine.nowIso() }.take(40),
        )
        require(clean.amount in 1L..DompetEngine.MAX_AMOUNT) { "Jumlah transaksi di luar batas" }
        require(DompetEngine.isValidDate(clean.date)) { "Tanggal transaksi tidak valid" }
        if (clean.transactionType == TransactionType.TRANSFER) {
            require((clean.fee ?: 0L) in 0L..DompetEngine.MAX_AMOUNT) { "Biaya transfer tidak valid" }
            require(!clean.fromAccountId.isNullOrBlank() && !clean.toAccountId.isNullOrBlank() && clean.fromAccountId != clean.toAccountId) {
                "Akun sumber dan tujuan transfer tidak valid"
            }
        }
        dao.upsertTransaction(clean.toEntity())
        docId
    }

    suspend fun deleteTransaction(txId: String): Result<Unit> = runLocal {
        dao.deleteTransactionById(txId)
    }

    suspend fun addRecurring(rule: RecurringDoc): Result<String> = runLocalValue {
        val docId = rule.id.ifBlank { "recur-${UUID.randomUUID()}" }
        val clean = rule.copy(id = docId, note = rule.note.trim().take(200))
        require(clean.txType == "in" || clean.txType == "out") { "Tipe transaksi berulang tidak valid" }
        require(clean.amount in 1L..DompetEngine.MAX_AMOUNT) { "Jumlah transaksi berulang di luar batas" }
        require(DompetEngine.isValidDate(clean.nextDate)) { "Tanggal mulai tidak valid" }
        if (clean.totalCount != null) {
            require(clean.totalCount in 1L..DompetEngine.MAX_INSTALLMENTS) {
                "Jumlah cicilan harus antara 1 dan ${DompetEngine.MAX_INSTALLMENTS}"
            }
            require(clean.completedCount in 0L..clean.totalCount) { "Progres cicilan tidak valid" }
        }
        dao.upsertRecurring(clean.toEntity())
        docId
    }

    suspend fun deleteRecurring(ruleId: String): Result<Unit> = runLocal {
        dao.deleteRecurringById(ruleId)
    }

    suspend fun commitRecurringStep(
        ruleId: String,
        nextDate: String,
        lastProcessed: String,
        txToCreate: TransactionDoc?,
        newCompletedCount: Long? = null,
        newActive: Boolean? = null,
    ): Result<Unit> = runLocal {
        require(DompetEngine.isValidDate(nextDate)) { "Tanggal berikutnya tidak valid" }
        require(DompetEngine.isValidDate(lastProcessed)) { "Tanggal proses tidak valid" }
        dao.commitRecurringStepAtomic(
            ruleId = ruleId,
            nextDate = nextDate,
            lastProcessed = lastProcessed,
            txToCreate = txToCreate?.toEntity(),
            newCompletedCount = newCompletedCount?.coerceIn(0L, DompetEngine.MAX_INSTALLMENTS),
            newActive = newActive,
        )
    }

    suspend fun commitBankPeriodStep(
        accountId: String,
        periodField: String,
        periodValue: String,
        txToCreate: TransactionDoc?,
    ): Result<Unit> = runLocal {
        require(periodField in ALLOWED_BANK_PERIOD_FIELDS) { "Field periode tidak valid" }
        if (periodField == "lastInterestDate") {
            require(DompetEngine.isValidDate(periodValue)) { "Tanggal periode tidak valid" }
        } else {
            require(DompetEngine.isValidMonth(periodValue)) { "Bulan periode tidak valid" }
        }
        dao.commitBankPeriodStepAtomic(
            accountId = accountId,
            periodField = periodField,
            periodValue = periodValue,
            txToCreate = txToCreate?.toEntity(),
        )
    }

    suspend fun commitInterestAccrualStep(
        accountId: String,
        lastInterestDate: String,
        accruedInterest: Long,
        lastInterestMonth: String? = null,
        txToCreate: TransactionDoc? = null,
    ): Result<Unit> = runLocal {
        require(DompetEngine.isValidDate(lastInterestDate)) { "Tanggal bunga tidak valid" }
        require(accruedInterest in 0L..DompetEngine.MAX_AMOUNT) { "Akumulasi bunga tidak valid" }
        if (lastInterestMonth != null) {
            require(DompetEngine.isValidMonth(lastInterestMonth)) { "Bulan bunga tidak valid" }
        }
        dao.commitInterestAccrualStepAtomic(
            accountId = accountId,
            lastInterestDate = lastInterestDate,
            accruedInterest = accruedInterest,
            lastInterestMonth = lastInterestMonth,
            txToCreate = txToCreate?.toEntity(),
        )
    }

    suspend fun replaceAllFromBackup(payload: BackupPayload): Result<Unit> = runLocal {
        val settingsEntity = SettingsEntity(
            id = LOCAL_SETTINGS_ID,
            allowNegative = payload.settings.allowNegative,
            showDecimals = payload.settings.showDecimals,
            initialized = true,
            schemaVersion = DompetEngine.SCHEMA_VERSION,
        )
        dao.replaceAllAtomic(
            settings = settingsEntity,
            categories = payload.categories.map { it.toEntity() },
            accounts = payload.accounts.map { it.toEntity() },
            transactions = payload.transactions.map { it.toEntity() },
            recurring = payload.recurring.map { it.toEntity() },
        )
    }

    private suspend fun runLocal(block: suspend () -> Unit): Result<Unit> = runLocalValue(block)

    private suspend fun <T> runLocalValue(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        val ALLOWED_BANK_PERIOD_FIELDS = setOf("lastAdminMonth", "lastInterestMonth", "lastInterestDate")
    }
}
