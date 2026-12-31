package com.example.domain

import com.example.data.AccountDoc
import com.example.data.AccountType
import com.example.data.BackupPayload
import com.example.data.BackupSkippedSummary
import com.example.data.CategoryDoc
import com.example.data.CategoryType
import com.example.data.DompetSnapshot
import com.example.data.InterestPeriod
import com.example.data.RecurringDoc
import com.example.data.RecurringFrequency
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.data.UserSettings
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

object DompetEngine {
    const val SCHEMA_VERSION = 3L
    const val MINOR_UNIT = 100L
    const val MAX_DAILY_ITER = 366
    const val MAX_AMOUNT = 9_000_000_000_000_000L
    const val TAX_THRESHOLD_SEN = 7_500_000L * MINOR_UNIT
    const val MAX_BACKUP_ITEMS = 25_000
    const val MAX_INSTALLMENTS = 600L

    private val maxWholeRupiah = MAX_AMOUNT / MINOR_UNIT
    private val minAmountBd = BigDecimal.valueOf(-MAX_AMOUNT)
    private val maxAmountBd = BigDecimal.valueOf(MAX_AMOUNT)
    private val minorUnitBd = BigDecimal.valueOf(MINOR_UNIT)
    private val taxRateBd = BigDecimal.valueOf(20)
    private val hundredBd = BigDecimal.valueOf(100)

    private val idLocale = Locale.forLanguageTag("id-ID")
    private val dateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val monthRegex = Regex("^\\d{4}-\\d{2}$")
    private val formulaTriggerChars = charArrayOf('=', '+', '-', '@', '|', '＝', '＋', '－', '＠')

    private val indonesianMonths = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )

    private val indonesianShortMonths = listOf(
        "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
        "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    )

    private val indonesianWeekdays = listOf(
        "Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu"
    )

    data class SystemCategoryDef(val id: String, val name: String, val type: CategoryType)

    val systemCategoryDefs = listOf(
        SystemCategoryDef("sys-out-biaya-admin", "Biaya Admin", CategoryType.OUT),
        SystemCategoryDef("sys-in-bunga-bank", "Bunga Bank", CategoryType.IN),
        SystemCategoryDef("sys-in-penyesuaian-masuk", "Penyesuaian Masuk", CategoryType.IN),
        SystemCategoryDef("sys-out-penyesuaian-keluar", "Penyesuaian Keluar", CategoryType.OUT),
    )

    val starterCategoryDefs = listOf(
        CategoryDoc(id = "c-gaji", name = "Gaji", type = CategoryType.IN.wireValue, systemCategory = false),
        CategoryDoc(id = "c-bonus", name = "Bonus", type = CategoryType.IN.wireValue, systemCategory = false),
        CategoryDoc(id = "c-makan", name = "Makan", type = CategoryType.OUT.wireValue, systemCategory = false),
        CategoryDoc(id = "c-trans", name = "Transport", type = CategoryType.OUT.wireValue, systemCategory = false),
        CategoryDoc(id = "c-belanja", name = "Belanja", type = CategoryType.OUT.wireValue, systemCategory = false),
    )

    fun nowIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    fun localDate(date: Date = Date()): String {
        val cal = Calendar.getInstance().apply { time = date }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun localMonth(date: Date = Date()): String = localDate(date).take(7)

    fun monthName(monthKey: String): String {
        val m = monthKey.drop(5).take(2).toIntOrNull() ?: return monthKey
        return indonesianMonths.getOrNull(m - 1) ?: monthKey
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    /** Civil-date Julian Day Number; immune to DST and timezone shifts on all API levels. */
    private fun civilEpochDay(year: Int, month: Int, day: Int): Long {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return day + (153L * m + 2) / 5 + 365L * y + y / 4 - y / 100 + y / 400 - 32045L
    }

    fun parseLocalDate(dateStr: String): Calendar {
        val valid = isValidDate(dateStr)
        val parts = if (valid) dateStr.split("-") else localDate().split("-")
        val y = parts[0].toInt()
        val m = parts[1].toInt() - 1
        val d = parts[2].toInt()
        return Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(y, m, d, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun addDays(dateStr: String, days: Int): String {
        val cal = parseLocalDate(dateStr)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return localDate(cal.time)
    }

    fun nextMonthStr(monthStr: String): String {
        val valid = isValidMonth(monthStr)
        val parts = if (valid) monthStr.split("-") else localMonth().split("-")
        val y = parts[0].toInt()
        val m = parts[1].toInt()
        val cal = Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(y, m, 1) // 0-indexed, so m advances by 1 month
        }
        return localMonth(cal.time)
    }

    fun addMonthsClamped(dateStr: String, months: Int): String {
        val valid = isValidDate(dateStr)
        val parts = if (valid) dateStr.split("-") else localDate().split("-")
        val y = parts[0].toInt()
        val m = parts[1].toInt() - 1
        val d = parts[2].toInt()
        val target = Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(y, m, 1)
            add(Calendar.MONTH, months)
        }
        val lastDay = target.getActualMaximum(Calendar.DAY_OF_MONTH)
        target.set(Calendar.DAY_OF_MONTH, minOf(d, lastDay))
        return localDate(target.time)
    }

    fun nextRecurringDate(dateStr: String, freq: RecurringFrequency): String = when (freq) {
        RecurringFrequency.DAILY -> addDays(dateStr, 1)
        RecurringFrequency.WEEKLY -> addDays(dateStr, 7)
        RecurringFrequency.MONTHLY -> addMonthsClamped(dateStr, 1)
    }

    fun isValidDate(dateStr: String): Boolean {
        if (!dateRegex.matches(dateStr)) return false
        val y = dateStr.substring(0, 4).toIntOrNull() ?: return false
        val m = dateStr.substring(5, 7).toIntOrNull() ?: return false
        val d = dateStr.substring(8, 10).toIntOrNull() ?: return false
        return y in 1900..2100 && m in 1..12 && d in 1..daysInMonth(y, m)
    }

    fun isValidMonth(monthStr: String): Boolean {
        if (!monthRegex.matches(monthStr)) return false
        val y = monthStr.substring(0, 4).toIntOrNull() ?: return false
        val m = monthStr.substring(5, 7).toIntOrNull() ?: return false
        return y in 1900..2100 && m in 1..12
    }

    fun sanitizeInterestRate(rate: Double): Double =
        if (rate.isFinite()) rate.coerceIn(0.0, 100.0) else 0.0

    fun scaleToMinorUnits(wholeAmount: Long): Long =
        BigDecimal.valueOf(wholeAmount)
            .multiply(minorUnitBd)
            .coerceIn(minAmountBd, maxAmountBd)
            .longValueExact()

    fun effectiveRateFromAnnual(annualPercent: Double, period: InterestPeriod): Double {
        val cleanAnnual = sanitizeInterestRate(annualPercent)
        if (cleanAnnual <= 0.0) return 0.0
        val usesDaily = period == InterestPeriod.DAILY || period == InterestPeriod.DAILY_MONTHLY_28
        val divisor = if (usesDaily) BigDecimal(365) else BigDecimal(12)
        return BigDecimal.valueOf(cleanAnnual)
            .divide(divisor, 6, RoundingMode.HALF_UP)
            .toDouble()
            .coerceIn(0.0, 100.0)
    }

    fun annualEquivalentPercent(effectiveRate: Double, period: InterestPeriod): Double {
        val cleanRate = sanitizeInterestRate(effectiveRate)
        if (cleanRate <= 0.0) return 0.0
        val usesDaily = period == InterestPeriod.DAILY || period == InterestPeriod.DAILY_MONTHLY_28
        val multiplier = if (usesDaily) BigDecimal(365) else BigDecimal(12)
        return BigDecimal.valueOf(cleanRate)
            .multiply(multiplier)
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun formatInterestRateShort(rate: Double): String {
        val clean = sanitizeInterestRate(rate)
        if (clean == 0.0) return "0"
        val bd = BigDecimal.valueOf(clean).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString().replace('.', ',')
    }

    fun computeInterestAmount(balance: Long, ratePercent: Double): Long {
        val cleanRate = sanitizeInterestRate(ratePercent)
        if (balance <= 0L || cleanRate <= 0.0) return 0L
        return try {
            val interest = BigDecimal.valueOf(balance)
                .multiply(BigDecimal.valueOf(cleanRate))
                .divide(hundredBd, 0, RoundingMode.HALF_UP)
            interest.longValueExact().coerceIn(0L, MAX_AMOUNT)
        } catch (_: ArithmeticException) {
            MAX_AMOUNT
        }
    }

    /** PP 131/2000 jo. PP 123/2015: 20% PPh Final when balance exceeds Rp7.500.000. */
    fun computeWithholdingTax(grossInterestSen: Long, balanceSen: Long, taxWithheld: Boolean): Long {
        if (!taxWithheld || grossInterestSen <= 0L || balanceSen <= TAX_THRESHOLD_SEN) return 0L
        return try {
            BigDecimal.valueOf(grossInterestSen)
                .multiply(taxRateBd)
                .divide(hundredBd, 0, RoundingMode.HALF_UP)
                .longValueExact()
                .coerceIn(0L, grossInterestSen)
        } catch (_: ArithmeticException) {
            0L
        }
    }

    private fun absDigits(amount: Long): String =
        if (amount == Long.MIN_VALUE) "9223372036854775808" else abs(amount).toString()

    private fun splitMinorDigits(amountSen: Long): Pair<String, String> {
        val padded = absDigits(amountSen).padStart(3, '0')
        val whole = padded.dropLast(2)
        val sen = padded.takeLast(2)
        return whole to sen
    }

    private fun groupThousands(digits: String): String =
        digits.reversed().chunked(3).joinToString(".").reversed()

    fun formatRupiah(amountSen: Long, showDecimals: Boolean = false): String {
        val neg = amountSen < 0
        val (whole, sen) = splitMinorDigits(amountSen)
        val formattedWhole = groupThousands(whole)
        val dec = if (showDecimals || sen != "00") ",$sen" else ""
        return (if (neg) "-" else "") + "Rp" + formattedWhole + dec
    }

    fun formatPlainNumber(amountSen: Long, showDecimals: Boolean = false): String {
        val neg = amountSen < 0
        val (whole, sen) = splitMinorDigits(amountSen)
        val formattedWhole = groupThousands(whole)
        val dec = if (showDecimals || sen != "00") ",$sen" else ""
        return (if (neg) "-" else "") + formattedWhole + dec
    }

    /** Formats a stored sen value for text input fields without forcing trailing ",00". */
    fun formatInputFromMinor(amountSen: Long): String = formatPlainNumber(amountSen, showDecimals = false)

    /** Formats a stored sen value as a spreadsheet-friendly decimal string using ".". */
    fun formatCsvAmount(amountSen: Long): String {
        val neg = amountSen < 0
        val (whole, sen) = splitMinorDigits(amountSen)
        return if (sen == "00") {
            (if (neg) "-" else "") + whole
        } else {
            (if (neg) "-" else "") + "$whole.$sen"
        }
    }

    fun parseRupiahInput(input: String?, allowNegative: Boolean = false): Long {
        if (input.isNullOrBlank()) return 0L
        val trimmed = input.trim()
        val neg = allowNegative && trimmed.startsWith("-")
        val parts = trimmed.split(',', limit = 2)
        val wholeDigits = parts[0].filter { it.isDigit() }
        val senDigits = if (parts.size == 2) {
            parts[1].filter { it.isDigit() }.take(2).padEnd(2, '0')
        } else "00"
        if (wholeDigits.isEmpty() && senDigits == "00") return 0L
        val wholeBd = if (wholeDigits.isEmpty()) BigDecimal.ZERO else try {
            BigDecimal(wholeDigits)
        } catch (_: NumberFormatException) {
            BigDecimal.valueOf(maxWholeRupiah)
        }
        val senBd = BigDecimal(senDigits.toInt())
        val totalSen = wholeBd.multiply(minorUnitBd).add(senBd).coerceAtMost(maxAmountBd).longValueExact()
        return if (neg) -totalSen else totalSen
    }

    fun formatMoneyTyping(raw: String, allowNegative: Boolean = false): String {
        val trimmed = raw.trim()
        val isNeg = allowNegative && trimmed.startsWith("-")
        val hasComma = trimmed.contains(',')
        if (hasComma) {
            val parts = trimmed.split(',', limit = 2)
            val wholeDigits = parts[0].filter { it.isDigit() }
            val fracDigits = parts[1].filter { it.isDigit() }.take(2)
            val cleanWhole = if (wholeDigits.isEmpty()) {
                "0"
            } else {
                val capped = (wholeDigits.toLongOrNull() ?: maxWholeRupiah).coerceAtMost(maxWholeRupiah)
                groupThousands(capped.toString())
            }
            return (if (isNeg) "-" else "") + cleanWhole + "," + fracDigits
        }
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return if (isNeg) "-" else ""
        val capped = (digits.toLongOrNull() ?: maxWholeRupiah).coerceAtMost(maxWholeRupiah)
        return (if (isNeg) "-" else "") + groupThousands(capped.toString())
    }

    fun parseDecimalIndonesian(input: String?): Double {
        if (input.isNullOrBlank()) return 0.0
        val normalized = input.trim().replace(',', '.').filter { it.isDigit() || it == '.' }
        val value = normalized.toDoubleOrNull() ?: return 0.0
        return sanitizeInterestRate(value)
    }

    fun formatDateLabel(dateStr: String, todayStr: String = localDate()): String {
        if (!isValidDate(dateStr) || !isValidDate(todayStr)) return dateStr
        val ty = dateStr.substring(0, 4).toInt()
        val tm = dateStr.substring(5, 7).toInt()
        val td = dateStr.substring(8, 10).toInt()
        val cy = todayStr.substring(0, 4).toInt()
        val cm = todayStr.substring(5, 7).toInt()
        val cd = todayStr.substring(8, 10).toInt()
        val diffDays = civilEpochDay(cy, cm, cd) - civilEpochDay(ty, tm, td)
        return when {
            diffDays == 0L -> "Hari ini"
            diffDays == 1L -> "Kemarin"
            diffDays in 2L..6L -> {
                val target = parseLocalDate(dateStr)
                indonesianWeekdays[target.get(Calendar.DAY_OF_WEEK) - 1]
            }
            else -> "$td ${indonesianShortMonths[tm - 1]} $ty"
        }
    }

    fun sortTxDesc(list: List<TransactionDoc>): List<TransactionDoc> =
        list.sortedWith(
            compareByDescending<TransactionDoc> { it.date }
                .thenByDescending { it.createdAtIso }
                .thenByDescending { it.id }
        )

    fun computeAccountBalance(
        account: AccountDoc,
        transactions: List<TransactionDoc>,
        asOfDate: String? = null,
    ): Long {
        var bal = account.initialBalance
        for (t in transactions) {
            if (asOfDate != null && t.date > asOfDate) continue
            when (t.transactionType) {
                TransactionType.IN -> if (t.accountId == account.id) bal += t.amount
                TransactionType.OUT -> if (t.accountId == account.id) bal -= t.amount
                TransactionType.TRANSFER -> {
                    val fee = t.fee ?: 0L
                    if (t.fromAccountId == account.id) bal -= (t.amount + fee)
                    if (t.toAccountId == account.id) bal += t.amount
                }
            }
        }
        return bal
    }

    fun computeBalances(
        accounts: List<AccountDoc>,
        transactions: List<TransactionDoc>,
    ): Map<String, Long> {
        val map = LinkedHashMap<String, Long>(accounts.size)
        for (a in accounts) {
            map[a.id] = a.initialBalance
        }
        for (t in transactions) {
            when (t.transactionType) {
                TransactionType.IN -> t.accountId?.let { id ->
                    if (id in map) map[id] = (map[id] ?: 0L) + t.amount
                }
                TransactionType.OUT -> t.accountId?.let { id ->
                    if (id in map) map[id] = (map[id] ?: 0L) - t.amount
                }
                TransactionType.TRANSFER -> {
                    val fee = t.fee ?: 0L
                    t.fromAccountId?.let { id ->
                        if (id in map) map[id] = (map[id] ?: 0L) - (t.amount + fee)
                    }
                    t.toAccountId?.let { id ->
                        if (id in map) map[id] = (map[id] ?: 0L) + t.amount
                    }
                }
            }
        }
        return map
    }

    fun affectedAccountIds(tx: TransactionDoc): Set<String> = when (tx.transactionType) {
        TransactionType.IN, TransactionType.OUT -> setOfNotNull(tx.accountId)
        TransactionType.TRANSFER -> setOfNotNull(tx.fromAccountId, tx.toAccountId)
    }

    fun validateTransaction(
        tx: TransactionDoc,
        accounts: List<AccountDoc>,
        categories: List<CategoryDoc>,
        allowArchived: Boolean = false,
    ): List<String> {
        val errs = mutableListOf<String>()
        if (tx.amount !in 1L..MAX_AMOUNT) errs += "Jumlah harus lebih dari Rp0,00 dan maksimal ${formatRupiah(MAX_AMOUNT)}"
        if (!isValidDate(tx.date)) errs += "Tanggal tidak valid"
        if (tx.note.length > 200) errs += "Catatan maksimal 200 karakter"

        when (tx.transactionType) {
            TransactionType.IN, TransactionType.OUT -> {
                val acc = accounts.firstOrNull { it.id == tx.accountId }
                val cat = categories.firstOrNull { it.id == tx.categoryId }
                if (acc == null) errs += "Akun tidak ditemukan"
                else if (!allowArchived && acc.archived) errs += "Akun diarsipkan"
                if (cat == null) errs += "Kategori tidak ditemukan"
                else if (cat.type != tx.type) errs += "Kategori tidak sesuai tipe transaksi"
            }
            TransactionType.TRANSFER -> {
                val from = accounts.firstOrNull { it.id == tx.fromAccountId }
                val to = accounts.firstOrNull { it.id == tx.toAccountId }
                val fee = tx.fee ?: 0L
                if (from == null) errs += "Akun sumber tidak ditemukan"
                if (to == null) errs += "Akun tujuan tidak ditemukan"
                if (tx.fromAccountId != null && tx.fromAccountId == tx.toAccountId) {
                    errs += "Akun sumber dan tujuan tidak boleh sama"
                }
                if (fee !in 0L..MAX_AMOUNT) errs += "Biaya transfer tidak valid"
                if (!allowArchived) {
                    if (from?.archived == true) errs += "Akun sumber diarsipkan"
                    if (to?.archived == true) errs += "Akun tujuan diarsipkan"
                }
            }
        }
        return errs
    }

    fun findNegativeAccount(
        accounts: List<AccountDoc>,
        transactions: List<TransactionDoc>,
        allowNegative: Boolean,
        touchedAccountIds: Set<String>,
    ): AccountDoc? {
        if (allowNegative) return null
        val balances = computeBalances(accounts, transactions)
        for (accId in touchedAccountIds) {
            val acc = accounts.firstOrNull { it.id == accId } ?: continue
            if (acc.archived) continue
            if ((balances[accId] ?: 0L) < 0L) return acc
        }
        return null
    }

    fun monthlyInsightNote(inSum: Long, outSum: Long): String = when {
        inSum == 0L && outSum == 0L -> "Belum ada pemasukan atau pengeluaran bulan ini."
        inSum == 0L -> "Belum ada pemasukan bulan ini."
        outSum > inSum -> "Pengeluaran melebihi pemasukan ${formatRupiah(outSum - inSum)}."
        else -> {
            var pct = ((outSum.toDouble() / inSum.toDouble()) * 100.0).roundToLong().toInt()
            if (pct == 100 && outSum < inSum) pct = 99
            val used = if (outSum > 0L && pct == 0) "kurang dari 1%" else "$pct%"
            "Sisa bulan ini ${formatRupiah(inSum - outSum)}. Terpakai $used dari pemasukan."
        }
    }

    fun csvEscape(value: String?): String {
        var s = value ?: ""
        val trimmed = s.trimStart(' ', '\t', '\r', '\n')
        val needsPrefix = (s.isNotEmpty() && (s[0] == '\t' || s[0] == '\r')) ||
            (trimmed.isNotEmpty() && trimmed[0] in formulaTriggerChars)
        if (needsPrefix) {
            s = "'$s"
        }
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            return "\"" + s.replace("\"", "\"\"") + "\""
        }
        return s
    }

    fun buildCsv(snapshot: DompetSnapshot): String {
        val sb = StringBuilder()
        sb.append("Tanggal,Tipe,Kategori,Akun,Jumlah,Biaya,Catatan\r\n")
        val accMap = snapshot.accounts.associateBy { it.id }
        val catMap = snapshot.categories.associateBy { it.id }
        val sorted = snapshot.transactions.sortedBy { it.date }
        for (t in sorted) {
            val row = if (t.transactionType == TransactionType.TRANSFER) {
                val from = accMap[t.fromAccountId]?.name ?: "?"
                val to = accMap[t.toAccountId]?.name ?: "?"
                listOf(t.date, "transfer", "", "$from -> $to", formatCsvAmount(t.amount), formatCsvAmount(t.fee ?: 0L), t.note)
            } else {
                val cat = catMap[t.categoryId]?.name ?: ""
                val acc = accMap[t.accountId]?.name ?: ""
                listOf(t.date, t.type, cat, acc, formatCsvAmount(t.amount), "0", t.note)
            }
            sb.append(row.joinToString(",") { csvEscape(it) }).append("\r\n")
        }
        return sb.toString()
    }

    fun buildBackupJson(snapshot: DompetSnapshot): String {
        val now = nowIso()
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)

        val accountsArr = JSONArray()
        for (a in snapshot.accounts) {
            accountsArr.put(JSONObject().apply {
                put("id", a.id)
                put("type", a.type)
                put("name", a.name)
                put("initialBalance", a.initialBalance)
                put("admin", a.adminFee)
                put("interest", a.interestRate)
                put("interestPeriod", a.interestPeriod)
                if (a.accruedInterest > 0L) put("accruedInterest", a.accruedInterest)
                if (a.taxWithheld) put("taxWithheld", true)
                put("archived", a.archived)
                if (!a.archivedAt.isNullOrBlank()) put("archivedAt", a.archivedAt)
                put("lastAdminMonth", a.lastAdminMonth)
                put("lastInterestMonth", a.lastInterestMonth)
                put("lastInterestDate", a.lastInterestDate)
            })
        }
        root.put("accounts", accountsArr)

        val catsArr = JSONArray()
        for (c in snapshot.categories) {
            catsArr.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("type", c.type)
                put("isSystem", c.systemCategory)
            })
        }
        root.put("categories", catsArr)

        val txArr = JSONArray()
        for (t in snapshot.transactions) {
            txArr.put(JSONObject().apply {
                put("id", t.id)
                put("type", t.type)
                put("amount", t.amount)
                put("date", t.date)
                put("note", t.note)
                put("createdAt", t.createdAtIso.ifBlank { now })
                if (t.adjustment) put("isAdjustment", true)
                if (!t.recurringId.isNullOrBlank()) put("recurringId", t.recurringId)
                if (t.transactionType == TransactionType.TRANSFER) {
                    put("fromAccountId", t.fromAccountId ?: "")
                    put("toAccountId", t.toAccountId ?: "")
                    put("fee", t.fee ?: 0L)
                } else {
                    put("categoryId", t.categoryId ?: "")
                    put("accountId", t.accountId ?: "")
                }
            })
        }
        root.put("transactions", txArr)

        val recArr = JSONArray()
        for (r in snapshot.recurring) {
            recArr.put(JSONObject().apply {
                put("id", r.id)
                put("frequency", r.frequency)
                put("nextDate", r.nextDate)
                put("active", r.active)
                if (!r.lastProcessed.isNullOrBlank()) put("lastProcessed", r.lastProcessed)
                if (r.totalCount != null) {
                    put("totalCount", r.totalCount)
                    put("completedCount", r.completedCount)
                }
                put("template", JSONObject().apply {
                    put("type", r.txType)
                    put("amount", r.amount)
                    put("categoryId", r.categoryId)
                    put("accountId", r.accountId)
                    put("note", r.note)
                })
            })
        }
        root.put("recurring", recArr)

        root.put("settings", JSONObject().apply {
            put("allowNegative", snapshot.settings.allowNegative)
            put("showDecimals", snapshot.settings.showDecimals)
        })
        root.put("meta", JSONObject().apply {
            put("updatedAt", now)
        })
        return root.toString(2)
    }

    fun parseAndMigrateBackupJson(jsonText: String): BackupPayload {
        val raw = JSONObject(jsonText)
        val rawAccounts = raw.optJSONArray("accounts")
            ?: throw IllegalArgumentException("Bukan file backup Dompet (accounts tidak ada)")
        val rawTx = raw.optJSONArray("transactions")
            ?: throw IllegalArgumentException("Bukan file backup Dompet (transactions tidak ada)")
        val rawCats = raw.optJSONArray("categories") ?: JSONArray()
        val rawRec = raw.optJSONArray("recurring") ?: JSONArray()

        if (rawAccounts.length() > MAX_BACKUP_ITEMS ||
            rawCats.length() > MAX_BACKUP_ITEMS ||
            rawTx.length() > MAX_BACKUP_ITEMS ||
            rawRec.length() > MAX_BACKUP_ITEMS
        ) {
            throw IllegalArgumentException("Jumlah data backup melebihi batas maksimum ($MAX_BACKUP_ITEMS)")
        }

        val schemaVersion = raw.optLong("schemaVersion", 1L)
        if (schemaVersion !in 1L..SCHEMA_VERSION) {
            throw IllegalArgumentException("Versi schema backup ($schemaVersion) tidak didukung")
        }

        val curMonth = localMonth()
        val today = localDate()
        val now = nowIso()

        var skippedCategories = 0
        var skippedAccounts = 0
        var skippedTransactions = 0
        var skippedRecurring = 0
        val skipSamples = mutableListOf<String>()
        fun recordSample(reason: String) {
            if (skipSamples.size < 4 && reason !in skipSamples) skipSamples += reason
        }

        val categories = mutableListOf<CategoryDoc>()
        val seenCatIds = mutableSetOf<String>()
        for (i in 0 until rawCats.length()) {
            val c = rawCats.optJSONObject(i)
            if (c == null) {
                skippedCategories++
                recordSample("Kategori #$i bukan objek JSON valid")
                continue
            }
            val id = sanitizeId(c.optString("id"), "cat-$i")
            if (!seenCatIds.add(id)) {
                skippedCategories++
                recordSample("Kategori duplikat ($id)")
                continue
            }
            val name = c.optString("name").trim().take(40)
            if (name.isEmpty()) {
                skippedCategories++
                recordSample("Kategori tanpa nama ($id)")
                continue
            }
            val rawType = c.optString("type")
            if (rawType != "in" && rawType != "out") {
                skippedCategories++
                recordSample("Tipe kategori tidak dikenal: $name")
                continue
            }
            val isSys = c.optBoolean("isSystem", c.optBoolean("systemCategory", false))
            categories += CategoryDoc(id = id, name = name, type = rawType, systemCategory = isSys)
        }
        for (def in systemCategoryDefs) {
            if (categories.none { it.systemCategory && it.name == def.name && it.type == def.type.wireValue }) {
                val sysId = if (def.id !in seenCatIds) def.id else sanitizeId("${def.id}-sys", def.id)
                if (seenCatIds.add(sysId)) {
                    categories += CategoryDoc(id = sysId, name = def.name, type = def.type.wireValue, systemCategory = true)
                }
            }
        }
        val categoriesById = categories.associateBy { it.id }

        val needsMinorScale = schemaVersion < SCHEMA_VERSION
        val isV1 = schemaVersion == 1L
        val accounts = mutableListOf<AccountDoc>()
        val seenAccIds = mutableSetOf<String>()
        val v1TargetBalances = mutableMapOf<String, Long>()
        for (i in 0 until rawAccounts.length()) {
            val a = rawAccounts.optJSONObject(i)
            if (a == null) {
                skippedAccounts++
                recordSample("Akun #$i bukan objek JSON valid")
                continue
            }
            val id = sanitizeId(a.optString("id"), "acc-$i")
            if (!seenAccIds.add(id)) {
                skippedAccounts++
                recordSample("Akun duplikat ($id)")
                continue
            }
            val name = a.optString("name").trim().take(60)
            if (name.isEmpty()) {
                skippedAccounts++
                recordSample("Akun tanpa nama ($id)")
                continue
            }
            val type = AccountType.fromWire(a.optString("type")).wireValue
            val initialBalance = if (isV1 && !a.has("initialBalance")) {
                v1TargetBalances[id] = scaleToMinorUnits(a.optLong("balance", 0L))
                0L
            } else {
                val rawInit = a.optLong("initialBalance", 0L)
                if (needsMinorScale) scaleToMinorUnits(rawInit) else rawInit.coerceIn(-MAX_AMOUNT, MAX_AMOUNT)
            }
            val rawAdmin = a.optLong("admin", a.optLong("adminFee", 0L))
            val adminFee = (if (needsMinorScale) scaleToMinorUnits(rawAdmin) else rawAdmin).coerceIn(0L, MAX_AMOUNT)
            val interestRate = sanitizeInterestRate(a.optDouble("interest", a.optDouble("interestRate", 0.0)))
            val period = InterestPeriod.fromWire(a.optString("interestPeriod")).wireValue
            val accruedInterest = if (needsMinorScale) 0L else a.optLong("accruedInterest", 0L).coerceIn(0L, MAX_AMOUNT)
            val taxWithheld = a.optBoolean("taxWithheld", false)
            val archived = a.optBoolean("archived", false)
            val archivedAt = a.optString("archivedAt").takeIf { it.isNotBlank() }?.take(40)
            val lastAdmin = a.optString("lastAdminMonth").takeIf { isValidMonth(it) } ?: curMonth
            val lastIntMonth = a.optString("lastInterestMonth").takeIf { isValidMonth(it) } ?: curMonth
            val lastIntDate = a.optString("lastInterestDate").takeIf { isValidDate(it) } ?: today

            accounts += AccountDoc(
                id = id,
                type = type,
                name = name,
                initialBalance = initialBalance,
                adminFee = adminFee,
                interestRate = interestRate,
                interestPeriod = period,
                accruedInterest = accruedInterest,
                taxWithheld = taxWithheld,
                archived = archived,
                archivedAt = archivedAt,
                lastAdminMonth = lastAdmin,
                lastInterestMonth = lastIntMonth,
                lastInterestDate = lastIntDate,
            )
        }
        val accountIds = accounts.map { it.id }.toSet()

        val transactions = mutableListOf<TransactionDoc>()
        val seenTxIds = mutableSetOf<String>()
        for (i in 0 until rawTx.length()) {
            val t = rawTx.optJSONObject(i)
            if (t == null) {
                skippedTransactions++
                recordSample("Transaksi #$i bukan objek JSON valid")
                continue
            }
            val id = sanitizeId(t.optString("id"), "tx-$i")
            if (!seenTxIds.add(id)) {
                skippedTransactions++
                recordSample("Transaksi duplikat ($id)")
                continue
            }
            val rawType = t.optString("type")
            if (rawType != "in" && rawType != "out" && rawType != "transfer") {
                skippedTransactions++
                recordSample("Tipe transaksi tidak dikenal ($id)")
                continue
            }
            val txType = TransactionType.fromWire(rawType)
            val rawAmt = t.optLong("amount", 0L)
            val amount = if (needsMinorScale) {
                if (rawAmt !in 1L..maxWholeRupiah) {
                    skippedTransactions++
                    recordSample("Nominal transaksi tidak valid ($id)")
                    continue
                }
                scaleToMinorUnits(rawAmt)
            } else rawAmt
            if (amount !in 1L..MAX_AMOUNT) {
                skippedTransactions++
                recordSample("Nominal transaksi tidak valid ($id)")
                continue
            }
            val date = t.optString("date").takeIf { isValidDate(it) } ?: today
            val note = t.optString("note").take(200)
            val adj = t.optBoolean("isAdjustment", t.optBoolean("adjustment", false))
            val recId = t.optString("recurringId").takeIf { it.isNotBlank() }?.let { sanitizeId(it, "rec") }
            val createdIso = t.optString("createdAtIso").ifBlank { t.optString("createdAt").ifBlank { now } }.take(40)

            transactions += if (txType == TransactionType.TRANSFER) {
                val from = sanitizeId(t.optString("fromAccountId"), "")
                val to = sanitizeId(t.optString("toAccountId"), "")
                if (from.isBlank() || to.isBlank() || from == to || from !in accountIds || to !in accountIds) {
                    skippedTransactions++
                    recordSample("Transfer tanpa akun valid ($id)")
                    continue
                }
                val rawFee = t.optLong("fee", 0L)
                val scaledFee = (if (needsMinorScale) scaleToMinorUnits(rawFee) else rawFee).coerceIn(0L, MAX_AMOUNT)
                TransactionDoc(
                    id = id,
                    type = TransactionType.TRANSFER.wireValue,
                    amount = amount,
                    date = date,
                    note = note,
                    fromAccountId = from,
                    toAccountId = to,
                    fee = scaledFee,
                    adjustment = adj,
                    recurringId = recId,
                    createdAtIso = createdIso,
                )
            } else {
                val catId = sanitizeId(t.optString("categoryId"), "")
                val accId = sanitizeId(t.optString("accountId"), "")
                val cat = categoriesById[catId]
                if (cat == null || accId !in accountIds || cat.type != txType.wireValue) {
                    skippedTransactions++
                    recordSample("Transaksi tanpa akun/kategori cocok ($id)")
                    continue
                }
                TransactionDoc(
                    id = id,
                    type = txType.wireValue,
                    amount = amount,
                    date = date,
                    note = note,
                    categoryId = catId,
                    accountId = accId,
                    adjustment = adj,
                    recurringId = recId,
                    createdAtIso = createdIso,
                )
            }
        }

        // Complete v1 balance -> initialBalance migration including transfers & fees
        val migratedAccounts = if (v1TargetBalances.isEmpty()) {
            accounts
        } else {
            val netDelta = computeBalances(accounts, transactions)
            accounts.map { acc ->
                val targetBal = v1TargetBalances[acc.id] ?: return@map acc
                val delta = netDelta[acc.id] ?: 0L
                val computedInit = (targetBal - delta).coerceIn(-MAX_AMOUNT, MAX_AMOUNT)
                acc.copy(initialBalance = computedInit)
            }
        }

        val recurring = mutableListOf<RecurringDoc>()
        val seenRecIds = mutableSetOf<String>()
        for (i in 0 until rawRec.length()) {
            val r = rawRec.optJSONObject(i)
            if (r == null) {
                skippedRecurring++
                recordSample("Jadwal berulang #$i bukan objek JSON valid")
                continue
            }
            val tpl = r.optJSONObject("template")
            val id = sanitizeId(r.optString("id"), "recur-$i")
            if (!seenRecIds.add(id)) {
                skippedRecurring++
                recordSample("Jadwal berulang duplikat ($id)")
                continue
            }
            val txTypeRaw = tpl?.optString("type") ?: r.optString("txType")
            if (txTypeRaw != "in" && txTypeRaw != "out") {
                skippedRecurring++
                recordSample("Tipe jadwal berulang tidak dikenal ($id)")
                continue
            }
            val rawRecAmt = tpl?.optLong("amount", 0L) ?: r.optLong("amount", 0L)
            val amount = if (needsMinorScale) {
                if (rawRecAmt !in 1L..maxWholeRupiah) {
                    skippedRecurring++
                    recordSample("Jadwal berulang tidak valid ($id)")
                    continue
                }
                scaleToMinorUnits(rawRecAmt)
            } else rawRecAmt
            val catId = sanitizeId(tpl?.optString("categoryId") ?: r.optString("categoryId"), "")
            val accId = sanitizeId(tpl?.optString("accountId") ?: r.optString("accountId"), "")
            val cat = categoriesById[catId]
            if (cat == null || amount !in 1L..MAX_AMOUNT || accId !in accountIds || cat.type != txTypeRaw) {
                skippedRecurring++
                recordSample("Jadwal berulang tidak valid ($id)")
                continue
            }
            val note = (tpl?.optString("note") ?: r.optString("note")).take(200)
            val freq = RecurringFrequency.fromWire(r.optString("frequency")).wireValue
            val nextDate = r.optString("nextDate").takeIf { isValidDate(it) } ?: today
            val active = r.optBoolean("active", true)
            val lastProcessed = r.optString("lastProcessed").takeIf { isValidDate(it) }
            val rawTotal = if (r.has("totalCount") && !r.isNull("totalCount")) {
                r.optLong("totalCount", -1L)
            } else null
            val totalCount = rawTotal?.takeIf { it in 1L..MAX_INSTALLMENTS }
            if (rawTotal != null && totalCount == null) {
                skippedRecurring++
                recordSample("Tenor cicilan tidak valid ($id)")
                continue
            }
            val completedCount = if (totalCount != null) {
                r.optLong("completedCount", 0L).coerceIn(0L, totalCount)
            } else 0L
            val effectiveActive = if (totalCount != null && completedCount >= totalCount) false else active

            recurring += RecurringDoc(
                id = id,
                txType = txTypeRaw,
                amount = amount,
                categoryId = catId,
                accountId = accId,
                note = note,
                frequency = freq,
                nextDate = nextDate,
                active = effectiveActive,
                lastProcessed = lastProcessed,
                totalCount = totalCount,
                completedCount = completedCount,
            )
        }

        val settingsObj = raw.optJSONObject("settings")
        val allowNegative = settingsObj?.optBoolean("allowNegative", false) ?: false
        val showDecimals = settingsObj?.optBoolean("showDecimals", false) ?: false
        return BackupPayload(
            settings = UserSettings(
                allowNegative = allowNegative,
                showDecimals = showDecimals,
                initialized = true,
                schemaVersion = SCHEMA_VERSION,
            ),
            accounts = migratedAccounts,
            categories = categories,
            transactions = transactions,
            recurring = recurring,
            migratedFrom = if (needsMinorScale) "v$schemaVersion" else null,
            skippedSummary = BackupSkippedSummary(
                categories = skippedCategories,
                accounts = skippedAccounts,
                transactions = skippedTransactions,
                recurring = skippedRecurring,
                samples = skipSamples,
            ),
        )
    }

    fun sanitizeId(raw: String?, fallback: String): String {
        val cleaned = (raw ?: "").replace(Regex("[^a-zA-Z0-9_\\-]"), "-").take(120)
        return cleaned.ifBlank { fallback }
    }

    fun sampleAccounts(nowMonth: String = localMonth(), today: String = localDate()): List<AccountDoc> = listOf(
        AccountDoc(id = "a-bca", type = "bank", name = "BCA", initialBalance = 1_000_000L * MINOR_UNIT, adminFee = 15_000L * MINOR_UNIT, lastAdminMonth = nowMonth, lastInterestMonth = nowMonth, lastInterestDate = today),
        AccountDoc(id = "a-mandiri", type = "bank", name = "Mandiri", initialBalance = 500_000L * MINOR_UNIT, adminFee = 10_000L * MINOR_UNIT, lastAdminMonth = nowMonth, lastInterestMonth = nowMonth, lastInterestDate = today),
        AccountDoc(id = "a-gopay", type = "ewallet", name = "GoPay", initialBalance = 100_000L * MINOR_UNIT, lastAdminMonth = nowMonth, lastInterestMonth = nowMonth, lastInterestDate = today),
        AccountDoc(id = "a-cash", type = "cash", name = "Dompet", initialBalance = 50_000L * MINOR_UNIT, lastAdminMonth = nowMonth, lastInterestMonth = nowMonth, lastInterestDate = today),
    )

    fun sampleTransactions(today: String = localDate(), iso: String = nowIso()): List<TransactionDoc> = listOf(
        TransactionDoc(id = "tx-1", type = "in", amount = 5_000_000L * MINOR_UNIT, categoryId = "c-gaji", accountId = "a-bca", date = addDays(today, -2), note = "Gaji", createdAtIso = iso),
        TransactionDoc(id = "tx-2", type = "out", amount = 85_000L * MINOR_UNIT, categoryId = "c-makan", accountId = "a-gopay", date = addDays(today, -1), note = "Makan siang", createdAtIso = iso),
        TransactionDoc(id = "tx-3", type = "out", amount = 150_000L * MINOR_UNIT, categoryId = "c-belanja", accountId = "a-bca", date = addDays(today, -1), note = "Belanja", createdAtIso = iso),
        TransactionDoc(id = "tx-4", type = "out", amount = 45_000L * MINOR_UNIT, categoryId = "c-trans", accountId = "a-cash", date = today, note = "Ojek", createdAtIso = iso),
    )
}
