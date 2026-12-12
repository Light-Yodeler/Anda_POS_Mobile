package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.PosFormat
import com.andapos.android.data.ProductRecord
import com.andapos.android.data.TableRecord
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@Composable
fun InventoryScreen(
    state: AppState,
    onSaveProduct: (ProductRecord) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var lowOnly by remember { mutableStateOf(false) }
    var editingStock by remember { mutableStateOf<ProductRecord?>(null) }

    val itemsList = remember(state.products, state.carts, state.splitBills, search, lowOnly) {
        val q = search.trim().lowercase()
        state.products.filter { p ->
            val reserved = PosFormat.reservedByProduct(state, p.id)
            val avail = if (p.unlimitedStock) Long.MAX_VALUE else (p.stock - reserved).coerceAtLeast(0)
            (q.isEmpty() || p.name.lowercase().contains(q) || p.en.lowercase().contains(q)) &&
                (!lowOnly || (!p.unlimitedStock && avail <= 8))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(state.t("Cari stok produk...", "Search inventory...")) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (!lowOnly) AndaColors.BrandForest else AndaColors.PaperCard,
                border = BorderStroke(1.dp, AndaColors.Hairline),
                modifier = Modifier.clickable { lowOnly = false }
            ) {
                Text(
                    state.t("Semua (${state.products.size})", "All (${state.products.size})"),
                    color = if (!lowOnly) Color.White else AndaColors.InkDark,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (lowOnly) AndaColors.SunAmber else AndaColors.PaperCard,
                border = BorderStroke(1.dp, AndaColors.Hairline),
                modifier = Modifier.clickable { lowOnly = true }
            ) {
                Text(
                    state.t("Stok Menipis", "Low Stock"),
                    color = AndaColors.InkDark,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (itemsList.isEmpty()) {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = state.t(
                        "Tidak ada item yang cocok dengan filter stok saat ini. Ubah kata kunci atau buka tab Semua.",
                        "No items match the current stock filter. Adjust search or switch to All."
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(itemsList, key = { it.id }) { p ->
                    val reserved = PosFormat.reservedByProduct(state, p.id)
                    val remaining = if (p.unlimitedStock) Long.MAX_VALUE else (p.stock - reserved).coerceAtLeast(0)
                    PaperCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(PosFormat.productName(p, state.language), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (p.unlimitedStock) state.t("Stok Tanpa Batas", "Unlimited Stock")
                                    else state.t("Gudang: ${p.stock} · Dipesan: $reserved · Sisa: $remaining", "On hand: ${p.stock} · Reserved: $reserved · Avail: $remaining"),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (p.unlimitedStock) {
                                StatusPill(state.t("Bebas", "Unlimited"), AndaColors.SageBg, AndaColors.LeafGreen)
                            } else {
                                SecondaryActionButton(
                                    text = state.t("Ubah Stok", "Adjust"),
                                    onClick = { editingStock = p }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingStock?.let { prod ->
        var newStock by remember(prod.id) { mutableStateOf(prod.stock.toString()) }
        AlertDialog(
            onDismissRequest = { editingStock = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(prod.name, style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newStock,
                        onValueChange = { newStock = it.filter { ch -> ch.isDigit() } },
                        label = { Text(state.t("Jumlah Stok", "Stock Count")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 25).forEach { addAmt ->
                            SecondaryActionButton(
                                text = "+$addAmt",
                                onClick = {
                                    newStock = ((newStock.toLongOrNull() ?: 0L) + addAmt).toString()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    onClick = {
                        onSaveProduct(prod.copy(stock = newStock.toLongOrNull() ?: prod.stock))
                        editingStock = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { editingStock = null }) { Text(state.t("Batal", "Cancel")) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuManagementScreen(
    state: AppState,
    onSaveCategory: (oldName: String?, newName: String, onDone: (Result<AppState>) -> Unit) -> Unit,
    onDeleteCategory: (String, onDone: (Result<AppState>) -> Unit) -> Unit,
    onSaveProduct: (ProductRecord) -> Unit,
    onDeleteProduct: (Long) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var editingProduct by remember { mutableStateOf<ProductRecord?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    val filtered = remember(state.products, search, selectedCategory) {
        val q = search.trim().lowercase()
        state.products.filter {
            val catMatch = selectedCategory == "ALL" || it.category.equals(selectedCategory, ignoreCase = true)
            catMatch && (q.isEmpty() || it.name.lowercase().contains(q) || it.en.lowercase().contains(q) || it.category.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            PrimaryActionButton(
                text = state.t("+ Tambah Menu", "+ Add Menu"),
                onClick = {
                    val defaultCat = if (selectedCategory != "ALL") selectedCategory else state.categories.firstOrNull() ?: "Makanan"
                    editingProduct = ProductRecord(
                        id = 0,
                        name = "",
                        en = "",
                        category = defaultCat,
                        price = 25000.0,
                        stock = 20,
                        icon = "",
                        taxable = true,
                        unlimitedStock = false,
                        active = true
                    )
                },
                modifier = Modifier.weight(1f)
            )
            SecondaryActionButton(
                text = state.t("Kategori (${state.categories.size})", "Categories (${state.categories.size})"),
                onClick = { showCategoryDialog = true }
            )
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(state.t("Cari menu berdasarkan nama / kategori...", "Search menu...")) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            val allSel = selectedCategory == "ALL"
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (allSel) AndaColors.BrandForest else AndaColors.PaperCard,
                border = BorderStroke(1.dp, if (allSel) AndaColors.BrandForest else AndaColors.Hairline),
                modifier = Modifier.clickable { selectedCategory = "ALL" }
            ) {
                Text(
                    text = state.t("Semua (${state.products.size})", "All (${state.products.size})"),
                    color = if (allSel) Color.White else AndaColors.InkDark,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            state.categories.forEach { cat ->
                val count = state.products.count { it.category.equals(cat, ignoreCase = true) }
                val sel = selectedCategory.equals(cat, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (sel) AndaColors.BrandForest else AndaColors.PaperCard,
                    border = BorderStroke(1.dp, if (sel) AndaColors.BrandForest else AndaColors.Hairline),
                    modifier = Modifier.clickable { selectedCategory = cat }
                ) {
                    Text(
                        text = "$cat ($count)",
                        color = if (sel) Color.White else AndaColors.InkDark,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (selectedCategory != "ALL") {
                        state.t(
                            "Belum ada item di kategori \"$selectedCategory\". Ketuk + Tambah Menu untuk mengisi kategori ini.",
                            "No items in category \"$selectedCategory\". Tap + Add Menu to create one."
                        )
                    } else {
                        state.t(
                            "Tidak ada menu yang cocok dengan pencarian.",
                            "No menu items match your search."
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { p ->
                    PaperCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                if (p.en.isNotBlank() && p.en != p.name) {
                                    Text(p.en, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    text = "${p.category} · ${PosFormat.idr(p.price)} · ${if (p.unlimitedStock) state.t("Bebas", "Unlimited") else "Stok ${p.stock}"}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.BrandForest)
                                )
                            }
                            Row {
                                TextButton(onClick = { editingProduct = p }) {
                                    Text(state.t("Ubah", "Edit"), color = AndaColors.BrandForest)
                                }
                                TextButton(onClick = { onDeleteProduct(p.id) }) {
                                    Text(state.t("Hapus", "Delete"), color = AndaColors.Terracotta)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingProduct?.let { prod ->
        var name by remember(prod.id) { mutableStateOf(prod.name) }
        var enName by remember(prod.id) { mutableStateOf(prod.en) }
        var category by remember(prod.id) { mutableStateOf(prod.category) }
        var price by remember(prod.id) { mutableStateOf(prod.price.toLong().toString()) }
        var stock by remember(prod.id) { mutableStateOf(prod.stock.toString()) }
        var taxable by remember(prod.id) { mutableStateOf(prod.taxable) }
        var unlimited by remember(prod.id) { mutableStateOf(prod.unlimitedStock) }
        var active by remember(prod.id) { mutableStateOf(prod.active) }

        AlertDialog(
            onDismissRequest = { editingProduct = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(if (prod.id == 0L) state.t("Menu Baru", "New Menu Item") else state.t("Edit Menu", "Edit Menu Item"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama (Indonesia)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = enName, onValueChange = { enName = it }, label = { Text("Name (English)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(state.t("Kategori", "Category"), style = MaterialTheme.typography.labelMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        state.categories.forEach { cat ->
                            val sel = category == cat
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (sel) AndaColors.BrandForest else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier.clickable { category = cat }
                            ) {
                                Text(cat, color = if (sel) Color.White else AndaColors.InkDark, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it.filter { c -> c.isDigit() } },
                        label = { Text("Harga (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!unlimited) {
                        OutlinedTextField(
                            value = stock,
                            onValueChange = { stock = it.filter { c -> c.isDigit() } },
                            label = { Text("Stok") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = unlimited, onCheckedChange = { unlimited = it })
                        Text(state.t("Stok Tanpa Batas", "Unlimited Stock"))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = taxable, onCheckedChange = { taxable = it })
                        Text(state.t("Kena Pajak", "Taxable"))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = active, onCheckedChange = { active = it })
                        Spacer(Modifier.width(8.dp))
                        Text(state.t("Aktif di Kasir", "Active on POS"))
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    enabled = name.isNotBlank() && (price.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        onSaveProduct(
                            prod.copy(
                                name = name.trim(),
                                en = enName.trim().ifEmpty { name.trim() },
                                category = category,
                                price = price.toDoubleOrNull() ?: prod.price,
                                stock = stock.toLongOrNull() ?: prod.stock,
                                icon = prod.icon,
                                taxable = taxable,
                                unlimitedStock = unlimited,
                                active = active
                            )
                        )
                        editingProduct = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { editingProduct = null }) { Text(state.t("Batal", "Cancel")) }
            }
        )
    }

    if (showCategoryDialog) {
        var newCat by remember { mutableStateOf("") }
        var editingCatName by remember { mutableStateOf<String?>(null) }
        var categoryNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
        val listState = rememberLazyListState()
        val dialogScope = rememberCoroutineScope()

        val trimmed = newCat.trim()
        val isDuplicate = trimmed.isNotEmpty() && state.categories.any {
            it.equals(trimmed, ignoreCase = true) && !it.equals(editingCatName, ignoreCase = true)
        }
        val canSubmit = trimmed.isNotEmpty() && !isDuplicate

        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Kelola Kategori (${state.categories.size})", "Manage Categories (${state.categories.size})"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newCat,
                            onValueChange = {
                                newCat = it
                                categoryNotice = null
                            },
                            label = {
                                Text(
                                    if (editingCatName != null) state.t("Ubah Nama Kategori", "Rename Category")
                                    else state.t("Kategori Baru", "New Category")
                                )
                            },
                            isError = isDuplicate,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        PrimaryActionButton(
                            text = if (editingCatName != null) state.t("Simpan", "Save") else state.t("Tambah", "Add"),
                            enabled = canSubmit,
                            onClick = {
                                val old = editingCatName
                                onSaveCategory(old, trimmed) { res ->
                                    res.onSuccess { updated ->
                                        val successMsg = if (old != null) {
                                            state.t("Kategori \"$old\" diubah menjadi \"$trimmed\".", "Category renamed to \"$trimmed\".")
                                        } else {
                                            state.t("Kategori \"$trimmed\" berhasil ditambahkan.", "Category \"$trimmed\" added.")
                                        }
                                        categoryNotice = true to successMsg
                                        newCat = ""
                                        editingCatName = null
                                        val idx = updated.categories.indexOfFirst { it.equals(trimmed, ignoreCase = true) }
                                        if (idx >= 0) {
                                            dialogScope.launch { listState.animateScrollToItem(idx) }
                                        }
                                    }.onFailure { err ->
                                        categoryNotice = false to (err.message ?: state.t("Gagal menyimpan kategori.", "Failed to save category."))
                                    }
                                }
                            }
                        )
                    }

                    if (editingCatName != null) {
                        TextButton(
                            onClick = {
                                editingCatName = null
                                newCat = ""
                                categoryNotice = null
                            }
                        ) {
                            Text(state.t("Batal ubah \"$editingCatName\"", "Cancel rename"), color = AndaColors.MutedSage)
                        }
                    }

                    if (trimmed.isNotEmpty()) {
                        Text(
                            text = if (isDuplicate) {
                                state.t("Validasi gagal: kategori \"$trimmed\" sudah ada.", "Validation failed: \"$trimmed\" already exists.")
                            } else {
                                state.t("Kategori \"$trimmed\" belum terdaftar dan siap disimpan.", "Category \"$trimmed\" is available.")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (isDuplicate) AndaColors.Terracotta else AndaColors.LeafGreen
                            )
                        )
                    }

                    categoryNotice?.let { (ok, msg) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ok) AndaColors.SageBg else AndaColors.TerracottaBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = if (ok) AndaColors.LeafGreen else AndaColors.Terracotta
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = AndaColors.Hairline)

                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(state.categories, key = { it }) { cat ->
                            val usedCount = state.products.count { it.category.equals(cat, ignoreCase = true) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cat, style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            text = "$usedCount menu",
                                            style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.MutedSage)
                                        )
                                    }
                                    Row {
                                        TextButton(
                                            onClick = {
                                                editingCatName = cat
                                                newCat = cat
                                                categoryNotice = null
                                            }
                                        ) {
                                            Text(state.t("Ubah", "Edit"), color = AndaColors.BrandForest)
                                        }
                                        TextButton(
                                            onClick = {
                                                onDeleteCategory(cat) { res ->
                                                    res.onSuccess {
                                                        categoryNotice = true to state.t("Kategori \"$cat\" dihapus.", "Category \"$cat\" deleted.")
                                                    }.onFailure { err ->
                                                        categoryNotice = false to (err.message ?: state.t("Gagal menghapus kategori.", "Failed to delete category."))
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(state.t("Hapus", "Delete"), color = AndaColors.Terracotta)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoryDialog = false }) { Text(state.t("Tutup", "Close")) }
            }
        )
    }
}

@Composable
fun TableManagementScreen(
    state: AppState,
    onSaveTable: (originalId: String?, tableId: String, seats: Int) -> Unit,
    onDeleteTable: (String) -> Unit
) {
    var editingTable by remember { mutableStateOf<TableRecord?>(null) }
    var isNew by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        PrimaryActionButton(
            text = state.t("+ Tambah Meja", "+ Add Table"),
            onClick = {
                isNew = true
                editingTable = TableRecord(id = "M${state.tables.size + 1}", seats = 4)
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(state.tables, key = { it.id }) { tbl ->
                PaperCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(tbl.id, style = MaterialTheme.typography.titleMedium)
                            Text("${tbl.seats} ${state.t("kursi", "seats")}", style = MaterialTheme.typography.bodySmall)
                        }
                        Row {
                            TextButton(onClick = {
                                isNew = false
                                editingTable = tbl
                            }) {
                                Text(state.t("Ubah", "Edit"), color = AndaColors.BrandForest)
                            }
                            TextButton(onClick = { onDeleteTable(tbl.id) }) {
                                Text(state.t("Hapus", "Delete"), color = AndaColors.Terracotta)
                            }
                        }
                    }
                }
            }
        }
    }

    editingTable?.let { target ->
        var tableId by remember(target.id) { mutableStateOf(target.id) }
        var seats by remember(target.id) { mutableStateOf(target.seats.toString()) }
        AlertDialog(
            onDismissRequest = { editingTable = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(if (isNew) state.t("Tambah Meja", "New Table") else state.t("Edit Meja", "Edit Table"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tableId, onValueChange = { tableId = it }, label = { Text("Kode Meja (contoh: M13)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = seats,
                        onValueChange = { seats = it.filter { c -> c.isDigit() } },
                        label = { Text(state.t("Jumlah Kursi", "Seats")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    enabled = tableId.isNotBlank() && (seats.toIntOrNull() ?: 0) > 0,
                    onClick = {
                        onSaveTable(if (isNew) null else target.id, tableId.trim(), seats.toIntOrNull() ?: 4)
                        editingTable = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { editingTable = null }) { Text(state.t("Batal", "Cancel")) }
            }
        )
    }
}

