package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DompetSnapshot
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import com.example.ui.TxFilter
import com.example.ui.components.DompetEmptyState
import com.example.ui.components.TransactionRowCard
import com.example.ui.theme.LocalDompetColors
import com.example.ui.theme.LocalShowDecimals

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    snapshot: DompetSnapshot,
    filter: TxFilter,
    onFilterChange: (TxFilter) -> Unit,
    onOpenRecurring: () -> Unit,
    onEditTransaction: (TransactionDoc) -> Unit,
    onAddTransaction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDompetColors.current
    val accountsById = remember(snapshot.accounts) { snapshot.accounts.associateBy { it.id } }
    val categoriesById = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }

    val filteredGrouped = remember(snapshot.transactions, filter) {
        val list = if (filter == TxFilter.ALL) {
            snapshot.transactions
        } else {
            snapshot.transactions.filter { it.type == filter.wire }
        }
        DompetEngine.sortTxDesc(list)
            .groupBy { it.date }
            .toSortedMap(compareByDescending { it })
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tx_filter_row"),
            ) {
                TxFilter.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = TxFilter.entries.size,
                        ),
                        onClick = { onFilterChange(item) },
                        selected = filter == item,
                        label = {
                            Text(
                                text = item.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.testTag("tx_filter_${item.wire}"),
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(
                    onClick = onOpenRecurring,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.testTag("open_recurring_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Berulang")
                }
            }
        }

        if (filteredGrouped.isEmpty()) {
            item {
                DompetEmptyState(
                    icon = Icons.Rounded.ReceiptLong,
                    title = "Belum ada transaksi",
                    subtitle = if (filter == TxFilter.ALL) {
                        "Catat pemasukan, pengeluaran, atau transfer pertama Anda."
                    } else {
                        "Tidak ada transaksi dengan filter ${filter.label.lowercase()}."
                    },
                    primaryActionLabel = if (snapshot.accounts.isNotEmpty() && filter == TxFilter.ALL) "Tambah transaksi" else null,
                    onPrimaryAction = onAddTransaction,
                )
            }
        } else {
            filteredGrouped.forEach { (dateStr, itemsForDate) ->
                val dayNet = itemsForDate.sumOf { t ->
                    when (t.transactionType) {
                        TransactionType.IN -> t.amount
                        TransactionType.OUT -> -t.amount
                        TransactionType.TRANSFER -> -(t.fee ?: 0L)
                    }
                }
                item(key = "date_$dateStr") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = DompetEngine.formatDateLabel(dateStr),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val sign = if (dayNet > 0L) "+" else ""
                        val showDecimals = LocalShowDecimals.current
                        Text(
                            text = "$sign${DompetEngine.formatRupiah(dayNet, showDecimals)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                dayNet > 0L -> colors.income
                                dayNet < 0L -> colors.expense
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                items(itemsForDate.size, key = { itemsForDate[it].id }) { i ->
                    val tx = itemsForDate[i]
                    TransactionRowCard(tx, accountsById, categoriesById, onClick = { onEditTransaction(tx) })
                }
            }
        }
    }
}
