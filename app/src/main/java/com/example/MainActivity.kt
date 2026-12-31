package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AccountDoc
import com.example.data.AppTab
import com.example.data.BackupPayload
import com.example.data.CategoryDoc
import com.example.data.CategoryType
import com.example.data.LocalDompetRepository
import com.example.data.RecurringDoc
import com.example.data.TransactionDoc
import com.example.data.UiState
import com.example.data.local.DompetDatabase
import com.example.domain.DompetEngine
import com.example.ui.DompetViewModel
import com.example.ui.components.AccountSheet
import com.example.ui.components.CategorySheet
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.ReconcileSheet
import com.example.ui.components.RecurringAddSheet
import com.example.ui.components.RecurringListSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.components.TransactionSheet
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SummaryScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.theme.DompetTheme
import com.example.ui.theme.LocalShowDecimals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

private fun readUtf8WithLimit(input: InputStream, maxBytes: Int): String {
    val buffer = ByteArray(8192)
    val output = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("Ukuran file backup melebihi batas 5 MB")
        }
        output.write(buffer, 0, read)
    }
    return output.toString(Charsets.UTF_8.name())
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DompetTheme {
                DompetAppShell()
            }
        }
    }
}

private data class PendingConfirm(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val isDestructive: Boolean = true,
    val detailContent: (@Composable () -> Unit)? = null,
    val onConfirm: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DompetAppShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val viewModel: DompetViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = DompetDatabase.getInstance(app).dompetDao()
                DompetViewModel(LocalDompetRepository(dao))
            }
        },
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val txFilter by viewModel.txFilter.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.text,
                actionLabel = event.actionLabel,
                duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                event.onAction?.invoke()
            }
        }
    }

    // Back navigation returns to Ringkasan from secondary tabs
    BackHandler(enabled = selectedTab != AppTab.RINGKASAN) {
        viewModel.selectTab(AppTab.RINGKASAN)
    }

    // Dialog / sheet visibility state
    var showTxSheet by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionDoc?>(null) }

    var showAccSheet by remember { mutableStateOf(false) }
    var editingAcc by remember { mutableStateOf<AccountDoc?>(null) }

    var reconcileAcc by remember { mutableStateOf<AccountDoc?>(null) }

    var showCatSheet by remember { mutableStateOf(false) }
    var newCatType by remember { mutableStateOf(CategoryType.IN) }

    var showRecurList by remember { mutableStateOf(false) }
    var showRecurAdd by remember { mutableStateOf(false) }

    var showSettings by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<PendingConfirm?>(null) }

    // SAF launchers (zero storage permissions!)
    val backupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val json = viewModel.buildBackupJson() ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Tidak dapat membuka file tujuan")
                }
                snackbarHostState.showSnackbar("Backup JSON diunduh")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal menyimpan backup: ${e.localizedMessage}")
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val csv = viewModel.buildCsv() ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("Tidak dapat membuka file tujuan")
                }
                snackbarHostState.showSnackbar("CSV diekspor")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal mengekspor CSV: ${e.localizedMessage}")
            }
        }
    }

    val restoreJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        readUtf8WithLimit(stream, MAX_BACKUP_BYTES)
                    }
                }
                if (text.isNullOrBlank()) {
                    snackbarHostState.showSnackbar("File backup kosong")
                    return@launch
                }
                viewModel.prepareBackupRestore(
                    jsonText = text,
                    onReady = { payload ->
                        pendingConfirm = PendingConfirm(
                            title = "Restore data?",
                            message = "Data saat ini akan diganti dengan isi file backup berikut:",
                            confirmLabel = "Restore",
                            isDestructive = false,
                            detailContent = { BackupPreviewDetails(payload) },
                            onConfirm = {
                                viewModel.executeBackupRestore(payload) { showSettings = false }
                            },
                        )
                    },
                    onError = { err ->
                        scope.launch {
                            snackbarHostState.showSnackbar("Gagal membaca backup: $err")
                        }
                    },
                )
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Gagal membaca file: ${e.localizedMessage}")
            }
        }
    }

    val tabs = AppTab.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = selectedTab.label,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("open_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Pengaturan",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
            floatingActionButton = {
                if (uiState is UiState.Success && (selectedTab == AppTab.RINGKASAN || selectedTab == AppTab.TRANSAKSI)) {
                    FloatingActionButton(
                        onClick = {
                            editingTx = null
                            showTxSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("fab_add_tx"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Tambah transaksi",
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        Spacer(modifier = Modifier.weight(1f))
                        tabs.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    when (val state = uiState) {
                        UiState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        is UiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    Button(
                                        onClick = { showSettings = true },
                                        modifier = Modifier.padding(top = 12.dp),
                                    ) {
                                        Text("Buka Pengaturan")
                                    }
                                }
                            }
                        }
                        is UiState.Success -> {
                            val snap = state.data
                            CompositionLocalProvider(LocalShowDecimals provides snap.settings.showDecimals) {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "tab_content",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = if (useNavRail) 960.dp else 600.dp),
                            ) { tab ->
                                when (tab) {
                                    AppTab.RINGKASAN -> SummaryScreen(
                                        snapshot = snap,
                                        onEditAccount = { acc -> editingAcc = acc; showAccSheet = true },
                                        onEditTransaction = { tx -> editingTx = tx; showTxSheet = true },
                                        onAddAccount = { editingAcc = null; showAccSheet = true },
                                        onAddTransaction = { editingTx = null; showTxSheet = true },
                                        onSeeAllAccounts = { viewModel.selectTab(AppTab.AKUN) },
                                        onSeeAllTransactions = { viewModel.selectTab(AppTab.TRANSAKSI) },
                                        onLoadSampleData = { viewModel.loadSampleData() },
                                    )
                                    AppTab.AKUN -> AccountsScreen(
                                        snapshot = snap,
                                        onAddAccount = { editingAcc = null; showAccSheet = true },
                                        onEditAccount = { acc -> editingAcc = acc; showAccSheet = true },
                                    )
                                    AppTab.TRANSAKSI -> TransactionsScreen(
                                        snapshot = snap,
                                        filter = txFilter,
                                        onFilterChange = viewModel::setTxFilter,
                                        onOpenRecurring = { showRecurList = true },
                                        onEditTransaction = { tx -> editingTx = tx; showTxSheet = true },
                                        onAddTransaction = { editingTx = null; showTxSheet = true },
                                    )
                                    AppTab.KATEGORI -> CategoriesScreen(
                                        snapshot = snap,
                                        onAddCategory = { t -> newCatType = t; showCatSheet = true },
                                        onDeleteCategory = { cat: CategoryDoc ->
                                            val used = snap.transactions.count { it.categoryId == cat.id }
                                            val msg = if (used > 0) {
                                                "Kategori dipakai $used transaksi. Transaksi terkait akan menjadi \"Tanpa kategori\"."
                                            } else {
                                                "Kategori \"${cat.name}\" akan dihapus."
                                            }
                                            pendingConfirm = PendingConfirm(
                                                title = "Hapus kategori?",
                                                message = msg,
                                                confirmLabel = "Hapus",
                                                onConfirm = { viewModel.deleteCategory(cat) },
                                            )
                                        },
                                    )
                                    AppTab.LAPORAN -> ReportsScreen(snapshot = snap)
                                }
                            }

                            // Sheets bound to latest live snapshot
                            if (showTxSheet) {
                                TransactionSheet(
                                    snapshot = snap,
                                    editing = editingTx,
                                    isBusy = isBusy,
                                    onDismiss = { showTxSheet = false },
                                    onSave = { type, amount, date, note, catId, accId, fromId, toId, fee, onError ->
                                        viewModel.saveTransaction(
                                            editingId = editingTx?.id,
                                            type = type,
                                            amount = amount,
                                            date = date,
                                            note = note,
                                            categoryId = catId,
                                            accountId = accId,
                                            fromAccountId = fromId,
                                            toAccountId = toId,
                                            fee = fee,
                                            onDone = { showTxSheet = false },
                                            onError = onError,
                                        )
                                    },
                                    onDeleteRequest = { tx ->
                                        pendingConfirm = PendingConfirm(
                                            title = "Hapus transaksi?",
                                            message = "Transaksi akan dihapus. Anda masih dapat mengurungkannya sesaat setelah dihapus.",
                                            confirmLabel = "Hapus",
                                            onConfirm = {
                                                viewModel.deleteTransaction(tx) { showTxSheet = false }
                                            },
                                        )
                                    },
                                )
                            }

                            if (showAccSheet) {
                                val acc = editingAcc
                                val hasTx = acc != null && snap.transactions.any {
                                    it.accountId == acc.id || it.fromAccountId == acc.id || it.toAccountId == acc.id
                                }
                                AccountSheet(
                                    editing = acc,
                                    hasTransactions = hasTx,
                                    isBusy = isBusy,
                                    onDismiss = { showAccSheet = false },
                                    onSave = { name, type, initBal, adminFee, interest, period, taxWithheld, onError ->
                                        viewModel.saveAccount(
                                            editingId = acc?.id,
                                            name = name,
                                            type = type,
                                            initialBalance = initBal,
                                            adminFee = adminFee,
                                            interestRate = interest,
                                            interestPeriod = period,
                                            taxWithheld = taxWithheld,
                                            onDone = { showAccSheet = false },
                                            onError = onError,
                                        )
                                    },
                                    onOpenReconcile = { target ->
                                        showAccSheet = false
                                        reconcileAcc = target
                                    },
                                    onArchiveOrRestore = { target ->
                                        if (target.archived) {
                                            viewModel.archiveOrRestoreAccount(target) { showAccSheet = false }
                                        } else {
                                            pendingConfirm = PendingConfirm(
                                                title = "Arsipkan akun?",
                                                message = "Akun memiliki histori transaksi. Akun akan diarsipkan (histori tetap utuh).",
                                                confirmLabel = "Arsipkan",
                                                onConfirm = {
                                                    viewModel.archiveOrRestoreAccount(target) { showAccSheet = false }
                                                },
                                            )
                                        }
                                    },
                                    onDeleteRequest = { target ->
                                        pendingConfirm = PendingConfirm(
                                            title = "Hapus akun?",
                                            message = "Akun \"${target.name}\" akan dihapus permanen.",
                                            confirmLabel = "Hapus",
                                            onConfirm = {
                                                viewModel.deleteAccount(target) { showAccSheet = false }
                                            },
                                        )
                                    },
                                )
                            }

                            reconcileAcc?.let { acc ->
                                val computed = DompetEngine.computeAccountBalance(acc, snap.transactions)
                                ReconcileSheet(
                                    account = acc,
                                    computedBalance = computed,
                                    isBusy = isBusy,
                                    onDismiss = { reconcileAcc = null },
                                    onApply = { actual, note ->
                                        viewModel.reconcileAccount(acc, actual, note) { reconcileAcc = null }
                                    },
                                )
                            }

                            if (showCatSheet) {
                                CategorySheet(
                                    initialType = newCatType,
                                    isBusy = isBusy,
                                    onDismiss = { showCatSheet = false },
                                    onSave = { name, type, onError ->
                                        viewModel.addCategory(
                                            name = name,
                                            type = type,
                                            onDone = { showCatSheet = false },
                                            onError = onError,
                                        )
                                    },
                                )
                            }

                            if (showRecurList) {
                                RecurringListSheet(
                                    snapshot = snap,
                                    onDismiss = { showRecurList = false },
                                    onAddClick = { showRecurAdd = true },
                                    onDeleteRequest = { rule: RecurringDoc ->
                                        pendingConfirm = PendingConfirm(
                                            title = "Hapus transaksi berulang?",
                                            message = "Jadwal berulang akan dihapus (transaksi yang sudah tercatat tetap ada).",
                                            confirmLabel = "Hapus",
                                            onConfirm = { viewModel.deleteRecurring(rule.id) },
                                        )
                                    },
                                )
                            }

                            if (showRecurAdd) {
                                RecurringAddSheet(
                                    snapshot = snap,
                                    isBusy = isBusy,
                                    onDismiss = { showRecurAdd = false },
                                    onSave = { type, amount, catId, accId, freq, start, note, totalCount, onError ->
                                        viewModel.addRecurring(
                                            type = type,
                                            amount = amount,
                                            categoryId = catId,
                                            accountId = accId,
                                            frequency = freq,
                                            startDate = start,
                                            note = note,
                                            totalCount = totalCount,
                                            onDone = {
                                                showRecurAdd = false
                                                showRecurList = false
                                            },
                                            onError = onError,
                                        )
                                    },
                                )
                            }

                            if (showSettings) {
                                SettingsSheet(
                                    allowNegative = snap.settings.allowNegative,
                                    showDecimals = snap.settings.showDecimals,
                                    isBusy = isBusy,
                                    onDismiss = { showSettings = false },
                                    onToggleAllowNegative = { viewModel.toggleAllowNegative() },
                                    onToggleShowDecimals = { viewModel.toggleShowDecimals() },
                                    onBackupJson = {
                                        backupJsonLauncher.launch("dompet-backup-${DompetEngine.localDate()}.json")
                                    },
                                    onRestoreJson = {
                                        restoreJsonLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    onExportCsv = {
                                        exportCsvLauncher.launch("dompet-transaksi-${DompetEngine.localDate()}.csv")
                                    },
                                )
                            }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingConfirm?.let { confirm ->
        ConfirmActionDialog(
            title = confirm.title,
            message = confirm.message,
            confirmLabel = confirm.confirmLabel,
            isDestructive = confirm.isDestructive,
            isBusy = isBusy,
            detailContent = confirm.detailContent,
            onConfirm = {
                pendingConfirm = null
                confirm.onConfirm()
            },
            onDismiss = { pendingConfirm = null },
        )
    }
}

@Composable
private fun BackupPreviewDetails(payload: BackupPayload) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        payload.migratedFrom?.let { fromVer ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Format $fromVer terdeteksi — akan dimigrasi otomatis ke v3 (presisi sen).",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${payload.accounts.size} akun · ${payload.categories.size} kategori",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${payload.transactions.size} transaksi · ${payload.recurring.size} jadwal berulang",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val skipped = payload.skippedSummary
        if (skipped.total > 0) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val breakdown = buildList {
                        if (skipped.accounts > 0) add("${skipped.accounts} akun")
                        if (skipped.categories > 0) add("${skipped.categories} kategori")
                        if (skipped.transactions > 0) add("${skipped.transactions} transaksi")
                        if (skipped.recurring > 0) add("${skipped.recurring} berulang")
                    }.joinToString(", ")
                    Text(
                        text = "${skipped.total} data dilewati ($breakdown)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    skipped.samples.forEach { reason ->
                        Text(
                            text = "• $reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.RINGKASAN -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    AppTab.AKUN -> if (selected) Icons.Rounded.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
    AppTab.TRANSAKSI -> if (selected) Icons.Rounded.ReceiptLong else Icons.Outlined.ReceiptLong
    AppTab.KATEGORI -> if (selected) Icons.Rounded.Category else Icons.Outlined.Category
    AppTab.LAPORAN -> if (selected) Icons.Rounded.Assessment else Icons.Outlined.Assessment
}
