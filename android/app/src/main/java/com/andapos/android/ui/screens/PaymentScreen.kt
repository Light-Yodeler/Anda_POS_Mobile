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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.CartItem
import com.andapos.android.data.CartTotals
import com.andapos.android.data.PosFormat
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentScreen(
    state: AppState,
    billId: String?,
    defaultTotals: CartTotals,
    onCalculateItemsTotals: suspend (List<CartItem>) -> Result<CartTotals>,
    onCompletePayment: (billId: String?, method: String, tendered: Double?, cardRef: String?) -> Unit,
    onPreviewUnpaid: (billId: String?) -> Unit,
    onBack: () -> Unit,
    isSubmitting: Boolean = false
) {
    val activeKey = PosFormat.activeCartKey(state)
    val targetSplitBill = remember(state, activeKey, billId) {
        if (billId == null) null
        else state.splitBills[activeKey].orEmpty().firstOrNull { it.id == billId }
    }
    val targetItems = targetSplitBill?.items ?: state.carts[activeKey].orEmpty()

    var loadedSplitTotals by remember(billId) { mutableStateOf<CartTotals?>(null) }
    LaunchedEffect(billId, targetItems) {
        if (billId == null) {
            loadedSplitTotals = null
        } else if (targetItems.isEmpty()) {
            loadedSplitTotals = CartTotals()
        } else {
            onCalculateItemsTotals(targetItems).onSuccess { loadedSplitTotals = it }
        }
    }

    val billTotals = if (billId == null) defaultTotals else (loadedSplitTotals ?: CartTotals())
    val totalsReady = billId == null || loadedSplitTotals != null

    var method by remember { mutableStateOf("cash") }
    var tenderedText by remember(billId, totalsReady) {
        mutableStateOf(
            if (totalsReady) PosFormat.formatDecimalInput(billTotals.total) else ""
        )
    }
    var cardRef by remember { mutableStateOf("") }

    val tenderedAmount = tenderedText.toDoubleOrNull() ?: 0.0
    val changeAmount = tenderedAmount - billTotals.total
    val cashEnough = totalsReady && (method != "cash" || tenderedAmount >= billTotals.total)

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
                        text = targetSplitBill?.label ?: state.t("Pembayaran Tagihan", "Order Payment"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${if (state.orderType == "dineIn") "Meja ${state.table}" else "Takeaway"} · ${targetItems.sumOf { it.qty }} item",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                SecondaryActionButton(
                    text = "Unpaid",
                    onClick = { onPreviewUnpaid(billId) }
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            // Total Summary Hero
            PaperCard(
                backgroundColor = AndaColors.BrandForest,
                borderColor = AndaColors.BrandForest
            ) {
                Text(
                    text = state.t("Total Tagihan", "Total Due"),
                    style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFFD5E4DA))
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (totalsReady) PosFormat.idr(billTotals.total) else "...",
                    style = MaterialTheme.typography.displayLarge.copy(color = Color.White)
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Subtotal ${PosFormat.idr(billTotals.subtotal)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFD5E4DA))
                    )
                    Text(
                        "${state.t("Pajak", "Tax")} ${PosFormat.idr(billTotals.tax)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFD5E4DA))
                    )
                }
            }

            // Payment Method Selection
            PaperCard {
                Text(state.t("Metode Pembayaran", "Payment Method"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        "cash" to state.t("Tunai", "Cash"),
                        "card" to state.t("Kartu", "Card"),
                        "qris" to "QRIS"
                    ).forEach { (code, label) ->
                        val active = method == code
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, if (active) AndaColors.BrandForest else AndaColors.Hairline),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { method = code }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) Color.White else AndaColors.InkDark,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            if (method == "cash") {
                PaperCard {
                    Text(state.t("Uang Diterima", "Cash Tendered"), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tenderedText,
                        onValueChange = { tenderedText = PosFormat.filterDecimalInput(it) },
                        label = { Text(state.t("Nominal Tunai (Rp)", "Cash Amount (IDR)")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AndaColors.AmberWash,
                            border = BorderStroke(1.dp, AndaColors.ReceiptBorder),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable(enabled = totalsReady) {
                                    tenderedText = PosFormat.formatDecimalInput(billTotals.total)
                                }
                        ) {
                            Text(
                                text = state.t("Uang Pas", "Exact Cash"),
                                style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.InkDark),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }

                        listOf(100L, 500L, 1_000L, 5_000L, 10_000L, 20_000L, 50_000L, 100_000L).forEach { denom ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clickable {
                                        val next = (tenderedText.toDoubleOrNull() ?: 0.0) + denom
                                        tenderedText = PosFormat.formatDecimalInput(next)
                                    }
                            ) {
                                Text(
                                    text = "+${PosFormat.compactNumber(denom.toDouble())}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AndaColors.WarmPaper,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable { tenderedText = "0" }
                        ) {
                            Text(
                                text = "Reset 0",
                                style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.MutedSage),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (changeAmount >= 0) state.t("Kembalian", "Change") else state.t("Kurang", "Short"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = PosFormat.idr(kotlin.math.abs(changeAmount)),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                color = if (changeAmount >= 0) AndaColors.LeafGreen else AndaColors.Terracotta,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            } else if (method == "card") {
                PaperCard {
                    Text(state.t("Pembayaran Kartu (Debit/Kredit)", "Card Payment"), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = cardRef,
                        onValueChange = { cardRef = it },
                        label = { Text(state.t("Nomor Referensi / EDC (opsional)", "EDC / Approval Ref (optional)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                PaperCard {
                    Text("QRIS", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.t(
                            "Pastikan pembayaran QRIS pelanggan sejumlah ${PosFormat.idr(billTotals.total)} sudah berhasil terkonfirmasi.",
                            "Confirm customer QRIS payment of ${PosFormat.idr(billTotals.total)} is settled."
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            PrimaryActionButton(
                text = state.t("Selesaikan Pembayaran", "Complete Payment"),
                enabled = !isSubmitting && targetItems.isNotEmpty() && cashEnough,
                onClick = {
                    onCompletePayment(
                        billId,
                        method,
                        if (method == "cash") tenderedAmount else null,
                        if (method == "card") cardRef.trim().ifEmpty { null } else null
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

