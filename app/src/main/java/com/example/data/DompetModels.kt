package com.example.data

enum class AccountType(val wireValue: String, val label: String) {
    BANK("bank", "Bank"),
    EWALLET("ewallet", "E-wallet"),
    CASH("cash", "Tunai");

    companion object {
        fun fromWire(raw: String?): AccountType =
            entries.firstOrNull { it.wireValue == raw } ?: CASH
    }
}

enum class InterestPeriod(val wireValue: String, val label: String) {
    MONTHLY("monthly", "Bulanan"),
    DAILY("daily", "Harian"),
    DAILY_MONTHLY_28("daily_monthly_28", "Harian → cair tgl 28");

    companion object {
        fun fromWire(raw: String?): InterestPeriod =
            entries.firstOrNull { it.wireValue == raw } ?: MONTHLY
    }
}

enum class CategoryType(val wireValue: String, val label: String) {
    IN("in", "Pemasukan"),
    OUT("out", "Pengeluaran");

    companion object {
        fun fromWire(raw: String?): CategoryType =
            entries.firstOrNull { it.wireValue == raw } ?: OUT
    }
}

enum class TransactionType(val wireValue: String, val label: String) {
    IN("in", "Masuk"),
    OUT("out", "Keluar"),
    TRANSFER("transfer", "Transfer");

    companion object {
        fun fromWire(raw: String?): TransactionType =
            entries.firstOrNull { it.wireValue == raw } ?: OUT
    }
}

enum class RecurringFrequency(val wireValue: String, val label: String) {
    DAILY("daily", "Harian"),
    WEEKLY("weekly", "Mingguan"),
    MONTHLY("monthly", "Bulanan");

    companion object {
        fun fromWire(raw: String?): RecurringFrequency =
            entries.firstOrNull { it.wireValue == raw } ?: MONTHLY
    }
}

enum class AppTab(val label: String) {
    RINGKASAN("Ringkasan"),
    AKUN("Akun"),
    TRANSAKSI("Transaksi"),
    KATEGORI("Kategori"),
    LAPORAN("Laporan"),
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class UserSettings(
    val id: String = "",
    val allowNegative: Boolean = false,
    val showDecimals: Boolean = false,
    val initialized: Boolean = false,
    val schemaVersion: Long = 3L,
)

data class AccountDoc(
    val id: String = "",
    val type: String = AccountType.BANK.wireValue,
    val name: String = "",
    val initialBalance: Long = 0L,
    val adminFee: Long = 0L,
    val interestRate: Double = 0.0,
    val interestPeriod: String = InterestPeriod.MONTHLY.wireValue,
    val accruedInterest: Long = 0L,
    val taxWithheld: Boolean = false,
    val archived: Boolean = false,
    val archivedAt: String? = null,
    val lastAdminMonth: String = "",
    val lastInterestMonth: String = "",
    val lastInterestDate: String = "",
) {
    val accountType: AccountType get() = AccountType.fromWire(type)
    val period: InterestPeriod get() = InterestPeriod.fromWire(interestPeriod)
}

data class CategoryDoc(
    val id: String = "",
    val name: String = "",
    val type: String = CategoryType.OUT.wireValue,
    val systemCategory: Boolean = false,
) {
    val categoryType: CategoryType get() = CategoryType.fromWire(type)
}

data class TransactionDoc(
    val id: String = "",
    val type: String = TransactionType.OUT.wireValue,
    val amount: Long = 0L,
    val date: String = "",
    val note: String = "",
    val categoryId: String? = null,
    val accountId: String? = null,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val fee: Long? = null,
    val adjustment: Boolean = false,
    val recurringId: String? = null,
    val createdAtIso: String = "",
) {
    val transactionType: TransactionType get() = TransactionType.fromWire(type)
}

data class RecurringDoc(
    val id: String = "",
    val txType: String = TransactionType.OUT.wireValue,
    val amount: Long = 0L,
    val categoryId: String = "",
    val accountId: String = "",
    val note: String = "",
    val frequency: String = RecurringFrequency.MONTHLY.wireValue,
    val nextDate: String = "",
    val active: Boolean = true,
    val lastProcessed: String? = null,
    val totalCount: Long? = null,
    val completedCount: Long = 0L,
) {
    val transactionType: TransactionType get() = TransactionType.fromWire(txType)
    val recurringFrequency: RecurringFrequency get() = RecurringFrequency.fromWire(frequency)
    val isInstallment: Boolean get() = totalCount != null
    val isCompleted: Boolean get() = totalCount != null && completedCount >= totalCount
}

data class DompetSnapshot(
    val settings: UserSettings = UserSettings(),
    val accounts: List<AccountDoc> = emptyList(),
    val categories: List<CategoryDoc> = emptyList(),
    val transactions: List<TransactionDoc> = emptyList(),
    val recurring: List<RecurringDoc> = emptyList(),
)

data class BackupSkippedSummary(
    val categories: Int = 0,
    val accounts: Int = 0,
    val transactions: Int = 0,
    val recurring: Int = 0,
    val samples: List<String> = emptyList(),
) {
    val total: Int get() = categories + accounts + transactions + recurring
}

data class BackupPayload(
    val settings: UserSettings,
    val accounts: List<AccountDoc>,
    val categories: List<CategoryDoc>,
    val transactions: List<TransactionDoc>,
    val recurring: List<RecurringDoc>,
    val migratedFrom: String? = null,
    val skippedSummary: BackupSkippedSummary = BackupSkippedSummary(),
)
