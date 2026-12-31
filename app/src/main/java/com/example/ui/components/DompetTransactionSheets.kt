package com.example.ui.components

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
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountDoc
import com.example.data.CategoryDoc
import com.example.data.DompetSnapshot
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionSheet(
    snapshot: DompetSnapshot,
    editing: TransactionDoc?,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        type: TransactionType,
        amount: Long,
        date: String,
        note: String,
        categoryId: String?,
        accountId: String?,
        fromAccountId: String?,
        toAccountId: String?,
        fee: Long,
        onError: (String) -> Unit,
    ) -> Unit,
    onDeleteRequest: (TransactionDoc) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var txType by remember(editing) { mutableStateOf(editing?.transactionType ?: TransactionType.OUT) }
    var amountText by remember(editing) {
        mutableStateOf(if (editing != null) DompetEngine.formatInputFromMinor(editing.amount) else "")
    }
    var feeText by remember(editing) {
        mutableStateOf(
            if (editing?.transactionType == TransactionType.TRANSFER && (editing.fee ?: 0L) > 0L) {
                DompetEngine.formatInputFromMinor(editing.fee ?: 0L)
            } else ""
        )
    }
    var dateText by remember(editing) { mutableStateOf(editing?.date?.ifBlank { DompetEngine.localDate() } ?: DompetEngine.localDate()) }
    var noteText by remember(editing) { mutableStateOf(editing?.note ?: "") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val allowedArchivedIds = remember(editing) {
        editing?.let { DompetEngine.affectedAccountIds(it) } ?: emptySet()
    }
    val pickableAccounts = remember(snapshot.accounts, allowedArchivedIds) {
        snapshot.accounts.filter { !it.archived || it.id in allowedArchivedIds }
    }
    val editingSysCatId = remember(editing, snapshot.categories, txType) {
        if (editing != null && editing.transactionType == txType) {
            snapshot.categories.firstOrNull { it.id == editing.categoryId && it.systemCategory }?.id
        } else null
    }
    val pickableCategories = remember(snapshot.categories, txType, editingSysCatId) {
        snapshot.categories.filter {
            it.type == txType.wireValue && (!it.systemCategory || it.id == editingSysCatId)
        }.sortedBy { it.name.lowercase() }
    }

    var selectedCatId by remember(editing, txType, pickableCategories) {
        val candidate = editing?.categoryId?.takeIf { id -> pickableCategories.any { it.id == id } }
        mutableStateOf(candidate ?: pickableCategories.firstOrNull()?.id ?: "")
    }
    var selectedAccId by remember(editing, pickableAccounts) {
        val candidate = editing?.accountId?.takeIf { id -> pickableAccounts.any { it.id == id } }
        mutableStateOf(candidate ?: pickableAccounts.firstOrNull()?.id ?: "")
    }
    var selectedFromId by remember(editing, pickableAccounts) {
        val candidate = editing?.fromAccountId?.takeIf { id -> pickableAccounts.any { it.id == id } }
        mutableStateOf(candidate ?: pickableAccounts.firstOrNull()?.id ?: "")
    }
    var selectedToId by remember(editing, pickableAccounts) {
        val candidate = editing?.toAccountId?.takeIf { id -> pickableAccounts.any { it.id == id } }
        mutableStateOf(candidate ?: pickableAccounts.getOrNull(1)?.id ?: pickableAccounts.firstOrNull()?.id ?: "")
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
    ) {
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
                text = if (editing == null) "Transaksi baru" else "Edit transaksi",
                style = MaterialTheme.typography.titleLarge,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(TransactionType.OUT, TransactionType.IN, TransactionType.TRANSFER)
                options.forEachIndexed { idx, opt ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                        selected = txType == opt,
                        onClick = {
                            txType = opt
                            errorMessage = null
                        },
                        label = { Text(opt.label) },
                        modifier = Modifier.testTag("tx_type_${opt.wireValue}"),
                    )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tx_amount_input"),
            )

            if (txType == TransactionType.TRANSFER) {
                AccountDropdownField(
                    label = "Dari akun",
                    accounts = pickableAccounts,
                    selectedId = selectedFromId,
                    onSelect = {
                        selectedFromId = it
                        errorMessage = null
                    },
                )
                AccountDropdownField(
                    label = "Ke akun",
                    accounts = pickableAccounts,
                    selectedId = selectedToId,
                    onSelect = {
                        selectedToId = it
                        errorMessage = null
                    },
                )
                OutlinedTextField(
                    value = feeText,
                    onValueChange = {
                        feeText = DompetEngine.formatMoneyTyping(it)
                        errorMessage = null
                    },
                    label = { Text("Biaya transfer (opsional)") },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                CategoryDropdownField(
                    label = "Kategori",
                    categories = pickableCategories,
                    selectedId = selectedCatId,
                    onSelect = {
                        selectedCatId = it
                        errorMessage = null
                    },
                )
                AccountDropdownField(
                    label = "Akun",
                    accounts = pickableAccounts,
                    selectedId = selectedAccId,
                    onSelect = {
                        selectedAccId = it
                        errorMessage = null
                    },
                )
            }

            OutlinedTextField(
                value = dateText,
                onValueChange = {},
                readOnly = true,
                label = { Text("Tanggal") },
                supportingText = { Text(DompetEngine.formatDateLabel(dateText)) },
                trailingIcon = {
                    androidx.compose.material3.IconButton(onClick = { showDatePicker = true }) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = "Pilih tanggal")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(200) },
                label = { Text("Catatan (opsional)") },
                placeholder = { Text("Tambahkan catatan") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tx_note_input"),
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (editing != null) {
                OutlinedButton(
                    onClick = { onDeleteRequest(editing) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tx_delete_button"),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hapus transaksi")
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
                        val amt = DompetEngine.parseRupiahInput(amountText)
                        val fee = DompetEngine.parseRupiahInput(feeText)
                        onSave(
                            txType,
                            amt,
                            dateText,
                            noteText,
                            if (txType != TransactionType.TRANSFER) selectedCatId.ifBlank { null } else null,
                            if (txType != TransactionType.TRANSFER) selectedAccId.ifBlank { null } else null,
                            if (txType == TransactionType.TRANSFER) selectedFromId.ifBlank { null } else null,
                            if (txType == TransactionType.TRANSFER) selectedToId.ifBlank { null } else null,
                            fee,
                        ) { err -> errorMessage = err }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tx_save_button"),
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
            initialDateStr = dateText,
            onConfirm = { picked ->
                dateText = picked
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DompetDatePickerDialog(
    initialDateStr: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMillis = remember(initialDateStr) {
        if (DompetEngine.isValidDate(initialDateStr)) {
            DompetEngine.parseLocalDate(initialDateStr).timeInMillis + 43_200_000L
        } else System.currentTimeMillis()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    onConfirm(DompetEngine.localDate(Date(millis)))
                } else {
                    onDismiss()
                }
            }) { Text("Pilih") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDropdownField(
    label: String,
    accounts: List<AccountDoc>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedAcc = accounts.firstOrNull { it.id == selectedId }
    val displayText = selectedAcc?.let { if (it.archived) "${it.name} (arsip)" else it.name }
        ?: "— Tidak ada akun —"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (accounts.isNotEmpty()) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            accounts.forEach { acc ->
                DropdownMenuItem(
                    text = { Text(if (acc.archived) "${acc.name} (arsip)" else acc.name) },
                    onClick = {
                        onSelect(acc.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDropdownField(
    label: String,
    categories: List<CategoryDoc>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedCat = categories.firstOrNull { it.id == selectedId }
    val displayText = selectedCat?.let { if (it.systemCategory) "${it.name} (sistem)" else it.name }
        ?: "— Belum ada kategori —"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (categories.isNotEmpty()) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            categories.forEach { cat ->
                DropdownMenuItem(
                    text = { Text(if (cat.systemCategory) "${cat.name} (sistem)" else cat.name) },
                    onClick = {
                        onSelect(cat.id)
                        expanded = false
                    },
                )
            }
        }
    }
}
