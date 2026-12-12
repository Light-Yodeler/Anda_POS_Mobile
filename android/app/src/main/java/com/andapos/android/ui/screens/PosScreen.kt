package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.CartItem
import com.andapos.android.data.CartTotals
import com.andapos.android.data.PosFormat
import com.andapos.android.data.ProductRecord
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PosScreen(
    state: AppState,
    totals: CartTotals,
    onSetOrderContext: (orderType: String, tableId: String) -> Unit,
    onSetWaiter: (String) -> Unit,
    onAddProduct: (Long) -> Unit,
    onChangeQty: (Long, Long) -> Unit,
    onClearCart: () -> Unit,
    onAddMisc: (name: String, price: Double, qty: Long, taxable: Boolean) -> Unit,
    onSetOrderDiscount: (String?) -> Unit,
    onSetItemDiscount: (productId: Long, discountOptionId: String?) -> Unit,
    onTransferTable: (source: String, target: String) -> Unit,
    onOpenSplitBill: () -> Unit,
    onOpenPayment: () -> Unit,
    onPreviewUnpaid: () -> Unit,
    onOpenShiftScreen: () -> Unit
) {
    val activeKey = PosFormat.activeCartKey(state)
    val cart = state.carts[activeKey].orEmpty()
    val meta = state.orderMeta[activeKey]
    val splitCount = state.splitBills[activeKey].orEmpty().size
    val cartCount = cart.sumOf { it.qty }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var showCartSheet by remember { mutableStateOf(false) }
    var showTablePicker by remember { mutableStateOf(false) }
    var showWaiterDialog by remember { mutableStateOf(false) }
    var showMiscDialog by remember { mutableStateOf(false) }
    var showOrderDiscountDialog by remember { mutableStateOf(false) }
    var itemForDiscount by remember { mutableStateOf<CartItem?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }

    val filteredProducts = remember(state.products, searchQuery, selectedCategory, state.language) {
        val q = searchQuery.trim().lowercase()
        state.products.filter { p ->
            p.active &&
                (selectedCategory == "ALL" || p.category.equals(selectedCategory, ignoreCase = true)) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.en.lowercase().contains(q) || p.category.lowercase().contains(q))
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
    ) {
        val isWideTablet = maxWidth >= 760.dp

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!state.shift.open) {
                        Surface(
                            color = AndaColors.AmberWash,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenShiftScreen)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = state.t(
                                        "Shift kasir belum dibuka. Buka shift untuk mulai transaksi.",
                                        "Cashier shift is closed. Open shift before taking orders."
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.AmberText),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = state.t("Buka Shift", "Open Shift"),
                                    style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.BrandForest)
                                )
                            }
                        }
                    }

                    // Order type, table, waiter, and table transfer strip
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        val isDineIn = state.orderType == "dineIn"
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isDineIn) AndaColors.BrandForest else AndaColors.PaperCard,
                            border = BorderStroke(1.dp, if (isDineIn) AndaColors.BrandForest else AndaColors.Hairline),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable {
                                    onSetOrderContext("dineIn", state.table)
                                    if (state.orderMeta["table:${state.table}"]?.waiter.isNullOrBlank()) {
                                        showWaiterDialog = true
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text("Dine In", color = if (isDineIn) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (!isDineIn) AndaColors.BrandForest else AndaColors.PaperCard,
                            border = BorderStroke(1.dp, if (!isDineIn) AndaColors.BrandForest else AndaColors.Hairline),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable { onSetOrderContext("takeaway", state.table) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text("Takeaway", color = if (!isDineIn) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (isDineIn) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AndaColors.AmberWash,
                                border = BorderStroke(1.dp, AndaColors.ReceiptBorder),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clickable { showTablePicker = true }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = state.t("Meja ${state.table}", "Table ${state.table}"),
                                        style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.InkDark)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AndaColors.PaperCard,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clickable { showWaiterDialog = true }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = meta?.waiter?.ifBlank { state.t("Pelayan", "Waiter") } ?: state.t("Pelayan", "Waiter"),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }

                            if (PosFormat.allOpenItems(state, activeKey).isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AndaColors.PaperCard,
                                    border = BorderStroke(1.dp, AndaColors.BrandForest),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clickable { showTransferDialog = true }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = state.t("Pindah Meja", "Move Table"),
                                            style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.BrandForest)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Search box
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(state.t("Cari menu makanan atau minuman...", "Search menu items...")) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text(state.t("Hapus", "Clear"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    )

                    // Categories row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        val cats = listOf("ALL" to state.t("Semua", "All")) + state.categories.map { it to it }
                        cats.forEach { (catId, label) ->
                            val selected = selectedCategory == catId
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) AndaColors.LeafGreen else AndaColors.PaperCard,
                                border = BorderStroke(1.dp, if (selected) AndaColors.LeafGreen else AndaColors.Hairline),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clickable { selectedCategory = catId }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color.White else AndaColors.InkDark,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    // Menu Grid
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 2.dp,
                            bottom = if (!isWideTablet) 96.dp else 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredProducts, key = { it.id }) { product ->
                            val inCartQty = cart.firstOrNull { it.id == product.id }?.qty ?: 0L
                            val reserved = PosFormat.reservedByProduct(state, product.id)
                            val remaining = if (product.unlimitedStock) Long.MAX_VALUE else (product.stock - reserved).coerceAtLeast(0)
                            ProductMenuCard(
                                product = product,
                                language = state.language,
                                inCartQty = inCartQty,
                                remainingStock = remaining,
                                onAdd = { onAddProduct(product.id) }
                            )
                        }
                    }
                }

                // Bottom sticky cart summary dock on phones (SUNMI V2 360dp portrait)
                if (!isWideTablet) {
                    Surface(
                        color = AndaColors.BrandForest,
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { showCartSheet = true }
                            ) {
                                Text(
                                    text = "$cartCount item${if (splitCount > 0) " · $splitCount split" else ""}",
                                    style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFD5E4DA))
                                )
                                Text(
                                    text = PosFormat.idr(totals.total),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            SecondaryActionButton(
                                text = state.t("Keranjang", "Cart"),
                                borderColor = Color(0x55FFFFFF),
                                textColor = Color.White,
                                onClick = { showCartSheet = true }
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onOpenPayment,
                                enabled = cart.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AndaColors.SunAmber,
                                    contentColor = AndaColors.InkDark,
                                    disabledContainerColor = Color(0x44FFFFFF),
                                    disabledContentColor = Color(0x99FFFFFF)
                                ),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text(state.t("Bayar", "Pay"), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // 2-pane fixed cart drawer on wide landscape tablets
            if (isWideTablet) {
                Surface(
                    color = AndaColors.PaperCard,
                    border = BorderStroke(1.dp, AndaColors.Hairline),
                    modifier = Modifier
                        .width(350.dp)
                        .fillMaxHeight()
                ) {
                    CartPanelContent(
                        state = state,
                        cart = cart,
                        totals = totals,
                        splitCount = splitCount,
                        onChangeQty = onChangeQty,
                        onClearCart = onClearCart,
                        onOpenMisc = { showMiscDialog = true },
                        onOpenOrderDiscount = { showOrderDiscountDialog = true },
                        onOpenItemDiscount = { itemForDiscount = it },
                        onOpenSplitBill = onOpenSplitBill,
                        onPreviewUnpaid = onPreviewUnpaid,
                        onOpenPayment = onOpenPayment
                    )
                }
            }
        }
    }

    if (showCartSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCartSheet = false },
            sheetState = sheetState,
            containerColor = AndaColors.PaperCard
        ) {
            Box(modifier = Modifier.heightIn(max = 620.dp)) {
                CartPanelContent(
                    state = state,
                    cart = cart,
                    totals = totals,
                    splitCount = splitCount,
                    onChangeQty = onChangeQty,
                    onClearCart = {
                        onClearCart()
                        showCartSheet = false
                    },
                    onOpenMisc = { showMiscDialog = true },
                    onOpenOrderDiscount = { showOrderDiscountDialog = true },
                    onOpenItemDiscount = { itemForDiscount = it },
                    onOpenSplitBill = {
                        showCartSheet = false
                        onOpenSplitBill()
                    },
                    onPreviewUnpaid = onPreviewUnpaid,
                    onOpenPayment = {
                        showCartSheet = false
                        onOpenPayment()
                    }
                )
            }
        }
    }

    if (showTablePicker) {
        val displayTables = remember(state.tables, state.carts, state.splitBills) {
            PosFormat.floorTables(state)
        }
        val currentHasOpenOrder = PosFormat.allOpenItems(state, "table:${state.table}").isNotEmpty()
        AlertDialog(
            onDismissRequest = { showTablePicker = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Pilih Meja", "Select Table"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (currentHasOpenOrder) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AndaColors.AmberWash,
                            border = BorderStroke(1.dp, AndaColors.ReceiptBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Text(
                                    text = state.t(
                                        "Meja ${state.table} sedang memiliki pesanan aktif. Untuk memindahkan pesanan ke meja lain, pakai Pindah Pesanan.",
                                        "Table ${state.table} has an active order. Use Move Order to transfer it to another table."
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.InkDark)
                                )
                                SecondaryActionButton(
                                    text = state.t("Pindah Pesanan ${state.table}", "Move ${state.table} Order"),
                                    onClick = {
                                        showTablePicker = false
                                        showTransferDialog = true
                                    }
                                )
                            }
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 300.dp)
                    ) {
                        items(displayTables, key = { it.id }) { table ->
                            val occupied = PosFormat.allOpenItems(state, "table:${table.id}").isNotEmpty()
                            val selected = state.table == table.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    selected -> AndaColors.BrandForest
                                    occupied -> AndaColors.AmberWash
                                    else -> AndaColors.CanvasCream
                                },
                                border = BorderStroke(1.dp, if (selected) AndaColors.BrandForest else AndaColors.Hairline),
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .clickable {
                                        onSetOrderContext("dineIn", table.id)
                                        showTablePicker = false
                                    }
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    Text(
                                        text = table.id,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = if (selected) Color.White else AndaColors.InkDark
                                        )
                                    )
                                    Text(
                                        text = "${table.seats} ${state.t("kursi", "seats")}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (selected) Color(0xFFD5E4DA) else AndaColors.MutedSage
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTablePicker = false }) {
                    Text(state.t("Tutup", "Close"))
                }
            }
        )
    }

    if (showWaiterDialog) {
        var waiterInput by remember(meta?.waiter) { mutableStateOf(meta?.waiter ?: "") }
        AlertDialog(
            onDismissRequest = { showWaiterDialog = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Nama Pelayan Meja ${state.table}", "Waiter for Table ${state.table}"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                OutlinedTextField(
                    value = waiterInput,
                    onValueChange = { waiterInput = it },
                    label = { Text(state.t("Nama Pelayan", "Waiter Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    onClick = {
                        onSetWaiter(waiterInput)
                        showWaiterDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showWaiterDialog = false }) {
                    Text(state.t("Lewati", "Skip"), color = AndaColors.MutedSage)
                }
            }
        )
    }

    if (showMiscDialog) {
        var name by remember { mutableStateOf("") }
        var price by remember { mutableStateOf("") }
        var qty by remember { mutableStateOf("1") }
        var taxable by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showMiscDialog = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Item Tambahan / Lainnya", "Miscellaneous Item"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(state.t("Nama Item", "Item Name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it.filter { ch -> ch.isDigit() } },
                        label = { Text(state.t("Harga (Rp)", "Price (IDR)")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = taxable, onCheckedChange = { taxable = it })
                        Text(state.t("Kena Pajak (${state.settings.taxRate.toInt()}%)", "Taxable (${state.settings.taxRate.toInt()}%)"))
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Tambahkan", "Add Item"),
                    enabled = name.isNotBlank() && (price.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        onAddMisc(
                            name.trim(),
                            price.toDoubleOrNull() ?: 0.0,
                            (qty.toLongOrNull() ?: 1L).coerceAtLeast(1L),
                            taxable
                        )
                        showMiscDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showMiscDialog = false }) {
                    Text(state.t("Batal", "Cancel"), color = AndaColors.MutedSage)
                }
            }
        )
    }

    if (showOrderDiscountDialog) {
        AlertDialog(
            onDismissRequest = { showOrderDiscountDialog = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Diskon Pesanan", "Order Discount"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (meta?.discountId == null) AndaColors.BrandForest else AndaColors.CanvasCream,
                        border = BorderStroke(1.dp, AndaColors.Hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSetOrderDiscount(null)
                                showOrderDiscountDialog = false
                            }
                    ) {
                        Text(
                            text = state.t("Tanpa Diskon", "No Discount"),
                            color = if (meta?.discountId == null) Color.White else AndaColors.InkDark,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    state.settings.discountOptions.forEach { opt ->
                        val active = meta?.discountId == opt.id
                        val detail = if (opt.type == "percent") "${opt.value.toInt()}%" else PosFormat.idr(opt.value)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetOrderDiscount(opt.id)
                                    showOrderDiscountDialog = false
                                }
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    opt.label,
                                    color = if (active) Color.White else AndaColors.InkDark,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(detail, color = if (active) Color(0xFFD5E4DA) else AndaColors.MutedSage)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOrderDiscountDialog = false }) {
                    Text(state.t("Tutup", "Close"))
                }
            }
        )
    }

    itemForDiscount?.let { target ->
        AlertDialog(
            onDismissRequest = { itemForDiscount = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(PosFormat.cartItemName(target, state.language), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (target.itemDiscount == null) AndaColors.BrandForest else AndaColors.CanvasCream,
                        border = BorderStroke(1.dp, AndaColors.Hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSetItemDiscount(target.id, null)
                                itemForDiscount = null
                            }
                    ) {
                        Text(
                            text = state.t("Hapus Diskon Item", "Clear Item Discount"),
                            color = if (target.itemDiscount == null) Color.White else AndaColors.InkDark,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    state.settings.discountOptions.forEach { opt ->
                        val active = target.itemDiscount?.id == opt.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetItemDiscount(target.id, opt.id)
                                    itemForDiscount = null
                                }
                        ) {
                            Text(
                                text = opt.label,
                                color = if (active) Color.White else AndaColors.InkDark,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { itemForDiscount = null }) {
                    Text(state.t("Tutup", "Close"))
                }
            }
        )
    }

    if (showTransferDialog) {
        TransferTableDialog(
            state = state,
            sourceTable = state.table,
            onDismiss = { showTransferDialog = false },
            onTransfer = { target ->
                onTransferTable(state.table, target)
                showTransferDialog = false
            }
        )
    }
}

@Composable
private fun ProductMenuCard(
    product: ProductRecord,
    language: String,
    inCartQty: Long,
    remainingStock: Long,
    onAdd: () -> Unit
) {
    val outOfStock = !product.unlimitedStock && remainingStock <= 0
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (outOfStock) AndaColors.WarmPaper else AndaColors.PaperCard,
        border = BorderStroke(
            width = if (inCartQty > 0) 1.5.dp else 1.dp,
            color = if (inCartQty > 0) AndaColors.BrandForest else AndaColors.Hairline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !outOfStock, onClick = onAdd)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = PosFormat.productName(product, language),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 40.dp)
            )

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = PosFormat.idr(product.price),
                    style = MaterialTheme.typography.labelLarge.copy(color = AndaColors.BrandForest),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                if (inCartQty > 0) {
                    StatusPill(
                        text = "×$inCartQty",
                        bgColor = AndaColors.BrandForest,
                        fgColor = Color.White
                    )
                } else if (!product.unlimitedStock || outOfStock) {
                    StatusPill(
                        text = if (outOfStock) (if (language == "en") "Out" else "Habis")
                        else "${if (language == "en") "Stock" else "Stok"} $remainingStock",
                        bgColor = if (outOfStock) AndaColors.TerracottaBg
                        else if (remainingStock <= 5) AndaColors.AmberWash
                        else AndaColors.CanvasCream,
                        fgColor = if (outOfStock) AndaColors.Terracotta
                        else if (remainingStock <= 5) AndaColors.AmberText
                        else AndaColors.MutedSage
                    )
                }
            }
            Text(
                text = if (!product.taxable) (if (language == "en") "No tax" else "Bebas pajak") else product.category,
                style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.MutedSage),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CartPanelContent(
    state: AppState,
    cart: List<CartItem>,
    totals: CartTotals,
    splitCount: Int,
    onChangeQty: (Long, Long) -> Unit,
    onClearCart: () -> Unit,
    onOpenMisc: () -> Unit,
    onOpenOrderDiscount: () -> Unit,
    onOpenItemDiscount: (CartItem) -> Unit,
    onOpenSplitBill: () -> Unit,
    onPreviewUnpaid: () -> Unit,
    onOpenPayment: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = if (state.orderType == "dineIn") "Dine In · ${state.table}" else "Takeaway",
                    style = MaterialTheme.typography.titleLarge
                )
                if (splitCount > 0) {
                    Text(
                        text = "$splitCount ${state.t("split bill tersimpan", "saved split bills")}",
                        style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.AmberText)
                    )
                }
            }
            if (cart.isNotEmpty()) {
                TextButton(onClick = onClearCart) {
                    Text(
                        text = state.t("Kosongkan", "Clear"),
                        style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.Terracotta)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Quick action row inside cart: Misc, Diskon, Split Bill
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AndaColors.CanvasCream,
                border = BorderStroke(1.dp, AndaColors.Hairline),
                modifier = Modifier.clickable(onClick = onOpenMisc)
            ) {
                Text(
                    text = state.t("+ Tambahan", "+ Misc"),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (totals.orderDiscountAmount > 0) AndaColors.AmberWash else AndaColors.CanvasCream,
                border = BorderStroke(1.dp, AndaColors.Hairline),
                modifier = Modifier.clickable(onClick = onOpenOrderDiscount)
            ) {
                Text(
                    text = state.t("Diskon", "Discount"),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (splitCount > 0) AndaColors.AmberWash else AndaColors.CanvasCream,
                border = BorderStroke(1.dp, AndaColors.Hairline),
                modifier = Modifier.clickable(onClick = onOpenSplitBill)
            ) {
                Text(
                    text = "Split Bill",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (cart.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Text(
                    text = state.t(
                        "Belum ada item di keranjang. Ketuk menu untuk menambahkan pesanan.",
                        "Cart is empty. Tap items to start an order."
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(cart, key = { it.id }) { item ->
                    PaperCard(
                        backgroundColor = AndaColors.CanvasCream,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = PosFormat.cartItemName(item, state.language),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${PosFormat.idr(item.price)} × ${item.qty}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = AndaColors.PaperCard,
                                    border = BorderStroke(1.dp, AndaColors.Hairline),
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clickable { onChangeQty(item.id, -1) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("-", style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                                Text(
                                    text = "${item.qty}",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = AndaColors.BrandForest,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clickable { onChangeQty(item.id, 1) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("+", style = MaterialTheme.typography.titleMedium.copy(color = Color.White))
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Text(
                                text = item.itemDiscount?.label ?: state.t("+ Diskon Item", "+ Item Discount"),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (item.itemDiscount != null) AndaColors.AmberText else AndaColors.LeafGreen
                                ),
                                modifier = Modifier.clickable { onOpenItemDiscount(item) }
                            )
                            Text(
                                text = PosFormat.idr(item.price * item.qty),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))

        TotalLine(state.t("Subtotal", "Subtotal"), PosFormat.idr(totals.subtotal))
        if (totals.discountAmount > 0) {
            TotalLine(
                "${state.t("Diskon", "Discount")}${if (totals.discountLabel.isNotBlank()) " (${totals.discountLabel})" else ""}",
                "-${PosFormat.idr(totals.discountAmount)}",
                valueColor = AndaColors.Terracotta
            )
        }
        TotalLine(
            "${state.t("Pajak", "Tax")} (${totals.taxRate.toInt()}%)",
            PosFormat.idr(totals.tax)
        )
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Text("Total", style = MaterialTheme.typography.titleLarge)
            Text(
                PosFormat.idr(totals.total),
                style = MaterialTheme.typography.titleLarge.copy(color = AndaColors.BrandForest)
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SecondaryActionButton(
                text = "Unpaid",
                enabled = cart.isNotEmpty(),
                onClick = onPreviewUnpaid,
                modifier = Modifier.weight(0.9f)
            )
            PrimaryActionButton(
                text = state.t("Bayar Sekarang", "Proceed Pay"),
                enabled = cart.isNotEmpty(),
                onClick = onOpenPayment,
                modifier = Modifier.weight(1.4f)
            )
        }
    }
}

@Composable
private fun TotalLine(label: String, value: String, valueColor: Color = AndaColors.InkDark) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(color = valueColor, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun TransferTableDialog(
    state: AppState,
    sourceTable: String,
    onDismiss: () -> Unit,
    onTransfer: (targetTable: String) -> Unit
) {
    val targets = state.tables.filter { !it.id.equals(sourceTable, ignoreCase = true) }
    var customTarget by remember(sourceTable) { mutableStateOf("") }
    val normalizedCustom = customTarget.trim().uppercase()
    val customValid = normalizedCustom.isNotEmpty() && !normalizedCustom.equals(sourceTable, ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AndaColors.PaperCard,
        title = { Text(state.t("Pindah Pesanan $sourceTable Ke:", "Move $sourceTable Order To:"), style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = customTarget,
                        onValueChange = { customTarget = it },
                        label = { Text(state.t("Kode meja tujuan (mis. M22)", "Target table (e.g. M22)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryActionButton(
                        text = state.t("Pindah", "Move"),
                        enabled = customValid,
                        onClick = { onTransfer(normalizedCustom) }
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 260.dp)
                ) {
                    items(targets, key = { it.id }) { tbl ->
                        val occupied = PosFormat.allOpenItems(state, "table:${tbl.id}").isNotEmpty()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (occupied) AndaColors.AmberWash else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onTransfer(tbl.id) }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Text(tbl.id, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (occupied) state.t("Gabung", "Merge") else state.t("Kosong", "Empty"),
                                    style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.MutedSage)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(state.t("Batal", "Cancel"), color = AndaColors.MutedSage)
            }
        }
    )
}

