package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountDoc
import com.example.data.AccountType
import com.example.data.CategoryDoc
import com.example.data.InterestPeriod
import com.example.data.TransactionDoc
import com.example.data.TransactionType
import com.example.domain.DompetEngine
import com.example.ui.theme.LocalDompetColors
import com.example.ui.theme.LocalShowDecimals

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun DompetEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(modifier = Modifier.height(18.dp))
                Button(onClick = onPrimaryAction, shape = RoundedCornerShape(100.dp)) {
                    Text(primaryActionLabel)
                }
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = onSecondaryAction) {
                    Text(secondaryActionLabel)
                }
            }
        }
    }
}

@Composable
fun AccountRowCard(
    account: AccountDoc,
    balance: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDompetColors.current
    val showDecimals = LocalShowDecimals.current
    val (icon, tint, container) = when (account.accountType) {
        AccountType.BANK -> Triple(Icons.Rounded.AccountBalance, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        AccountType.EWALLET -> Triple(Icons.Rounded.Wallet, colors.transfer, colors.transferContainer)
        AccountType.CASH -> Triple(Icons.Rounded.Payments, colors.income, colors.incomeContainer)
    }

    val meta = buildList {
        if (account.accountType == AccountType.BANK && account.adminFee > 0L) {
            add("Admin ${DompetEngine.formatRupiah(account.adminFee, showDecimals)}/bln")
        }
        if ((account.accountType == AccountType.BANK || account.accountType == AccountType.EWALLET) && account.interestRate > 0.0) {
            val periodSuffix = when (account.period) {
                InterestPeriod.DAILY -> "/hari"
                InterestPeriod.DAILY_MONTHLY_28 -> "/hari → tgl 28"
                InterestPeriod.MONTHLY -> "/bln"
            }
            val taxSuffix = if (account.taxWithheld) " · PPh 20%" else ""
            add("Bunga ${DompetEngine.formatInterestRateShort(account.interestRate)}%$periodSuffix (efektif)$taxSuffix")
            if (account.period == InterestPeriod.DAILY_MONTHLY_28 && account.accruedInterest > 0L) {
                add("akum. ${DompetEngine.formatRupiah(account.accruedInterest, showDecimals)}")
            }
        }
        if (account.archived) add("Diarsipkan")
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("account_card_${account.id}"),
        shape = RoundedCornerShape(20.dp),
        color = if (account.archived) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        tonalElevation = if (account.archived) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = container.copy(alpha = if (account.archived) 0.5f else 1f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = account.accountType.label,
                        tint = tint.copy(alpha = if (account.archived) 0.6f else 1f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (account.archived) 0.65f else 1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = account.accountType.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = DompetEngine.formatRupiah(balance, showDecimals),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = if (balance < 0L) colors.expense else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun TransactionRowCard(
    tx: TransactionDoc,
    accountsById: Map<String, AccountDoc>,
    categoriesById: Map<String, CategoryDoc>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDompetColors.current
    val showDecimals = LocalShowDecimals.current
    val (icon, tint, container) = when (tx.transactionType) {
        TransactionType.IN -> Triple(Icons.Rounded.ArrowDownward, colors.income, colors.incomeContainer)
        TransactionType.OUT -> Triple(Icons.Rounded.ArrowUpward, colors.expense, colors.expenseContainer)
        TransactionType.TRANSFER -> Triple(Icons.Rounded.SwapHoriz, colors.transfer, colors.transferContainer)
    }

    val title: String
    val subtitle: String
    val amountText: String
    val amountColor: Color

    when (tx.transactionType) {
        TransactionType.IN, TransactionType.OUT -> {
            val cat = categoriesById[tx.categoryId]
            val acc = accountsById[tx.accountId]
            title = cat?.name ?: "Tanpa kategori"
            subtitle = listOfNotNull(
                tx.note.takeIf { it.isNotBlank() },
                acc?.name,
            ).joinToString(" · ").ifBlank { tx.transactionType.label }
            val sign = if (tx.transactionType == TransactionType.IN) "+" else "−"
            amountText = "$sign${DompetEngine.formatPlainNumber(tx.amount, showDecimals)}"
            amountColor = if (tx.transactionType == TransactionType.IN) colors.income else colors.expense
        }
        TransactionType.TRANSFER -> {
            val from = accountsById[tx.fromAccountId]?.name ?: "?"
            val to = accountsById[tx.toAccountId]?.name ?: "?"
            title = "Transfer"
            subtitle = listOfNotNull(
                "$from → $to",
                tx.fee?.takeIf { it > 0L }?.let { "biaya ${DompetEngine.formatRupiah(it, showDecimals)}" },
                tx.note.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            amountText = DompetEngine.formatPlainNumber(tx.amount, showDecimals)
            amountColor = colors.transfer
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("tx_card_${tx.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = container,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tx.transactionType.label,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = amountColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = true,
    isBusy: Boolean = false,
    detailContent: (@Composable () -> Unit)? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                detailContent?.invoke()
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
            ) {
                Text("Batal")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isBusy,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_dialog_ok"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = if (isDestructive) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(confirmLabel)
            }
        },
    )
}
