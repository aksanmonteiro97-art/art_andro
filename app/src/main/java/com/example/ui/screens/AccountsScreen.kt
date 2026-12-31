package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AccountDoc
import com.example.data.AccountType
import com.example.data.DompetSnapshot
import com.example.domain.DompetEngine
import com.example.ui.components.AccountRowCard
import com.example.ui.components.DompetEmptyState

@Composable
fun AccountsScreen(
    snapshot: DompetSnapshot,
    onAddAccount: () -> Unit,
    onEditAccount: (AccountDoc) -> Unit,
    modifier: Modifier = Modifier,
) {
    val balances = remember(snapshot.accounts, snapshot.transactions) {
        DompetEngine.computeBalances(snapshot.accounts, snapshot.transactions)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (snapshot.accounts.isEmpty()) {
            item {
                DompetEmptyState(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "Belum ada akun",
                    subtitle = "Tambahkan rekening bank, e-wallet, atau dompet tunai Anda.",
                    primaryActionLabel = "Tambah akun",
                    onPrimaryAction = onAddAccount,
                )
            }
        } else {
            val orderedTypes = listOf(AccountType.BANK, AccountType.EWALLET, AccountType.CASH)
            for (type in orderedTypes) {
                val group = snapshot.accounts.filter { it.accountType == type }
                val active = group.filter { !it.archived }
                val archived = group.filter { it.archived }

                if (active.isNotEmpty()) {
                    item(key = "header_${type.wireValue}") {
                        Text(
                            text = type.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(active.size, key = { active[it].id }) { i ->
                        val acc = active[i]
                        AccountRowCard(acc, balances[acc.id] ?: 0L, onClick = { onEditAccount(acc) })
                    }
                }
                if (archived.isNotEmpty()) {
                    item(key = "header_arch_${type.wireValue}") {
                        Text(
                            text = "${type.label} · Diarsipkan",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(archived.size, key = { archived[it].id }) { i ->
                        val acc = archived[i]
                        AccountRowCard(acc, balances[acc.id] ?: 0L, onClick = { onEditAccount(acc) })
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onAddAccount,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("add_account_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Tambah akun")
                }
            }
        }
    }
}
