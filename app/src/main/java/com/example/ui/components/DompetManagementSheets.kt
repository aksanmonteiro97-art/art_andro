package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountDoc
import com.example.data.AccountType
import com.example.data.CategoryType
import com.example.data.DompetSnapshot
import com.example.data.InterestPeriod
import com.example.data.RecurringDoc
import com.example.data.RecurringFrequency
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import com.example.ui.theme.LocalDompetColors
import com.example.ui.theme.LocalShowDecimals

private enum class InterestBasis(val label: String) {
    EFFECTIVE("Efektif"),
    ANNUAL_PA("% p.a."),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(
    editing: AccountDoc?,
    hasTransactions: Boolean,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        type: AccountType,
        initialBalance: Long,
        adminFee: Long,
        interestRate: Double,
        period: InterestPeriod,
        taxWithheld: Boolean,
        onError: (String) -> Unit,
    ) -> Unit,
    onOpenReconcile: (AccountDoc) -> Unit,
    onArchiveOrRestore: (AccountDoc) -> Unit,
    onDeleteRequest: (AccountDoc) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var accType by remember(editing) { mutableStateOf(editing?.accountType ?: AccountType.BANK) }
    var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var balanceText by remember(editing) {
        mutableStateOf(editing?.let { DompetEngine.formatInputFromMinor(it.initialBalance) } ?: "")
    }
    var adminText by remember(editing) {
        mutableStateOf(editing?.adminFee?.takeIf { it > 0L }?.let { DompetEngine.formatInputFromMinor(it) } ?: "")
    }
    var interestText by remember(editing) {
        mutableStateOf(
            editing?.interestRate?.takeIf { it > 0.0 }?.let { DompetEngine.formatInterestRateShort(it) } ?: ""
        )
    }
    var interestBasis by remember(editing) { mutableStateOf(InterestBasis.EFFECTIVE) }
    var interestPeriod by remember(editing) { mutableStateOf(editing?.period ?: InterestPeriod.MONTHLY) }
    var taxWithheld by remember(editing) { mutableStateOf(editing?.taxWithheld ?: false) }
    var periodExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = when {
                    editing == null -> "Akun baru"
                    editing.archived -> "Akun diarsipkan"
                    else -> "Edit akun"
                },
                style = MaterialTheme.typography.titleLarge,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = AccountType.entries
                options.forEachIndexed { i, opt ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        selected = accType == opt,
                        onClick = { accType = opt },
                        label = { Text(opt.label) },
                        modifier = Modifier.testTag("acc_type_${opt.wireValue}"),
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(60)
                    errorMessage = null
                },
                label = { Text("Nama akun") },
                placeholder = { Text("Contoh: BCA, GoPay, Dompet") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("acc_name_input"),
            )

            OutlinedTextField(
                value = balanceText,
                onValueChange = {
                    balanceText = DompetEngine.formatMoneyTyping(it, allowNegative = true)
                    errorMessage = null
                },
                label = { Text("Saldo awal (Rp)") },
                prefix = { Text("Rp ") },
                supportingText = {
                    Text(
                        if (editing == null) {
                            "Saldo sebelum mutasi apa pun. Saldo saat ini = saldo awal + seluruh mutasi."
                        } else {
                            "Saldo awal diubah → saldo sekarang dihitung ulang otomatis."
                        }
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("acc_balance_input"),
            )

            if (accType == AccountType.BANK) {
                OutlinedTextField(
                    value = adminText,
                    onValueChange = { adminText = DompetEngine.formatMoneyTyping(it) },
                    label = { Text("Biaya admin bulanan (Rp)") },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (accType == AccountType.BANK || accType == AccountType.EWALLET) {
                val showDecimals = LocalShowDecimals.current
                val rawRate = DompetEngine.parseDecimalIndonesian(interestText)
                val effectiveRate = if (interestBasis == InterestBasis.EFFECTIVE) {
                    DompetEngine.sanitizeInterestRate(rawRate)
                } else {
                    DompetEngine.effectiveRateFromAnnual(rawRate, interestPeriod)
                }
                val annualEquiv = if (interestBasis == InterestBasis.ANNUAL_PA) {
                    DompetEngine.sanitizeInterestRate(rawRate)
                } else {
                    DompetEngine.annualEquivalentPercent(effectiveRate, interestPeriod)
                }
                val periodSuffix = when (interestPeriod) {
                    InterestPeriod.DAILY -> "/hari"
                    InterestPeriod.DAILY_MONTHLY_28 -> "/hari → tgl 28"
                    InterestPeriod.MONTHLY -> "/bln"
                }
                val parsedBalance = DompetEngine.parseRupiahInput(balanceText, allowNegative = true)
                val sampleBase = if (parsedBalance > 0L) parsedBalance else 1_000_000L * DompetEngine.MINOR_UNIT
                val sampleGross = DompetEngine.computeInterestAmount(sampleBase, effectiveRate)
                val sampleTax = DompetEngine.computeWithholdingTax(sampleGross, sampleBase, taxWithheld)
                val sampleNet = (sampleGross - sampleTax).coerceAtLeast(0L)

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val basisOptions = InterestBasis.entries
                    basisOptions.forEachIndexed { idx, opt ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(idx, basisOptions.size),
                            selected = interestBasis == opt,
                            enabled = !isBusy,
                            onClick = {
                                if (interestBasis != opt) {
                                    if (rawRate > 0.0) {
                                        val converted = if (opt == InterestBasis.ANNUAL_PA) {
                                            DompetEngine.annualEquivalentPercent(rawRate, interestPeriod)
                                        } else {
                                            DompetEngine.effectiveRateFromAnnual(rawRate, interestPeriod)
                                        }
                                        interestText = DompetEngine.formatInterestRateShort(converted)
                                    }
                                    interestBasis = opt
                                }
                            },
                            label = { Text(opt.label) },
                            modifier = Modifier.testTag(
                                if (opt == InterestBasis.EFFECTIVE) "interest_basis_effective" else "interest_basis_annual"
                            ),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = interestText,
                        onValueChange = { interestText = it },
                        label = {
                            Text(
                                if (interestBasis == InterestBasis.EFFECTIVE) "Bunga efektif (%)" else "Bunga tahunan (% p.a.)"
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("acc_interest_input"),
                    )
                    ExposedDropdownMenuBox(
                        expanded = periodExpanded,
                        onExpandedChange = { if (!isBusy) periodExpanded = !periodExpanded },
                        modifier = Modifier.weight(1f),
                    ) {
                        OutlinedTextField(
                            value = interestPeriod.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Periode") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = periodExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(
                            expanded = periodExpanded,
                            onDismissRequest = { periodExpanded = false },
                        ) {
                            InterestPeriod.entries.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p.label) },
                                    onClick = {
                                        interestPeriod = p
                                        periodExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Estimasi potong PPh Final 20%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Otomatis dipotong bila saldo > Rp7.500.000 (PP 131/2000)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = taxWithheld,
                            enabled = !isBusy,
                            onCheckedChange = { taxWithheld = it },
                            modifier = Modifier.testTag("acc_tax_switch"),
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (effectiveRate > 0.0) {
                            Text(
                                text = "≈ ${DompetEngine.formatInterestRateShort(effectiveRate)}%$periodSuffix efektif (setara ${DompetEngine.formatInterestRateShort(annualEquiv)}% p.a.)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val netLabel = if (sampleTax > 0L) {
                                "${DompetEngine.formatRupiah(sampleNet, showDecimals)} bersih (PPh ${DompetEngine.formatRupiah(sampleTax, showDecimals)})"
                            } else {
                                DompetEngine.formatRupiah(sampleGross, showDecimals)
                            }
                            Text(
                                text = "Contoh bunga$periodSuffix untuk ${DompetEngine.formatRupiah(sampleBase, showDecimals)}: $netLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (interestPeriod == InterestPeriod.DAILY_MONTHLY_28) {
                                val accruedNote = editing?.takeIf {
                                    it.period == InterestPeriod.DAILY_MONTHLY_28 && it.accruedInterest > 0L
                                }?.let { " Akumulasi berjalan: ${DompetEngine.formatRupiah(it.accruedInterest, showDecimals)}." } ?: ""
                                Text(
                                    text = "Dihitung harian lalu cair 1× tiap tanggal 28 (seperti GoPay Tabungan / OVO Nabung).$accruedNote",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else if (accType == AccountType.EWALLET) {
                                Text(
                                    text = "Cocok untuk rek-wallet berbunga (mis. GoPay Tabungan, OVO Nabung). Pilih 'Harian → cair tgl 28' jika cair tiap tanggal 28.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Text(
                                text = if (accType == AccountType.EWALLET) {
                                    "Opsional untuk e-wallet/rek-wallet berbunga (mis. GoPay Tabungan, OVO Nabung). Disimpan sebagai bunga efektif per periode."
                                } else {
                                    "Disimpan sebagai bunga efektif per periode agar perhitungan otomatis tetap konsisten."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (editing != null && !editing.archived) {
                OutlinedButton(
                    onClick = { onOpenReconcile(editing) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("acc_reconcile_button"),
                ) {
                    Icon(Icons.Rounded.Balance, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rekonsiliasi saldo")
                }
            }

            if (editing != null) {
                OutlinedButton(
                    onClick = {
                        when {
                            editing.archived -> onArchiveOrRestore(editing)
                            hasTransactions -> onArchiveOrRestore(editing)
                            else -> onDeleteRequest(editing)
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (editing.archived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            editing.archived -> "Aktifkan kembali"
                            hasTransactions -> "Arsipkan akun"
                            else -> "Hapus akun"
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text("Batal")
                }
                Button(
                    onClick = {
                        val rawRate = DompetEngine.parseDecimalIndonesian(interestText)
                        val effectiveToSave = if (interestBasis == InterestBasis.ANNUAL_PA) {
                            DompetEngine.effectiveRateFromAnnual(rawRate, interestPeriod)
                        } else {
                            DompetEngine.sanitizeInterestRate(rawRate)
                        }
                        onSave(
                            name,
                            accType,
                            DompetEngine.parseRupiahInput(balanceText, allowNegative = true),
                            DompetEngine.parseRupiahInput(adminText),
                            effectiveToSave,
                            interestPeriod,
                            taxWithheld,
                        ) { err -> errorMessage = err }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("acc_save_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Simpan")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReconcileSheet(
    account: AccountDoc,
    computedBalance: Long,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onApply: (actualBalance: Long, note: String) -> Unit,
) {
    val colors = LocalDompetColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var actualText by remember(account, computedBalance) {
        mutableStateOf(DompetEngine.formatInputFromMinor(computedBalance))
    }
    var noteText by remember { mutableStateOf("") }
    val actualVal = DompetEngine.parseRupiahInput(actualText, allowNegative = true)
    val diff = try {
        Math.subtractExact(actualVal, computedBalance)
    } catch (_: ArithmeticException) {
        null
    }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Rekonsiliasi · ${account.name}", style = MaterialTheme.typography.titleLarge)

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    val showDecimals = LocalShowDecimals.current
                    Text("Saldo tercatat sistem", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        DompetEngine.formatRupiah(computedBalance, showDecimals),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            OutlinedTextField(
                value = actualText,
                onValueChange = { actualText = DompetEngine.formatMoneyTyping(it, allowNegative = true) },
                label = { Text("Saldo aktual (Rp)") },
                prefix = { Text("Rp ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Selisih", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (diff == null) {
                        Text(
                            "Di luar batas",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Selisih saldo melebihi batas perhitungan yang didukung.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        val sign = if (diff > 0L) "+" else ""
                        val showDecimals = LocalShowDecimals.current
                        Text(
                            "$sign${DompetEngine.formatRupiah(diff, showDecimals)}",
                            style = MaterialTheme.typography.titleLarge,
                            color = when {
                                diff > 0L -> colors.income
                                diff < 0L -> colors.expense
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (diff == 0L) {
                                "Sudah cocok, tidak perlu penyesuaian."
                            } else {
                                "Akan dicatat sebagai penyesuaian ${if (diff > 0L) "pemasukan" else "pengeluaran"}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(200) },
                label = { Text("Catatan") },
                placeholder = { Text("Contoh: cek mutasi bank") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text("Batal") }
                Button(
                    onClick = { onApply(actualVal, noteText) },
                    enabled = !isBusy && diff != null,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Terapkan")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategorySheet(
    initialType: CategoryType,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (name: String, type: CategoryType, onError: (String) -> Unit) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var catType by remember(initialType) { mutableStateOf(initialType) }
    var name by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Kategori baru", style = MaterialTheme.typography.titleLarge)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = CategoryType.entries
                options.forEachIndexed { i, opt ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        selected = catType == opt,
                        onClick = { catType = opt },
                        label = { Text(opt.label) },
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(40)
                    errorMessage = null
                },
                label = { Text("Nama kategori") },
                placeholder = { Text("Contoh: Gaji, Makan") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cat_name_input"),
            )

            if (errorMessage != null) {
                Text(errorMessage ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Batal")
                }
                Button(
                    onClick = { onSave(name, catType) { err -> errorMessage = err } },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("cat_save_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Simpan")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringListSheet(
    snapshot: DompetSnapshot,
    onDismiss: () -> Unit,
    onAddClick: () -> Unit,
    onDeleteRequest: (RecurringDoc) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val catMap = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }
    val accMap = remember(snapshot.accounts) { snapshot.accounts.associateBy { it.id } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Transaksi berulang", style = MaterialTheme.typography.titleLarge)

            if (snapshot.recurring.isEmpty()) {
                DompetEmptyState(
                    icon = Icons.Rounded.Repeat,
                    title = "Belum ada transaksi berulang",
                    subtitle = "Jadwalkan tagihan bulanan, langganan, atau pemasukan rutin.",
                )
            } else {
                snapshot.recurring.forEach { rule ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val showDecimals = LocalShowDecimals.current
                            Column(modifier = Modifier.weight(1f)) {
                                val cat = catMap[rule.categoryId]?.name ?: "?"
                                val typeLabel = if (rule.txType == "in") "Masuk" else "Keluar"
                                val titleSuffix = if (rule.totalCount != null) {
                                    " · Cicilan ${rule.completedCount}/${rule.totalCount}"
                                } else ""
                                Text(
                                    "$typeLabel · $cat$titleSuffix",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                val acc = accMap[rule.accountId]?.name ?: "?"
                                val scheduleText = if (rule.isCompleted) {
                                    "Lunas"
                                } else {
                                    "berikutnya ${rule.nextDate}"
                                }
                                Text(
                                    "$acc · ${rule.recurringFrequency.label} · $scheduleText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (rule.isCompleted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Text(
                                DompetEngine.formatRupiah(rule.amount, showDecimals),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            IconButton(onClick = { onDeleteRequest(rule) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Hapus jadwal berulang",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_recurring_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tambah transaksi berulang")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringAddSheet(
    snapshot: DompetSnapshot,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        type: TransactionType,
        amount: Long,
        categoryId: String,
        accountId: String,
        freq: RecurringFrequency,
        startDate: String,
        note: String,
        totalCount: Long?,
        onError: (String) -> Unit,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isInstallment by remember { mutableStateOf(false) }
    var tenorText by remember { mutableStateOf("12") }
    var txType by remember { mutableStateOf(TransactionType.OUT) }
    var amountText by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(DompetEngine.localDate()) }
    var noteText by remember { mutableStateOf("") }
    var freq by remember { mutableStateOf(RecurringFrequency.MONTHLY) }
    var freqExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val cats = remember(snapshot.categories, txType) {
        snapshot.categories.filter { it.type == txType.wireValue && !it.systemCategory }.sortedBy { it.name.lowercase() }
    }
    val accs = remember(snapshot.accounts) { snapshot.accounts.filter { !it.archived } }
    var selectedCatId by remember(cats) { mutableStateOf(cats.firstOrNull()?.id ?: "") }
    var selectedAccId by remember(accs) { mutableStateOf(accs.firstOrNull()?.id ?: "") }

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (isInstallment) "Jadwal cicilan baru" else "Transaksi berulang baru",
                style = MaterialTheme.typography.titleLarge,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf("Berulang terus", "Cicilan (tenor)")
                modes.forEachIndexed { idx, label ->
                    val selected = (idx == 1) == isInstallment
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                        selected = selected,
                        enabled = !isBusy,
                        onClick = {
                            isInstallment = idx == 1
                            if (isInstallment) txType = TransactionType.OUT
                            errorMessage = null
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag(
                            if (idx == 1) "recur_mode_installment" else "recur_mode_continuous"
                        ),
                    )
                }
            }

            if (!isInstallment) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val opts = listOf(TransactionType.OUT, TransactionType.IN)
                    opts.forEachIndexed { idx, opt ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(idx, opts.size),
                            selected = txType == opt,
                            onClick = { txType = opt },
                            label = { Text(opt.label) },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = DompetEngine.formatMoneyTyping(it)
                    errorMessage = null
                },
                label = { Text("Jumlah (Rp)") },
                prefix = { Text("Rp ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            CategoryDropdownField("Kategori", cats, selectedCatId) { selectedCatId = it }
            AccountDropdownField("Akun", accs, selectedAccId) { selectedAccId = it }

            ExposedDropdownMenuBox(
                expanded = freqExpanded,
                onExpandedChange = { freqExpanded = !freqExpanded },
            ) {
                OutlinedTextField(
                    value = freq.label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Frekuensi") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = freqExpanded) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = freqExpanded, onDismissRequest = { freqExpanded = false }) {
                    RecurringFrequency.entries.forEach { f ->
                        DropdownMenuItem(
                            text = { Text(f.label) },
                            onClick = {
                                freq = f
                                freqExpanded = false
                            },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = startDate,
                onValueChange = {},
                readOnly = true,
                label = { Text("Tanggal mulai") },
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = "Pilih tanggal mulai")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(200) },
                label = { Text("Catatan") },
                placeholder = { Text("Contoh: Langganan musik") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (isInstallment) {
                val parsedTenor = tenorText.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val parsedAmt = DompetEngine.parseRupiahInput(amountText)
                val showDecimals = LocalShowDecimals.current
                val totalPay = if (parsedAmt > 0L && parsedTenor in 1L..DompetEngine.MAX_INSTALLMENTS) {
                    try {
                        Math.multiplyExact(parsedAmt, parsedTenor)
                    } catch (_: ArithmeticException) {
                        null
                    }
                } else null
                OutlinedTextField(
                    value = tenorText,
                    onValueChange = {
                        tenorText = it.filter { ch -> ch.isDigit() }.take(3)
                        errorMessage = null
                    },
                    label = { Text("Jumlah cicilan (kali)") },
                    placeholder = { Text("Contoh: 12") },
                    supportingText = {
                        val preview = if (totalPay != null) {
                            "Otomatis berhenti setelah ${parsedTenor}× bayar · Total ${DompetEngine.formatRupiah(totalPay, showDecimals)}"
                        } else {
                            "Berhenti otomatis saat lunas (1–${DompetEngine.MAX_INSTALLMENTS} kali). Cocok untuk KTA, kartu kredit, KPR."
                        }
                        Text(preview)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("recur_tenor_input"),
                )
            }

            if (errorMessage != null) {
                Text(errorMessage ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Batal")
                }
                Button(
                    onClick = {
                        val totalCount = if (isInstallment) {
                            tenorText.filter { it.isDigit() }.toLongOrNull() ?: 0L
                        } else null
                        if (isInstallment && (totalCount == null || totalCount !in 1L..DompetEngine.MAX_INSTALLMENTS)) {
                            errorMessage = "Masukkan tenor cicilan antara 1 dan ${DompetEngine.MAX_INSTALLMENTS} kali"
                            return@Button
                        }
                        onSave(
                            txType,
                            DompetEngine.parseRupiahInput(amountText),
                            selectedCatId,
                            selectedAccId,
                            freq,
                            startDate,
                            noteText,
                            totalCount,
                        ) { err -> errorMessage = err }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Simpan")
                }
            }
        }
    }

    if (showDatePicker) {
        DompetDatePickerDialog(
            initialDateStr = startDate,
            onConfirm = {
                startDate = it
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    allowNegative: Boolean,
    showDecimals: Boolean,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onToggleAllowNegative: () -> Unit,
    onToggleShowDecimals: () -> Unit,
    onBackupJson: () -> Unit,
    onRestoreJson: () -> Unit,
    onExportCsv: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = { if (!isBusy) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Pengaturan", style = MaterialTheme.typography.titleLarge)

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Izinkan saldo negatif", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Transaksi yang membuat saldo minus tetap diterima",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = allowNegative,
                        enabled = !isBusy,
                        onCheckedChange = { onToggleAllowNegative() },
                        modifier = Modifier.testTag("allow_negative_switch"),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tampilkan 2 desimal (,00)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Format saldo seperti rekening koran (mis. Rp1.000.000,00)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = showDecimals,
                        enabled = !isBusy,
                        onCheckedChange = { onToggleShowDecimals() },
                        modifier = Modifier.testTag("show_decimals_switch"),
                    )
                }
            }

            SettingsMenuRow(
                icon = Icons.Rounded.Download,
                title = "Backup data",
                subtitle = "Unduh semua data sebagai file JSON",
                enabled = !isBusy,
                onClick = onBackupJson,
                testTag = "backup_json_button",
            )
            SettingsMenuRow(
                icon = Icons.Rounded.Upload,
                title = "Restore data",
                subtitle = "Pratinjau & muat data dari file JSON (v1–v3)",
                enabled = !isBusy,
                onClick = onRestoreJson,
                testTag = "restore_json_button",
            )
            SettingsMenuRow(
                icon = Icons.Rounded.TableChart,
                title = "Ekspor CSV",
                subtitle = "Transaksi dalam format CSV",
                enabled = !isBusy,
                onClick = onExportCsv,
                testTag = "export_csv_button",
            )

            Spacer(modifier = Modifier.height(4.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OfflinePin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mode Lokal (100% Offline)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Data disimpan di perangkat ini (SQLite/Room) tanpa perlu login. Gunakan Backup JSON untuk pindah HP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                text = "Dompet v3 · Offline Room · schema v3 (sen)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (enabled) 1f else 0.6f),
        tonalElevation = if (enabled) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
