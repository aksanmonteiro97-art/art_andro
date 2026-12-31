package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountDoc
import com.example.data.AccountType
import com.example.data.AppTab
import com.example.data.BackupPayload
import com.example.data.CategoryType
import com.example.data.DompetSnapshot
import com.example.data.InterestPeriod
import com.example.data.LocalDompetRepository
import com.example.data.RecurringDoc
import com.example.data.RecurringFrequency
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.data.UiState
import com.example.domain.DompetEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

data class ToastMessage(
    val text: String,
    val isError: Boolean = false,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

enum class TxFilter(val wire: String, val label: String) {
    ALL("all", "Semua"),
    IN("in", "Masuk"),
    OUT("out", "Keluar"),
    TRANSFER("transfer", "Transfer"),
}

class DompetViewModel(
    private val repository: LocalDompetRepository,
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(AppTab.RINGKASAN)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _txFilter = MutableStateFlow(TxFilter.ALL)
    val txFilter: StateFlow<TxFilter> = _txFilter.asStateFlow()

    private val _events = MutableSharedFlow<ToastMessage>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val autoProcessMutex = Mutex()
    private var didInit = false
    private var didAutoProcess = false

    val uiState: StateFlow<UiState<DompetSnapshot>> = repository.observeSnapshot()
        .map<DompetSnapshot, UiState<DompetSnapshot>> { snap ->
            maybeAutoProcess(snap)
            UiState.Success(snap)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local Dompet snapshot", error)
            emit(UiState.Error(error.localizedMessage ?: "Gagal memuat data Dompet lokal."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    init {
        viewModelScope.launch {
            repository.ensureInitialized()
                .onSuccess {
                    didInit = true
                    currentSnapshot()?.let { maybeAutoProcess(it) }
                }
                .onFailure { e ->
                    Log.w(TAG, "Initial local DB seed failed", e)
                    emitToast(e.localizedMessage ?: "Gagal menyiapkan database lokal", isError = true)
                }
        }
    }

    private fun maybeAutoProcess(snap: DompetSnapshot) {
        if (didInit && !didAutoProcess &&
            snap.settings.schemaVersion >= DompetEngine.SCHEMA_VERSION &&
            snap.categories.isNotEmpty() && snap.accounts.isNotEmpty()
        ) {
            didAutoProcess = true
            viewModelScope.launch { autoProcessInternal(snap) }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun setTxFilter(filter: TxFilter) {
        _txFilter.value = filter
    }

    private fun currentSnapshot(): DompetSnapshot? = (uiState.value as? UiState.Success)?.data

    private fun emitToast(
        text: String,
        isError: Boolean = false,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
    ) {
        _events.tryEmit(ToastMessage(text, isError, actionLabel, onAction))
    }

    fun loadSampleData() {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.loadSampleData(snap.categories.map { it.id }.toSet())
                    .onSuccess { emitToast("Contoh data dimuat") }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal memuat contoh data", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun toggleAllowNegative() {
        val snap = currentSnapshot() ?: return
        val next = !snap.settings.allowNegative
        viewModelScope.launch {
            repository.setAllowNegative(next)
                .onSuccess {
                    emitToast(if (next) "Saldo negatif diizinkan" else "Saldo negatif ditolak")
                }
                .onFailure { emitToast(it.localizedMessage ?: "Gagal mengubah pengaturan", isError = true) }
        }
    }

    fun toggleShowDecimals() {
        val snap = currentSnapshot() ?: return
        val next = !snap.settings.showDecimals
        viewModelScope.launch {
            repository.setShowDecimals(next)
                .onSuccess {
                    emitToast(if (next) "Format 2 desimal (,00) diaktifkan" else "Format Rupiah bulat diaktifkan")
                }
                .onFailure { emitToast(it.localizedMessage ?: "Gagal mengubah pengaturan", isError = true) }
        }
    }

    fun saveAccount(
        editingId: String?,
        name: String,
        type: AccountType,
        initialBalance: Long,
        adminFee: Long,
        interestRate: Double,
        interestPeriod: InterestPeriod,
        taxWithheld: Boolean = false,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            onError("Masukkan nama akun")
            return
        }
        if (initialBalance !in -DompetEngine.MAX_AMOUNT..DompetEngine.MAX_AMOUNT) {
            onError("Saldo awal di luar batas yang didukung")
            return
        }
        if (adminFee !in 0L..DompetEngine.MAX_AMOUNT) {
            onError("Biaya admin di luar batas yang didukung")
            return
        }
        if (!snap.settings.allowNegative && initialBalance < 0L) {
            onError("Saldo awal negatif tidak diizinkan (aktifkan di Pengaturan)")
            return
        }

        val existing = editingId?.let { id -> snap.accounts.firstOrNull { it.id == id } }
        val nowMonth = DompetEngine.localMonth()
        val today = DompetEngine.localDate()
        val supportsInterest = type == AccountType.BANK || type == AccountType.EWALLET
        val cleanRate = if (supportsInterest) DompetEngine.sanitizeInterestRate(interestRate) else 0.0
        val keptAccrued = if (
            supportsInterest && cleanRate > 0.0 && interestPeriod == InterestPeriod.DAILY_MONTHLY_28
        ) {
            (existing?.accruedInterest ?: 0L).coerceIn(0L, DompetEngine.MAX_AMOUNT)
        } else 0L
        val candidateAcc = (existing ?: AccountDoc()).copy(
            id = editingId ?: "",
            name = cleanName,
            type = type.wireValue,
            initialBalance = initialBalance,
            adminFee = if (type == AccountType.BANK) adminFee.coerceIn(0L, DompetEngine.MAX_AMOUNT) else 0L,
            interestRate = cleanRate,
            interestPeriod = interestPeriod.wireValue,
            accruedInterest = keptAccrued,
            taxWithheld = supportsInterest && taxWithheld,
            lastAdminMonth = existing?.lastAdminMonth?.takeIf { DompetEngine.isValidMonth(it) } ?: nowMonth,
            lastInterestMonth = existing?.lastInterestMonth?.takeIf { DompetEngine.isValidMonth(it) } ?: nowMonth,
            lastInterestDate = existing?.lastInterestDate?.takeIf { DompetEngine.isValidDate(it) } ?: today,
        )

        if (!snap.settings.allowNegative && existing != null && !existing.archived) {
            val projected = DompetEngine.computeAccountBalance(candidateAcc, snap.transactions)
            if (projected < 0L) {
                onError("Saldo akhir akun tidak boleh negatif (aktifkan di Pengaturan)")
                return
            }
        }

        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.saveAccount(candidateAcc, isNew = existing == null)
                    .onSuccess {
                        emitToast("Tersimpan")
                        onDone()
                    }
                    .onFailure { onError(it.localizedMessage ?: "Gagal menyimpan akun") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun archiveOrRestoreAccount(account: AccountDoc, onDone: () -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val targetArchived = !account.archived
                repository.setAccountArchived(account.id, targetArchived)
                    .onSuccess {
                        emitToast(if (targetArchived) "Diarsipkan" else "Diaktifkan kembali")
                        onDone()
                    }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal memperbarui akun", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteAccount(account: AccountDoc, onDone: () -> Unit) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        val used = snap.transactions.any {
            it.accountId == account.id || it.fromAccountId == account.id || it.toAccountId == account.id
        }
        if (used) {
            emitToast("Akun memiliki transaksi. Arsipkan saja agar histori tetap utuh.", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.deleteAccount(account.id)
                    .onSuccess {
                        emitToast("Dihapus")
                        onDone()
                    }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal menghapus akun", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun reconcileAccount(account: AccountDoc, actualBalance: Long, note: String, onDone: () -> Unit) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        if (account.archived) {
            emitToast("Aktifkan akun terlebih dahulu sebelum rekonsiliasi", isError = true)
            return
        }
        val computed = DompetEngine.computeAccountBalance(account, snap.transactions)
        val diff = try {
            Math.subtractExact(actualBalance, computed)
        } catch (_: ArithmeticException) {
            emitToast("Selisih saldo di luar batas yang didukung", isError = true)
            return
        }
        if (diff == 0L) {
            emitToast("Sudah cocok")
            onDone()
            return
        }
        if (diff == Long.MIN_VALUE || abs(diff) > DompetEngine.MAX_AMOUNT) {
            emitToast("Selisih saldo di luar batas yang didukung", isError = true)
            return
        }
        val isIn = diff > 0L
        val catId = if (isIn) "sys-in-penyesuaian-masuk" else "sys-out-penyesuaian-keluar"
        val tx = TransactionDoc(
            id = "rec-${UUID.randomUUID()}",
            type = if (isIn) TransactionType.IN.wireValue else TransactionType.OUT.wireValue,
            amount = abs(diff),
            categoryId = catId,
            accountId = account.id,
            date = DompetEngine.localDate(),
            note = note.trim().take(200).ifBlank { "Rekonsiliasi saldo" },
            adjustment = true,
            createdAtIso = DompetEngine.nowIso(),
        )
        val validationErrors = DompetEngine.validateTransaction(tx, snap.accounts, snap.categories)
        if (validationErrors.isNotEmpty()) {
            emitToast(validationErrors.joinToString("; "), isError = true)
            return
        }
        val candidateTxs = snap.transactions + tx
        val negAcc = DompetEngine.findNegativeAccount(
            snap.accounts, candidateTxs, snap.settings.allowNegative, setOf(account.id)
        )
        if (negAcc != null) {
            emitToast("Saldo tidak cukup pada akun ${negAcc.name}", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.saveTransaction(tx, isNew = true)
                    .onSuccess {
                        emitToast("Penyesuaian dibuat")
                        onDone()
                    }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal rekonsiliasi", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveTransaction(
        editingId: String?,
        type: TransactionType,
        amount: Long,
        date: String,
        note: String,
        categoryId: String?,
        accountId: String?,
        fromAccountId: String?,
        toAccountId: String?,
        fee: Long,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        if (amount !in 1L..DompetEngine.MAX_AMOUNT) {
            onError("Masukkan jumlah lebih dari Rp0,00 dan maksimal ${DompetEngine.formatRupiah(DompetEngine.MAX_AMOUNT)}")
            return
        }
        val existing = editingId?.let { id -> snap.transactions.firstOrNull { it.id == id } }
        val cleanTx = TransactionDoc(
            id = editingId ?: "",
            type = type.wireValue,
            amount = amount,
            date = date.ifBlank { DompetEngine.localDate() },
            note = note.trim().take(200),
            categoryId = if (type != TransactionType.TRANSFER) categoryId else null,
            accountId = if (type != TransactionType.TRANSFER) accountId else null,
            fromAccountId = if (type == TransactionType.TRANSFER) fromAccountId else null,
            toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
            fee = if (type == TransactionType.TRANSFER) fee.coerceIn(0L, DompetEngine.MAX_AMOUNT) else null,
            adjustment = existing?.adjustment ?: false,
            recurringId = existing?.recurringId,
            createdAtIso = existing?.createdAtIso?.ifBlank { DompetEngine.nowIso() } ?: DompetEngine.nowIso(),
        )

        val validationErrors = DompetEngine.validateTransaction(
            cleanTx, snap.accounts, snap.categories, allowArchived = existing != null
        )
        if (validationErrors.isNotEmpty()) {
            onError(validationErrors.joinToString("; "))
            return
        }

        val candidateTxs = if (existing == null) {
            snap.transactions + cleanTx
        } else {
            snap.transactions.map { if (it.id == existing.id) cleanTx else it }
        }
        val touched = if (existing == null) {
            DompetEngine.affectedAccountIds(cleanTx)
        } else {
            DompetEngine.affectedAccountIds(existing) + DompetEngine.affectedAccountIds(cleanTx)
        }
        val negAcc = DompetEngine.findNegativeAccount(
            snap.accounts, candidateTxs, snap.settings.allowNegative, touched
        )
        if (negAcc != null) {
            onError("Saldo tidak cukup pada akun ${negAcc.name}")
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.saveTransaction(cleanTx, isNew = existing == null)
                    .onSuccess {
                        emitToast("Tersimpan")
                        onDone()
                    }
                    .onFailure { onError(it.localizedMessage ?: "Gagal menyimpan transaksi") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteTransaction(tx: TransactionDoc, onDone: () -> Unit) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        val candidateTxs = snap.transactions.filterNot { it.id == tx.id }
        val negAcc = DompetEngine.findNegativeAccount(
            snap.accounts, candidateTxs, snap.settings.allowNegative, DompetEngine.affectedAccountIds(tx)
        )
        if (negAcc != null) {
            emitToast("Tidak dapat dihapus: saldo akun ${negAcc.name} akan menjadi negatif", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.deleteTransaction(tx.id)
                    .onSuccess {
                        emitToast(
                            text = "Transaksi dihapus",
                            actionLabel = "Urungkan",
                            onAction = { undoDeleteTransaction(tx) },
                        )
                        onDone()
                    }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal menghapus transaksi", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    private fun undoDeleteTransaction(tx: TransactionDoc) {
        if (_isBusy.value) {
            emitToast("Operasi lain sedang berjalan", isError = true)
            return
        }
        val snap = currentSnapshot() ?: return
        if (snap.transactions.any { it.id == tx.id }) return
        val errs = DompetEngine.validateTransaction(
            tx, snap.accounts, snap.categories, allowArchived = true
        )
        if (errs.isNotEmpty()) {
            emitToast("Gagal memulihkan: ${errs.joinToString("; ")}", isError = true)
            return
        }
        val negAcc = DompetEngine.findNegativeAccount(
            snap.accounts,
            snap.transactions + tx,
            snap.settings.allowNegative,
            DompetEngine.affectedAccountIds(tx),
        )
        if (negAcc != null) {
            emitToast("Tidak dapat dipulihkan: saldo akun ${negAcc.name} akan menjadi negatif", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.saveTransaction(tx, isNew = true)
                    .onSuccess { emitToast("Transaksi dipulihkan") }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal memulihkan transaksi", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addCategory(name: String, type: CategoryType, onDone: () -> Unit, onError: (String) -> Unit) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            onError("Nama kategori wajib")
            return
        }
        val duplicate = snap.categories.any {
            it.type == type.wireValue && it.name.equals(cleanName, ignoreCase = true)
        }
        if (duplicate) {
            onError("Kategori $cleanName sudah ada")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.addCategory(cleanName, type)
                    .onSuccess {
                        emitToast("Kategori ditambah")
                        onDone()
                    }
                    .onFailure { onError(it.localizedMessage ?: "Gagal menambah kategori") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteCategory(category: com.example.data.CategoryDoc) {
        if (_isBusy.value) return
        if (category.systemCategory) {
            emitToast("Kategori sistem tidak bisa dihapus", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.deleteCategory(category.id)
                    .onSuccess { emitToast("Dihapus") }
                    .onFailure { emitToast(it.localizedMessage ?: "Gagal menghapus kategori", isError = true) }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addRecurring(
        type: TransactionType,
        amount: Long,
        categoryId: String,
        accountId: String,
        frequency: RecurringFrequency,
        startDate: String,
        note: String,
        totalCount: Long? = null,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        if (type == TransactionType.TRANSFER) {
            onError("Transaksi berulang hanya mendukung pemasukan atau pengeluaran")
            return
        }
        if (amount !in 1L..DompetEngine.MAX_AMOUNT) {
            onError("Masukkan jumlah lebih dari Rp0,00 dan maksimal ${DompetEngine.formatRupiah(DompetEngine.MAX_AMOUNT)}")
            return
        }
        if (totalCount != null && totalCount !in 1L..DompetEngine.MAX_INSTALLMENTS) {
            onError("Jumlah cicilan harus antara 1 dan ${DompetEngine.MAX_INSTALLMENTS} kali")
            return
        }
        if (categoryId.isBlank()) {
            onError("Pilih kategori lebih dulu")
            return
        }
        if (accountId.isBlank()) {
            onError("Pilih akun lebih dulu")
            return
        }
        val acc = snap.accounts.firstOrNull { it.id == accountId }
        if (acc == null || acc.archived) {
            onError("Akun tidak ditemukan atau diarsipkan")
            return
        }
        val cat = snap.categories.firstOrNull { it.id == categoryId }
        if (cat == null || cat.type != type.wireValue) {
            onError("Kategori tidak sesuai tipe transaksi")
            return
        }
        if (!DompetEngine.isValidDate(startDate)) {
            onError("Masukkan tanggal mulai yang valid")
            return
        }
        val rule = RecurringDoc(
            id = "recur-${UUID.randomUUID()}",
            txType = type.wireValue,
            amount = amount,
            categoryId = categoryId,
            accountId = accountId,
            note = note.trim().take(200),
            frequency = frequency.wireValue,
            nextDate = startDate,
            active = true,
            totalCount = totalCount,
            completedCount = 0L,
        )
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.addRecurring(rule)
                    .onSuccess {
                        val latest = currentSnapshot()
                        if (latest != null) {
                            autoProcessInternal(latest.copy(recurring = latest.recurring + rule))
                        }
                        emitToast(if (totalCount != null) "Jadwal cicilan dibuat" else "Transaksi berulang dibuat")
                        onDone()
                    }
                    .onFailure { onError(it.localizedMessage ?: "Gagal membuat transaksi berulang") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteRecurring(ruleId: String) {
        viewModelScope.launch {
            repository.deleteRecurring(ruleId)
                .onSuccess { emitToast("Jadwal berulang dihapus") }
                .onFailure { emitToast(it.localizedMessage ?: "Gagal menghapus jadwal", isError = true) }
        }
    }

    fun buildBackupJson(): String? = currentSnapshot()?.let { DompetEngine.buildBackupJson(it) }

    fun buildCsv(): String? = currentSnapshot()?.let { DompetEngine.buildCsv(it) }

    fun prepareBackupRestore(
        jsonText: String,
        onReady: (BackupPayload) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val payload = withContext(Dispatchers.Default) {
                    DompetEngine.parseAndMigrateBackupJson(jsonText)
                }
                onReady(payload)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Format file backup tidak valid")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun executeBackupRestore(payload: BackupPayload, onDone: () -> Unit) {
        if (_isBusy.value) return
        val snap = currentSnapshot() ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.replaceAllFromBackup(payload)
                    .onSuccess {
                        val notes = buildList {
                            payload.migratedFrom?.let { add("dimigrasi dari $it") }
                            if (payload.skippedSummary.total > 0) add("${payload.skippedSummary.total} dilewati")
                        }
                        val suffix = if (notes.isNotEmpty()) " (${notes.joinToString(", ")})" else ""
                        emitToast("Data dipulihkan$suffix")
                        onDone()
                    }
                    .onFailure { emitToast("Gagal restore: ${it.localizedMessage}", isError = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitToast("Gagal restore: ${e.localizedMessage}", isError = true)
            } finally {
                _isBusy.value = false
            }
        }
    }

    private suspend fun autoProcessInternal(initialSnap: DompetSnapshot) = autoProcessMutex.withLock {
        if (initialSnap.settings.schemaVersion < DompetEngine.SCHEMA_VERSION) return@withLock
        val today = DompetEngine.localDate()
        val curMonth = DompetEngine.localMonth()
        val txs = initialSnap.transactions.toMutableList()
        var createdCount = 0

        // 1. Recurring & installment rules
        for (rule in initialSnap.recurring) {
            if (!rule.active || !DompetEngine.isValidDate(rule.nextDate)) continue
            if (rule.totalCount != null && rule.completedCount >= rule.totalCount) continue
            var nextDate = rule.nextDate
            var completed = rule.completedCount
            var guard = 0
            while (nextDate <= today && guard < DompetEngine.MAX_DAILY_ITER) {
                if (rule.totalCount != null && completed >= rule.totalCount) break
                val dueDate = nextDate
                val advancedDate = DompetEngine.nextRecurringDate(dueDate, rule.recurringFrequency)
                val txId = "rec-${rule.id}-$dueDate"
                val nextCompleted = if (rule.totalCount != null) (completed + 1L).coerceAtMost(rule.totalCount) else null
                val nextActive = if (rule.totalCount != null && nextCompleted != null) nextCompleted < rule.totalCount else null
                if (txs.any { it.id == txId }) {
                    val res = repository.commitRecurringStep(
                        rule.id, advancedDate, today, null, nextCompleted, nextActive
                    )
                    if (res.isFailure) break
                } else {
                    val noteLabel = if (rule.totalCount != null && nextCompleted != null) {
                        if (rule.note.isNotBlank()) "${rule.note} (cicilan $nextCompleted/${rule.totalCount})"
                        else "Cicilan $nextCompleted/${rule.totalCount}"
                    } else {
                        if (rule.note.isNotBlank()) "${rule.note} (berulang)" else "Transaksi berulang"
                    }
                    val tx = TransactionDoc(
                        id = txId,
                        type = rule.txType,
                        amount = rule.amount,
                        categoryId = rule.categoryId,
                        accountId = rule.accountId,
                        date = dueDate,
                        note = noteLabel.take(200),
                        recurringId = rule.id,
                        createdAtIso = DompetEngine.nowIso(),
                    )
                    val errs = DompetEngine.validateTransaction(tx, initialSnap.accounts, initialSnap.categories)
                    val neg = DompetEngine.findNegativeAccount(
                        initialSnap.accounts, txs + tx, initialSnap.settings.allowNegative, setOf(rule.accountId)
                    )
                    if (errs.isNotEmpty() || neg != null) break
                    val res = repository.commitRecurringStep(
                        rule.id, advancedDate, today, tx, nextCompleted, nextActive
                    )
                    if (res.isSuccess) {
                        txs += tx
                        createdCount++
                    } else break
                }
                if (nextCompleted != null) completed = nextCompleted
                nextDate = advancedDate
                guard++
                if (nextActive == false) break
            }
        }

        // 2. Bank admin fees & bank/e-wallet interest
        for (acc in initialSnap.accounts) {
            val isBank = acc.accountType == AccountType.BANK
            val isEwallet = acc.accountType == AccountType.EWALLET
            if ((!isBank && !isEwallet) || acc.archived) continue

            if (isBank && acc.adminFee > 0L) {
                var cur = acc.lastAdminMonth.takeIf { DompetEngine.isValidMonth(it) } ?: curMonth
                var guard = 0
                while (cur < curMonth && guard < 24) {
                    val nextM = DompetEngine.nextMonthStr(cur)
                    val txId = "admin-${acc.id}-$nextM"
                    if (txs.any { it.id == txId }) {
                        repository.commitBankPeriodStep(acc.id, "lastAdminMonth", nextM, null)
                    } else {
                        val tx = TransactionDoc(
                            id = txId,
                            type = "out",
                            amount = acc.adminFee,
                            categoryId = "sys-out-biaya-admin",
                            accountId = acc.id,
                            date = "$nextM-01",
                            note = "Biaya admin $nextM",
                            createdAtIso = DompetEngine.nowIso(),
                        )
                        val neg = DompetEngine.findNegativeAccount(
                            initialSnap.accounts, txs + tx, initialSnap.settings.allowNegative, setOf(acc.id)
                        )
                        if (neg != null) break
                        val res = repository.commitBankPeriodStep(acc.id, "lastAdminMonth", nextM, tx)
                        if (res.isSuccess) {
                            txs += tx
                            createdCount++
                        } else break
                    }
                    cur = nextM
                    guard++
                }
            }

            if (acc.interestRate > 0.0 && acc.interestRate.isFinite()) {
                when (acc.period) {
                    InterestPeriod.DAILY -> {
                        var cur = acc.lastInterestDate.takeIf { DompetEngine.isValidDate(it) } ?: today
                        var guard = 0
                        while (cur < today && guard < DompetEngine.MAX_DAILY_ITER) {
                            val nextD = DompetEngine.addDays(cur, 1)
                            val txId = "int-${acc.id}-$nextD"
                            if (txs.any { it.id == txId }) {
                                repository.commitBankPeriodStep(acc.id, "lastInterestDate", nextD, null)
                            } else {
                                val bal = DompetEngine.computeAccountBalance(acc, txs, nextD)
                                val gross = DompetEngine.computeInterestAmount(bal, acc.interestRate)
                                val tax = DompetEngine.computeWithholdingTax(gross, bal, acc.taxWithheld)
                                val net = (gross - tax).coerceAtLeast(0L)
                                val taxNote = if (tax > 0L) " (stlh est. PPh 20%)" else ""
                                val tx = if (net > 0L) TransactionDoc(
                                    id = txId,
                                    type = "in",
                                    amount = net,
                                    categoryId = "sys-in-bunga-bank",
                                    accountId = acc.id,
                                    date = nextD,
                                    note = "Bunga harian $nextD$taxNote".take(200),
                                    createdAtIso = DompetEngine.nowIso(),
                                ) else null
                                val res = repository.commitBankPeriodStep(acc.id, "lastInterestDate", nextD, tx)
                                if (res.isSuccess) {
                                    if (tx != null) {
                                        txs += tx
                                        createdCount++
                                    }
                                } else break
                            }
                            cur = nextD
                            guard++
                        }
                    }
                    InterestPeriod.DAILY_MONTHLY_28 -> {
                        var cur = acc.lastInterestDate.takeIf { DompetEngine.isValidDate(it) } ?: today
                        var accrued = acc.accruedInterest.coerceIn(0L, DompetEngine.MAX_AMOUNT)
                        var guard = 0
                        while (cur < today && guard < DompetEngine.MAX_DAILY_ITER) {
                            val nextD = DompetEngine.addDays(cur, 1)
                            val bal = DompetEngine.computeAccountBalance(acc, txs, nextD)
                            val dailyGross = DompetEngine.computeInterestAmount(bal, acc.interestRate)
                            val nextAccrued = (accrued + dailyGross).coerceAtMost(DompetEngine.MAX_AMOUNT)
                            if (nextD.endsWith("-28")) {
                                val payoutMonth = nextD.take(7)
                                val txId = "int-${acc.id}-$nextD"
                                if (txs.any { it.id == txId }) {
                                    val res = repository.commitInterestAccrualStep(
                                        acc.id, nextD, 0L, payoutMonth, null
                                    )
                                    if (res.isSuccess) accrued = 0L else break
                                } else {
                                    val tax = DompetEngine.computeWithholdingTax(nextAccrued, bal, acc.taxWithheld)
                                    val net = (nextAccrued - tax).coerceAtLeast(0L)
                                    val taxNote = if (tax > 0L) " (stlh est. PPh 20%)" else ""
                                    val tx = if (net > 0L) TransactionDoc(
                                        id = txId,
                                        type = "in",
                                        amount = net,
                                        categoryId = "sys-in-bunga-bank",
                                        accountId = acc.id,
                                        date = nextD,
                                        note = "Bunga cair tgl 28 $payoutMonth$taxNote".take(200),
                                        createdAtIso = DompetEngine.nowIso(),
                                    ) else null
                                    val res = repository.commitInterestAccrualStep(
                                        acc.id, nextD, 0L, payoutMonth, tx
                                    )
                                    if (res.isSuccess) {
                                        accrued = 0L
                                        if (tx != null) {
                                            txs += tx
                                            createdCount++
                                        }
                                    } else break
                                }
                            } else {
                                val res = repository.commitInterestAccrualStep(
                                    acc.id, nextD, nextAccrued, null, null
                                )
                                if (res.isSuccess) accrued = nextAccrued else break
                            }
                            cur = nextD
                            guard++
                        }
                    }
                    InterestPeriod.MONTHLY -> {
                        var cur = acc.lastInterestMonth.takeIf { DompetEngine.isValidMonth(it) } ?: curMonth
                        var guard = 0
                        while (cur < curMonth && guard < 24) {
                            val nextM = DompetEngine.nextMonthStr(cur)
                            val txId = "int-${acc.id}-$nextM"
                            if (txs.any { it.id == txId }) {
                                repository.commitBankPeriodStep(acc.id, "lastInterestMonth", nextM, null)
                            } else {
                                val bal = DompetEngine.computeAccountBalance(acc, txs, "$nextM-01")
                                val gross = DompetEngine.computeInterestAmount(bal, acc.interestRate)
                                val tax = DompetEngine.computeWithholdingTax(gross, bal, acc.taxWithheld)
                                val net = (gross - tax).coerceAtLeast(0L)
                                val taxNote = if (tax > 0L) " (stlh est. PPh 20%)" else ""
                                val tx = if (net > 0L) TransactionDoc(
                                    id = txId,
                                    type = "in",
                                    amount = net,
                                    categoryId = "sys-in-bunga-bank",
                                    accountId = acc.id,
                                    date = "$nextM-01",
                                    note = "Bunga bulanan $nextM$taxNote".take(200),
                                    createdAtIso = DompetEngine.nowIso(),
                                ) else null
                                val res = repository.commitBankPeriodStep(acc.id, "lastInterestMonth", nextM, tx)
                                if (res.isSuccess) {
                                    if (tx != null) {
                                        txs += tx
                                        createdCount++
                                    }
                                } else break
                            }
                            cur = nextM
                            guard++
                        }
                    }
                }
            }
        }

        if (createdCount > 0) {
            emitToast("$createdCount transaksi otomatis tercatat")
        }
    }

    private companion object {
        const val TAG = "DompetVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
