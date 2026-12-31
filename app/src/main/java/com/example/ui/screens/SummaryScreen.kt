package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountDoc
import com.example.data.DompetSnapshot
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import com.example.ui.components.AccountRowCard
import com.example.ui.components.DompetEmptyState
import com.example.ui.components.SectionHeader
import com.example.ui.components.TransactionRowCard
import com.example.ui.theme.LocalDompetColors
import com.example.ui.theme.LocalShowDecimals

@Composable
fun SummaryScreen(
    snapshot: DompetSnapshot,
    onEditAccount: (AccountDoc) -> Unit,
    onEditTransaction: (TransactionDoc) -> Unit,
    onAddAccount: () -> Unit,
    onAddTransaction: () -> Unit,
    onSeeAllAccounts: () -> Unit,
    onSeeAllTransactions: () -> Unit,
    onLoadSampleData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val balances = remember(snapshot.accounts, snapshot.transactions) {
        DompetEngine.computeBalances(snapshot.accounts, snapshot.transactions)
    }
    val totalBalance = remember(snapshot.accounts, balances) {
        snapshot.accounts.sumOf { balances[it.id] ?: 0L }
    }
    val curMonth = remember { DompetEngine.localMonth() }
    val curMonthName = remember(curMonth) { DompetEngine.monthName(curMonth) }

    val (monthIn, monthOut) = remember(snapshot.transactions, curMonth) {
        var inSum = 0L
        var outSum = 0L
        for (t in snapshot.transactions) {
            if (!t.date.startsWith(curMonth)) continue
            when (t.transactionType) {
                TransactionType.IN -> inSum += t.amount
                TransactionType.OUT -> outSum += t.amount
                TransactionType.TRANSFER -> outSum += (t.fee ?: 0L)
            }
        }
        inSum to outSum
    }

    val topAccounts = remember(snapshot.accounts, balances) {
        snapshot.accounts
            .filter { !it.archived }
            .sortedByDescending { balances[it.id] ?: 0L }
            .take(4)
    }
    val recentTx = remember(snapshot.transactions) {
        DompetEngine.sortTxDesc(snapshot.transactions).take(5)
    }
    val accountsById = remember(snapshot.accounts) { snapshot.accounts.associateBy { it.id } }
    val categoriesById = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp
        if (isWide) {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HeroBalanceCard(
                                totalBalance = totalBalance,
                                monthName = curMonthName,
                                monthIn = monthIn,
                                monthOut = monthOut,
                            )
                            SectionHeader(
                                title = "Akun",
                                actionLabel = if (snapshot.accounts.isNotEmpty()) "Lihat semua" else null,
                                onActionClick = onSeeAllAccounts,
                            )
                            if (topAccounts.isEmpty()) {
                                DompetEmptyState(
                                    icon = Icons.Rounded.AccountBalanceWallet,
                                    title = "Belum ada akun",
                                    subtitle = "Tambahkan bank, e-wallet, atau tunai untuk mulai mencatat.",
                                    primaryActionLabel = "Tambah akun",
                                    onPrimaryAction = onAddAccount,
                                    secondaryActionLabel = "Muat contoh data",
                                    onSecondaryAction = onLoadSampleData,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    topAccounts.forEach { acc ->
                                        AccountRowCard(acc, balances[acc.id] ?: 0L, onClick = { onEditAccount(acc) })
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SectionHeader(
                                title = "Transaksi terbaru",
                                actionLabel = if (snapshot.transactions.isNotEmpty()) "Lihat semua" else null,
                                onActionClick = onSeeAllTransactions,
                            )
                            if (recentTx.isEmpty()) {
                                DompetEmptyState(
                                    icon = Icons.Rounded.ReceiptLong,
                                    title = "Belum ada transaksi",
                                    subtitle = "Catat pemasukan atau pengeluaran pertama Anda hari ini.",
                                    primaryActionLabel = if (snapshot.accounts.isNotEmpty()) "Tambah transaksi" else null,
                                    onPrimaryAction = onAddTransaction,
                                )
                            } else {
                                recentTx.forEach { tx ->
                                    TransactionRowCard(tx, accountsById, categoriesById, onClick = { onEditTransaction(tx) })
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    HeroBalanceCard(
                        totalBalance = totalBalance,
                        monthName = curMonthName,
                        monthIn = monthIn,
                        monthOut = monthOut,
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(
                        title = "Akun",
                        actionLabel = if (snapshot.accounts.isNotEmpty()) "Lihat semua" else null,
                        onActionClick = onSeeAllAccounts,
                    )
                }

                if (topAccounts.isEmpty()) {
                    item {
                        DompetEmptyState(
                            icon = Icons.Rounded.AccountBalanceWallet,
                            title = "Belum ada akun",
                            subtitle = "Tambahkan bank, e-wallet, atau tunai untuk mulai mencatat keuangan harian.",
                            primaryActionLabel = "Tambah akun",
                            onPrimaryAction = onAddAccount,
                            secondaryActionLabel = "Muat contoh data",
                            onSecondaryAction = onLoadSampleData,
                        )
                    }
                } else {
                    items(topAccounts.size, key = { topAccounts[it].id }) { index ->
                        val acc = topAccounts[index]
                        AccountRowCard(acc, balances[acc.id] ?: 0L, onClick = { onEditAccount(acc) })
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(
                        title = "Transaksi terbaru",
                        actionLabel = if (snapshot.transactions.isNotEmpty()) "Lihat semua" else null,
                        onActionClick = onSeeAllTransactions,
                    )
                }

                if (recentTx.isEmpty()) {
                    item {
                        DompetEmptyState(
                            icon = Icons.Rounded.ReceiptLong,
                            title = "Belum ada transaksi",
                            subtitle = "Tekan tombol + untuk mencatat pemasukan, pengeluaran, atau transfer.",
                            primaryActionLabel = if (snapshot.accounts.isNotEmpty()) "Tambah transaksi" else null,
                            onPrimaryAction = onAddTransaction,
                        )
                    }
                } else {
                    items(recentTx.size, key = { recentTx[it].id }) { index ->
                        val tx = recentTx[index]
                        TransactionRowCard(tx, accountsById, categoriesById, onClick = { onEditTransaction(tx) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBalanceCard(
    totalBalance: Long,
    monthName: String,
    monthIn: Long,
    monthOut: Long,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val colors = LocalDompetColors.current
    val showDecimals = LocalShowDecimals.current
    val note = DompetEngine.monthlyInsightNote(monthIn, monthOut)

    val heroEnd = lerp(primary, tertiary, 0.28f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = primary,
        tonalElevation = 4.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(primary, heroEnd)
                    )
                )
                .drawBehind {
                    drawCircle(
                        color = onPrimary.copy(alpha = 0.08f),
                        radius = size.maxDimension * 0.42f,
                        center = Offset(size.width * 0.96f, size.height * 0.10f),
                    )
                    drawCircle(
                        color = tertiary.copy(alpha = 0.18f),
                        radius = size.maxDimension * 0.28f,
                        center = Offset(size.width * 0.12f, size.height * 0.98f),
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Total saldo",
                            style = MaterialTheme.typography.labelLarge,
                            color = onPrimary.copy(alpha = 0.82f),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = DompetEngine.formatRupiah(totalBalance, showDecimals),
                            style = MaterialTheme.typography.displaySmall,
                            color = onPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = onPrimary.copy(alpha = 0.16f),
                        modifier = Modifier.size(52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = onPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HeroMetricPill(
                        label = "Masuk $monthName",
                        amount = DompetEngine.formatRupiah(monthIn, showDecimals),
                        icon = Icons.Rounded.ArrowDownward,
                        iconTint = colors.income,
                        iconBg = colors.incomeContainer,
                        onPrimary = onPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    HeroMetricPill(
                        label = "Keluar $monthName",
                        amount = DompetEngine.formatRupiah(monthOut, showDecimals),
                        icon = Icons.Rounded.ArrowUpward,
                        iconTint = colors.expense,
                        iconBg = colors.expenseContainer,
                        onPrimary = onPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = onPrimary.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Insights,
                            contentDescription = null,
                            tint = onPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = onPrimary.copy(alpha = 0.94f),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricPill(
    label: String,
    amount: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    iconBg: Color,
    onPrimary: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = onPrimary.copy(alpha = 0.14f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = iconBg,
                    modifier = Modifier.size(22.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = onPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = amount,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = onPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
