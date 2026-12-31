package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PieChartOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DompetSnapshot
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import com.example.ui.components.DompetEmptyState
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalDompetColors
import com.example.ui.theme.LocalShowDecimals

private data class BreakdownEntry(
    val key: String,
    val label: String,
    val amount: Long,
    val fraction: Float,
)

@Composable
fun ReportsScreen(
    snapshot: DompetSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDompetColors.current
    val curMonth = remember { DompetEngine.localMonth() }
    val monthName = remember(curMonth) { DompetEngine.monthName(curMonth) }

    val report = remember(snapshot.transactions, snapshot.categories, curMonth) {
        val txs = snapshot.transactions.filter { it.date.startsWith(curMonth) }
        var inSum = 0L
        var outSum = 0L
        val byCat = linkedMapOf<String, Long>()
        for (t in txs) {
            when (t.transactionType) {
                TransactionType.IN -> inSum += t.amount
                TransactionType.OUT -> {
                    outSum += t.amount
                    val cid = t.categoryId ?: "_none"
                    byCat[cid] = (byCat[cid] ?: 0L) + t.amount
                }
                TransactionType.TRANSFER -> {
                    val fee = t.fee ?: 0L
                    if (fee > 0L) {
                        outSum += fee
                        byCat["_transfer_fee"] = (byCat["_transfer_fee"] ?: 0L) + fee
                    }
                }
            }
        }
        val catMap = snapshot.categories.associateBy { it.id }
        val sorted = byCat.entries.sortedByDescending { it.value }
        val maxVal = sorted.firstOrNull()?.value?.coerceAtLeast(1L) ?: 1L
        val entries = sorted.map { (cid, value) ->
            val label = when (cid) {
                "_transfer_fee" -> "Biaya Transfer"
                "_none" -> "Tanpa kategori"
                else -> catMap[cid]?.name ?: "Tanpa kategori"
            }
            BreakdownEntry(cid, label, value, value.toFloat() / maxVal.toFloat())
        }
        Triple(Triple(inSum, outSum, txs.size), entries, outSum)
    }

    val (stats, breakdown, totalOut) = report
    val (inSum, outSum, txCount) = stats
    val net = inSum - outSum
    val showDecimals = LocalShowDecimals.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(title = "Ringkasan $monthName")
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatCard(
                        label = "Pemasukan",
                        value = DompetEngine.formatRupiah(inSum, showDecimals),
                        valueColor = colors.income,
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Pengeluaran",
                        value = DompetEngine.formatRupiah(outSum, showDecimals),
                        valueColor = colors.expense,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatCard(
                        label = "Selisih",
                        value = DompetEngine.formatRupiah(net, showDecimals),
                        valueColor = if (net < 0L) colors.expense else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Transaksi",
                        value = txCount.toString(),
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(title = "Pengeluaran per kategori")
        }

        if (breakdown.isEmpty()) {
            item {
                DompetEmptyState(
                    icon = Icons.Rounded.PieChartOutline,
                    title = "Belum ada pengeluaran bulan ini",
                    subtitle = "Breakdown pengeluaran per kategori akan muncul otomatis setelah Anda mencatat transaksi.",
                )
            }
        } else {
            items(breakdown.size, key = { breakdown[it].key }) { i ->
                val entry = breakdown[i]
                val pctOfTotal = if (totalOut > 0L) ((entry.amount * 100L) / totalOut) else 0L
                BreakdownBarCard(entry = entry, percentLabel = "$pctOfTotal%")
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                color = valueColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BreakdownBarCard(
    entry: BreakdownEntry,
    percentLabel: String,
) {
    val animatedFraction by animateFloatAsState(
        targetValue = entry.fraction.coerceIn(0.02f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bar_${entry.key}",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${entry.label} · $percentLabel",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val showDecimals = LocalShowDecimals.current
                Text(
                    text = DompetEngine.formatRupiah(entry.amount, showDecimals),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(100.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
