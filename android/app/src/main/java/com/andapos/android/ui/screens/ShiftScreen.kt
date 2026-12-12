package com.andapos.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.andapos.android.data.LiveShiftDashboard
import com.andapos.android.data.PosFormat
import com.andapos.android.data.ShiftQueryOptions
import com.andapos.android.data.ShiftQueryResult
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@Composable
fun ShiftScreen(
    state: AppState,
    dashboard: LiveShiftDashboard,
    onStartShift: (name: String, openingCash: Double) -> Unit,
    onEndShift: (closingCash: Double) -> Unit,
    onQueryShifts: suspend (ShiftQueryOptions) -> Result<ShiftQueryResult>
) {
    var shiftName by remember(dashboard.suggestedShiftName) { mutableStateOf(dashboard.suggestedShiftName) }
    var openingCash by remember { mutableStateOf("200000") }
    var closingCash by remember(dashboard.expectedCash) { mutableStateOf(dashboard.expectedCash.toLong().toString()) }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var history by remember { mutableStateOf(ShiftQueryResult()) }

    LaunchedEffect(state.shift.open, state.shift.lastShiftId, page, search) {
        onQueryShifts(ShiftQueryOptions(page = page, pageSize = 10, search = search))
            .onSuccess { history = it }
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
    ) {
        // Active Shift or Open Shift Card
        item {
            if (!state.shift.open) {
                PaperCard {
                    Text(state.t("Buka Shift Kasir", "Open Cashier Shift"), style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = shiftName,
                        onValueChange = { shiftName = it },
                        label = { Text(state.t("Nama Shift", "Shift Name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = openingCash,
                        onValueChange = { openingCash = it.filter { c -> c.isDigit() } },
                        label = { Text(state.t("Modal Kas Awal (Rp)", "Opening Cash Drawer (IDR)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryActionButton(
                        text = state.t("Mulai Shift Sekarang", "Start Shift"),
                        onClick = {
                            onStartShift(
                                shiftName.ifBlank { dashboard.suggestedShiftName },
                                openingCash.toDoubleOrNull() ?: 0.0
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                val actual = closingCash.toDoubleOrNull() ?: 0.0
                val diff = actual - dashboard.expectedCash
                PaperCard(borderColor = AndaColors.LeafGreen) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(state.shift.name ?: "Shift Aktif", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "${state.shift.id ?: ""} · ${state.shift.cashierName ?: ""}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        StatusPill(state.t("Aktif", "Open"), AndaColors.SageBg, AndaColors.LeafGreen)
                    }

                    Spacer(Modifier.height(10.dp))
                    ShiftRow(state.t("Modal Awal", "Opening Cash"), PosFormat.idr(state.shift.openingCash ?: 0.0))
                    ShiftRow(state.t("Penjualan Tunai", "Cash Sales"), PosFormat.idr(dashboard.activeShiftPayments.cash))
                    ShiftRow(state.t("Kartu / QRIS", "Card / QRIS"), PosFormat.idr(dashboard.activeShiftPayments.card + dashboard.activeShiftPayments.qris))
                    ShiftRow(state.t("Kas Diharapkan", "Expected Drawer"), PosFormat.idr(dashboard.expectedCash))

                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))

                    OutlinedTextField(
                        value = closingCash,
                        onValueChange = { closingCash = it.filter { c -> c.isDigit() } },
                        label = { Text(state.t("Hitung Uang Fisik Kasir (Rp)", "Counted Cash Drawer (IDR)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    ShiftRow(
                        state.t("Selisih Kas", "Variance"),
                        PosFormat.idr(diff),
                        valueColor = if (diff < 0) AndaColors.Terracotta else AndaColors.LeafGreen
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryActionButton(
                        text = state.t("Tutup Shift & Simpan Rekonsiliasi", "Close Shift & Reconcile"),
                        containerColor = AndaColors.Terracotta,
                        onClick = { onEndShift(actual) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Today Summary Cards
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PaperCard(modifier = Modifier.weight(1f)) {
                    Text(state.t("Omzet Hari Ini", "Today's Sales"), style = MaterialTheme.typography.bodySmall)
                    Text(PosFormat.idr(dashboard.todaySales), style = MaterialTheme.typography.titleMedium.copy(color = AndaColors.BrandForest))
                    Text("${dashboard.todayCount} transaksi (${dashboard.todayVoidCount} void)", style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.MutedSage))
                }
                PaperCard(modifier = Modifier.weight(1f)) {
                    Text(state.t("Omzet Shift Aktif", "Active Shift Sales"), style = MaterialTheme.typography.bodySmall)
                    Text(PosFormat.idr(dashboard.activeShiftSales), style = MaterialTheme.typography.titleMedium.copy(color = AndaColors.BrandForest))
                    Text("${dashboard.activeShiftCount} transaksi", style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.MutedSage))
                }
            }
        }

        // Shift History Search & Pagination
        item {
            Text(state.t("Riwayat Shift (${history.total})", "Shift History (${history.total})"), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = search,
                onValueChange = {
                    search = it
                    page = 1
                },
                placeholder = { Text(state.t("Cari ID shift (mis. SHF-0001) atau nama kasir...", "Search shift ID or cashier...")) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (history.rows.isEmpty()) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.t(
                            "Belum ada riwayat shift yang tersimpan. Shift muncul di sini setelah ditutup.",
                            "No shift history yet. Closed shifts appear here after reconciliation."
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                    )
                }
            }
        }

        items(history.rows, key = { it.id }) { s ->
            PaperCard {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("${s.name} · ${s.id}", style = MaterialTheme.typography.titleMedium)
                        Text("${s.cashierName} · ${s.transactionCount} transaksi", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(PosFormat.idr(s.sales), style = MaterialTheme.typography.labelLarge.copy(color = AndaColors.BrandForest))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Awal: ${PosFormat.idr(s.openingCash)} · Diharapkan: ${PosFormat.idr(s.expectedCash)} · Tutup: ${PosFormat.idr(s.closingCash)} · Selisih: ${PosFormat.idr(s.difference)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (history.totalPages > 1) {
            item {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SecondaryActionButton(
                        text = state.t("Sebelumnya", "Prev"),
                        enabled = page > 1,
                        onClick = { if (page > 1) page -= 1 }
                    )
                    Text("$page / ${history.totalPages}", style = MaterialTheme.typography.labelMedium)
                    SecondaryActionButton(
                        text = state.t("Berikutnya", "Next"),
                        enabled = page < history.totalPages,
                        onClick = { if (page < history.totalPages) page += 1 }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftRow(label: String, value: String, valueColor: Color = AndaColors.InkDark) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage),
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(color = valueColor, fontWeight = FontWeight.SemiBold))
    }
}

