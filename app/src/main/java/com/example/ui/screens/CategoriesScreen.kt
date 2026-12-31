package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CategoryDoc
import com.example.data.CategoryType
import com.example.data.DompetSnapshot
import com.example.ui.components.DompetEmptyState
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalDompetColors

@Composable
fun CategoriesScreen(
    snapshot: DompetSnapshot,
    onAddCategory: (CategoryType) -> Unit,
    onDeleteCategory: (CategoryDoc) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDompetColors.current
    val counts = remember(snapshot.transactions) {
        snapshot.transactions.groupingBy { it.categoryId ?: "" }.eachCount()
    }
    val inCats = remember(snapshot.categories) {
        snapshot.categories.filter { it.categoryType == CategoryType.IN }
            .sortedWith(compareBy<CategoryDoc> { it.systemCategory }.thenBy { it.name.lowercase() })
    }
    val outCats = remember(snapshot.categories) {
        snapshot.categories.filter { it.categoryType == CategoryType.OUT }
            .sortedWith(compareBy<CategoryDoc> { it.systemCategory }.thenBy { it.name.lowercase() })
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SectionHeader(title = "Pemasukan")
        }
        if (inCats.isEmpty()) {
            item {
                DompetEmptyState(
                    icon = Icons.Rounded.Category,
                    title = "Belum ada kategori pemasukan",
                    subtitle = "Buat kategori seperti Gaji, Bonus, atau Hadiah.",
                )
            }
        } else {
            items(inCats.size, key = { inCats[it].id }) { i ->
                val c = inCats[i]
                CategoryRowCard(
                    category = c,
                    dotColor = colors.income,
                    txCount = counts[c.id] ?: 0,
                    onDelete = { onDeleteCategory(c) },
                )
            }
        }
        item {
            FilledTonalButton(
                onClick = { onAddCategory(CategoryType.IN) },
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier.testTag("add_cat_in_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tambah kategori pemasukan")
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            SectionHeader(title = "Pengeluaran")
        }
        if (outCats.isEmpty()) {
            item {
                DompetEmptyState(
                    icon = Icons.Rounded.Category,
                    title = "Belum ada kategori pengeluaran",
                    subtitle = "Buat kategori seperti Makan, Transport, atau Belanja.",
                )
            }
        } else {
            items(outCats.size, key = { outCats[it].id }) { i ->
                val c = outCats[i]
                CategoryRowCard(
                    category = c,
                    dotColor = colors.expense,
                    txCount = counts[c.id] ?: 0,
                    onDelete = { onDeleteCategory(c) },
                )
            }
        }
        item {
            FilledTonalButton(
                onClick = { onAddCategory(CategoryType.OUT) },
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier.testTag("add_cat_out_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tambah kategori pengeluaran")
            }
        }
    }
}

@Composable
private fun CategoryRowCard(
    category: CategoryDoc,
    dotColor: androidx.compose.ui.graphics.Color,
    txCount: Int,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = if (category.systemCategory) 16.dp else 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (category.systemCategory) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "sistem",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "$txCount transaksi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!category.systemCategory) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("del_cat_${category.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus kategori ${category.name}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
