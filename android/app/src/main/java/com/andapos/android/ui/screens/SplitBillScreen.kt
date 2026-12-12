package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.CartItem
import com.andapos.android.data.CartTotals
import com.andapos.android.data.PosFormat
import com.andapos.android.data.SplitAllocationInput
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitBillScreen(
    state: AppState,
    onCalculateItemsTotals: suspend (List<CartItem>) -> Result<CartTotals>,
    onSaveSplitBill: (billId: String?, customLabel: String?, allocations: List<SplitAllocationInput>) -> Unit,
    onReturnItem: (billId: String, productId: Long) -> Unit,
    onReturnWholeBill: (billId: String) -> Unit,
    onPaySplitBill: (billId: String) -> Unit,
    onPreviewUnpaidBill: (billId: String) -> Unit,
    onBack: () -> Unit
) {
    val activeKey = PosFormat.activeCartKey(state)
    val remainingCart = state.carts[activeKey].orEmpty()
    val savedBills = state.splitBills[activeKey].orEmpty()

    var selectedBillId by remember(activeKey) { mutableStateOf<String?>(null) }
    var customLabel by remember(activeKey) { mutableStateOf("") }
    val allocations = remember(remainingCart) { mutableStateMapOf<Long, Long>() }
    var previewTotals by remember { mutableStateOf<CartTotals?>(null) }

    LaunchedEffect(savedBills) {
        if (selectedBillId != null && savedBills.none { it.id == selectedBillId }) {
            selectedBillId = null
            customLabel = ""
        }
    }

    val selectedItemsPreview = remember(remainingCart, allocations.toMap()) {
        remainingCart.mapNotNull { item ->
            val q = allocations[item.id] ?: 0L
            if (q > 0L) item.copy(qty = q.coerceAtMost(item.qty)) else null
        }
    }

    LaunchedEffect(selectedItemsPreview) {
        if (selectedItemsPreview.isEmpty()) {
            previewTotals = null
        } else {
            onCalculateItemsTotals(selectedItemsPreview).onSuccess { previewTotals = it }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
    ) {
        Surface(color = AndaColors.PaperCard, border = BorderStroke(1.dp, AndaColors.Hairline)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                TextButton(onClick = onBack) {
                    Text(state.t("Kembali", "Back"), color = AndaColors.BrandForest)
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.t("Split Bill · ${if (state.orderType == "dineIn") state.table else "Takeaway"}", "Split Bill"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = state.t("Pisah porsi pesanan ke bill terpisah", "Allocate portions into separate bills"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Section 1: Saved Split Bills
            if (savedBills.isNotEmpty()) {
                item {
                    Text(
                        text = state.t("Split Bill Tersimpan (${savedBills.size})", "Saved Split Bills (${savedBills.size})"),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                items(savedBills, key = { it.id }) { bill ->
                    val subtotal = bill.items.sumOf { it.price * it.qty }
                    PaperCard {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bill.label, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${bill.items.sumOf { it.qty }} item · ${PosFormat.idr(subtotal)}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.BrandForest)
                                )
                            }
                            StatusPill(
                                text = bill.id,
                                bgColor = AndaColors.AmberWash,
                                fgColor = AndaColors.AmberText
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        bill.items.forEach { item ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${item.qty}× ${PosFormat.cartItemName(item, state.language)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = PosFormat.idr(item.price * item.qty),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(onClick = { onReturnItem(bill.id, item.id) }) {
                                    Text(
                                        text = state.t("Kembalikan", "Return"),
                                        style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.Terracotta)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SecondaryActionButton(
                                text = state.t("Kembalikan", "Return All"),
                                borderColor = AndaColors.Terracotta,
                                textColor = AndaColors.Terracotta,
                                onClick = { onReturnWholeBill(bill.id) }
                            )
                            SecondaryActionButton(
                                text = "Unpaid",
                                onClick = { onPreviewUnpaidBill(bill.id) }
                            )
                            PrimaryActionButton(
                                text = state.t("Bayar Bill Ini", "Pay Bill"),
                                onClick = { onPaySplitBill(bill.id) }
                            )
                        }
                    }
                }
            }

            // Section 2: Allocation Studio from Remaining Cart
            item {
                PaperCard {
                    Text(
                        text = state.t("Alokasikan Porsi dari Pesanan Utama", "Allocate Portions from Main Cart"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(8.dp))

                    if (savedBills.isNotEmpty()) {
                        Text(
                            text = state.t("Tujuan Bill:", "Target Bill:"),
                            style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.MutedSage)
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isNew = selectedBillId == null
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isNew) AndaColors.BrandForest else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier.clickable { selectedBillId = null }
                            ) {
                                Text(
                                    text = state.t("+ Bill Baru", "+ New Bill"),
                                    color = if (isNew) Color.White else AndaColors.InkDark,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                            savedBills.forEach { bill ->
                                val active = selectedBillId == bill.id
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                                    border = BorderStroke(1.dp, AndaColors.Hairline),
                                    modifier = Modifier.clickable {
                                        selectedBillId = bill.id
                                        customLabel = bill.label
                                    }
                                ) {
                                    Text(
                                        text = bill.label,
                                        color = if (active) Color.White else AndaColors.InkDark,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        label = { Text(state.t("Label / Nama Tamu (opsional)", "Guest Label (optional)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    if (remainingCart.isEmpty()) {
                        Text(
                            text = state.t("Semua item pada meja ini sudah dipindahkan ke split bill.", "All items on this order are already in saved split bills."),
                            style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                        )
                    } else {
                        val totalMainQty = remainingCart.sumOf { it.qty }
                        val totalMovedQty = remainingCart.sumOf { item ->
                            (allocations[item.id] ?: 0L).coerceIn(0L, item.qty)
                        }
                        val totalLeftQty = (totalMainQty - totalMovedQty).coerceAtLeast(0L)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.t(
                                    "Bill utama: $totalMainQty porsi · Dipindah: $totalMovedQty · Sisa bill utama: $totalLeftQty",
                                    "Main bill: $totalMainQty · Moving: $totalMovedQty · Main left: $totalLeftQty"
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = if (totalMovedQty > 0L) AndaColors.BrandForest else AndaColors.MutedSage
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        remainingCart.forEach { item ->
                            val allocQty = (allocations[item.id] ?: 0L).coerceIn(0L, item.qty)
                            val liveLeft = (item.qty - allocQty).coerceAtLeast(0L)
                            val leftColor = when {
                                liveLeft == 0L -> AndaColors.Terracotta
                                allocQty > 0L -> AndaColors.BrandForest
                                else -> AndaColors.MutedSage
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = PosFormat.cartItemName(item, state.language),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${PosFormat.idr(item.price)} · ${state.t("Sisa bill utama", "Main left")}: $liveLeft" +
                                            if (allocQty > 0L) " (${state.t("asal", "was")} ${item.qty})" else "",
                                        style = MaterialTheme.typography.bodySmall.copy(color = leftColor)
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (allocQty > 0L) AndaColors.CanvasCream else AndaColors.WarmPaper,
                                        border = BorderStroke(1.dp, AndaColors.Hairline),
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clickable(enabled = allocQty > 0L) {
                                                allocations[item.id] = allocQty - 1L
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                "-",
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    color = if (allocQty > 0L) AndaColors.InkDark else AndaColors.Hairline
                                                )
                                            )
                                        }
                                    }
                                    Text(
                                        text = "$allocQty",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (liveLeft > 0L) AndaColors.BrandForest else AndaColors.WarmPaper,
                                        border = BorderStroke(1.dp, if (liveLeft > 0L) AndaColors.BrandForest else AndaColors.Hairline),
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clickable(enabled = liveLeft > 0L) {
                                                allocations[item.id] = allocQty + 1L
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                "+",
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    color = if (liveLeft > 0L) Color.White else AndaColors.Hairline
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = AndaColors.Hairline)
                        }

                        previewTotals?.let { pt ->
                            Spacer(Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(state.t("Estimasi Bill Ini (termasuk pajak)", "Estimated Bill Total (incl. tax)"), style = MaterialTheme.typography.bodyMedium)
                                Text(PosFormat.idr(pt.total), style = MaterialTheme.typography.titleMedium.copy(color = AndaColors.BrandForest))
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        val payload = allocations.entries
                            .filter { it.value > 0 }
                            .map { SplitAllocationInput(id = it.key, qty = it.value) }
                        PrimaryActionButton(
                            text = state.t("Simpan ke Split Bill", "Save Split Bill"),
                            enabled = payload.isNotEmpty(),
                            onClick = {
                                onSaveSplitBill(
                                    selectedBillId,
                                    customLabel.trim().ifEmpty { null },
                                    payload
                                )
                                allocations.clear()
                                customLabel = ""
                                selectedBillId = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

