package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.DailyRevenuePoint
import com.andapos.android.data.PosFormat
import com.andapos.android.data.TransactionQueryOptions
import com.andapos.android.data.TransactionQueryResult
import com.andapos.android.data.TransactionRecord
import com.andapos.android.data.t
import com.andapos.android.ui.components.AuthorizationPinDialog
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    state: AppState,
    refreshNonce: Int,
    onQueryTransactions: suspend (TransactionQueryOptions) -> Result<TransactionQueryResult>,
    onReprintTransaction: (TransactionRecord) -> Unit,
    onVoidTransaction: (txId: String, authorizerId: Long, pin: String, reason: String) -> Unit,
    onExportExcel: (from: String, to: String, payment: String, cashier: String, search: String) -> Unit
) {
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    var paymentFilter by remember { mutableStateOf("") }
    var cashierFilter by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var pageSize by remember { mutableStateOf(25) }
    var queryResult by remember { mutableStateOf(TransactionQueryResult()) }

    var detailTx by remember { mutableStateOf<TransactionRecord?>(null) }
    var voidTargetTx by remember { mutableStateOf<TransactionRecord?>(null) }

    LaunchedEffect(refreshNonce, page, pageSize, fromDate, toDate, paymentFilter, cashierFilter, search) {
        onQueryTransactions(
            TransactionQueryOptions(
                page = page,
                pageSize = pageSize,
                from = fromDate,
                to = toDate,
                payment = paymentFilter,
                cashier = cashierFilter,
                search = search
            )
        ).onSuccess { queryResult = it }
    }

    val sum = queryResult.summary

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
    ) {
        // Export & Filters
        item {
            PaperCard {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.t("Laporan Penjualan", "Sales Reports"), style = MaterialTheme.typography.headlineMedium)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AndaColors.BrandForest,
                        modifier = Modifier.clickable {
                            onExportExcel(fromDate, toDate, paymentFilter, cashierFilter, search)
                        }
                    ) {
                        Text(
                            state.t("Ekspor .xlsx", "Export .xlsx"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = {
                        search = it
                        page = 1
                    },
                    placeholder = { Text(state.t("Cari No Invoice (mis. INV-0042) / Meja / Menu...", "Search Invoice ID / Table...")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = fromDate,
                        onValueChange = {
                            fromDate = it
                            page = 1
                        },
                        label = { Text(state.t("Dari (YYYY-MM-DD)", "From (YYYY-MM-DD)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toDate,
                        onValueChange = {
                            toDate = it
                            page = 1
                        },
                        label = { Text(state.t("Sampai (YYYY-MM-DD)", "To (YYYY-MM-DD)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        "" to state.t("Semua Metode", "All Methods"),
                        "cash" to state.t("Tunai", "Cash"),
                        "card" to state.t("Kartu", "Card"),
                        "qris" to "QRIS"
                    ).forEach { (code, label) ->
                        val active = paymentFilter == code
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier.clickable {
                                paymentFilter = code
                                page = 1
                            }
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    val cashiers = listOf("" to state.t("Semua Kasir", "All Cashiers")) +
                        state.users.map { it.name to it.name }
                    cashiers.forEach { (code, label) ->
                        val active = cashierFilter == code
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AndaColors.LeafGreen else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier.clickable {
                                cashierFilter = code
                                page = 1
                            }
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Accounting Flow & Tax Breakdown
        item {
            val periodText = PosFormat.formatSummaryPeriod(
                fromFilter = fromDate,
                toFilter = toDate,
                minDate = sum.minDate,
                maxDate = sum.maxDate,
                fallbackMonth = queryResult.month,
                lang = state.language
            )
            PaperCard {
                Text(state.t("Ringkasan Akuntansi & Pajak", "Accounting & Tax Summary"), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${state.t("Periode data", "Data period")}: $periodText",
                    style = MaterialTheme.typography.bodySmall.copy(color = AndaColors.MutedSage)
                )
                Spacer(Modifier.height(8.dp))
                ReportStatRow(state.t("Transaksi Sah / Void", "Valid / Void Count"), "${sum.count} / ${sum.voidCount}")
                ReportStatRow(state.t("Penjualan Kotor (Gross)", "Gross Sales"), PosFormat.idr(sum.subtotal))
                ReportStatRow(state.t("Total Diskon", "Total Discounts"), "-${PosFormat.idr(sum.discount)}", AndaColors.Terracotta)
                ReportStatRow(state.t("Penjualan Bersih (Net)", "Net Sales"), PosFormat.idr(sum.sales), AndaColors.BrandForest)
                HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 6.dp))
                ReportStatRow(state.t("Dasar Kena Pajak (DPP)", "Taxable Sales"), PosFormat.idr(sum.taxable))
                ReportStatRow(state.t("Bebas Pajak", "Tax Exempt"), PosFormat.idr(sum.nonTaxable))
                ReportStatRow(state.t("Pajak Dipungut", "Tax Collected"), PosFormat.idr(sum.tax))
                ReportStatRow(state.t("Total Diterima (Incl. Pajak)", "Total Collected"), PosFormat.idr(sum.collected), AndaColors.BrandForest)
                HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 6.dp))
                ReportStatRow(
                    state.t("Tunai / Kartu / QRIS", "Cash / Card / QRIS"),
                    "${PosFormat.compactNumber(sum.cash)} / ${PosFormat.compactNumber(sum.card)} / ${PosFormat.compactNumber(sum.qris)}"
                )
            }
        }

        // Native Canvas Daily Revenue Chart (zero external chart dependencies)
        if (queryResult.daily.isNotEmpty()) {
            item {
                PaperCard {
                    Text(
                        text = state.t("Grafik Penjualan Harian (${queryResult.month})", "Daily Net Sales (${queryResult.month})"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(10.dp))
                    DailyRevenueBarChart(points = queryResult.daily)
                }
            }
        }

        // Top Items
        if (queryResult.topItems.isNotEmpty()) {
            item {
                PaperCard {
                    Text(state.t("Menu Terlaris", "Top Selling Items"), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    queryResult.topItems.take(8).forEachIndexed { idx, top ->
                        ReportStatRow(
                            "${idx + 1}. ${top.name} (×${top.qty})",
                            PosFormat.idr(top.total)
                        )
                    }
                }
            }
        }

        // Ledger Header & Page Size Selector
        item {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    state.t("Riwayat Transaksi (${queryResult.total})", "Transactions (${queryResult.total})"),
                    style = MaterialTheme.typography.titleLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 100).forEach { sz ->
                        val active = pageSize == sz
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.PaperCard,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier.clickable {
                                pageSize = sz
                                page = 1
                            }
                        ) {
                            Text(
                                text = "$sz",
                                color = if (active) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        items(queryResult.rows, key = { it.id }) { tx ->
            val isVoid = tx.status == "void"
            PaperCard(
                backgroundColor = if (isVoid) AndaColors.TerracottaBg else AndaColors.PaperCard,
                borderColor = if (isVoid) AndaColors.Terracotta else AndaColors.Hairline
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { detailTx = tx }
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tx.id, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${tx.date} ${tx.time} · ${tx.table} · ${tx.cashier}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            PosFormat.idr(tx.total),
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = if (isVoid) AndaColors.Terracotta else AndaColors.BrandForest
                            )
                        )
                        StatusPill(
                            text = if (isVoid) "VOID" else tx.payment,
                            bgColor = if (isVoid) AndaColors.Terracotta else AndaColors.CanvasCream,
                            fgColor = if (isVoid) Color.White else AndaColors.InkDark
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecondaryActionButton(text = state.t("Detail", "Detail"), onClick = { detailTx = tx })
                    SecondaryActionButton(text = state.t("Struk", "Receipt"), onClick = { onReprintTransaction(tx) })
                    if (!isVoid) {
                        SecondaryActionButton(
                            text = "Void",
                            borderColor = AndaColors.Terracotta,
                            textColor = AndaColors.Terracotta,
                            onClick = { voidTargetTx = tx }
                        )
                    }
                }
            }
        }

        if (queryResult.totalPages > 1) {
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
                    Text("$page / ${queryResult.totalPages}", style = MaterialTheme.typography.labelMedium)
                    SecondaryActionButton(
                        text = state.t("Berikutnya", "Next"),
                        enabled = page < queryResult.totalPages,
                        onClick = { if (page < queryResult.totalPages) page += 1 }
                    )
                }
            }
        }
    }

    detailTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { detailTx = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(tx.id, style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("${tx.orderId} · ${tx.date} ${tx.time}", style = MaterialTheme.typography.bodySmall)
                    Text("${state.t("Meja", "Table")}: ${tx.table} · ${state.t("Kasir", "Cashier")}: ${tx.cashier}", style = MaterialTheme.typography.bodyMedium)
                    if (tx.waiter.isNotBlank()) {
                        Text("${state.t("Pelayan", "Waiter")}: ${tx.waiter}", style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 6.dp))
                    tx.items.forEach { itemStr ->
                        Text("• $itemStr", style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 6.dp))
                    ReportStatRow("Subtotal", PosFormat.idr(tx.subtotal))
                    if (tx.discountAmount > 0) {
                        ReportStatRow("Diskon", "-${PosFormat.idr(tx.discountAmount)}", AndaColors.Terracotta)
                    }
                    ReportStatRow("Pajak", PosFormat.idr(tx.tax))
                    ReportStatRow("Total", PosFormat.idr(tx.total), AndaColors.BrandForest)
                    if (tx.status == "void") {
                        Text(
                            text = "VOID oleh ${tx.voidBy ?: "-"}: ${tx.voidReason ?: ""}",
                            color = AndaColors.Terracotta,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Cetak Struk", "Print Receipt"),
                    onClick = {
                        onReprintTransaction(tx)
                        detailTx = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { detailTx = null }) { Text(state.t("Tutup", "Close")) }
            }
        )
    }

    voidTargetTx?.let { tx ->
        AuthorizationPinDialog(
            title = "Void ${tx.id}",
            subtitle = state.t(
                "Masukkan PIN Owner/Admin dan alasan pembatalan untuk ${PosFormat.idr(tx.total)}.",
                "Enter Owner/Admin PIN and reason to void ${PosFormat.idr(tx.total)}."
            ),
            users = state.users,
            requireReason = true,
            confirmLabel = state.t("Konfirmasi Void", "Void Order"),
            onDismiss = { voidTargetTx = null },
            onSubmit = { authId, pin, reason ->
                onVoidTransaction(tx.id, authId, pin, reason)
                voidTargetTx = null
            }
        )
    }
}

@Composable
private fun DailyRevenueBarChart(points: List<DailyRevenuePoint>) {
    val maxTotal = (points.maxOfOrNull { it.total } ?: 1.0).coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val visible = points.takeLast(14)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barCount = visible.size.coerceAtLeast(1)
                val gap = 6.dp.toPx()
                val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(6f)
                visible.forEachIndexed { idx, pt ->
                    val ratio = (pt.total / maxTotal).toFloat().coerceIn(0.03f, 1f)
                    val barHeight = size.height * ratio
                    val x = idx * (barWidth + gap)
                    drawRoundRect(
                        color = AndaColors.BrandForest,
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(visible.firstOrNull()?.date?.takeLast(5) ?: "", style = MaterialTheme.typography.labelSmall)
            Text("Max: ${PosFormat.idr(maxTotal)}", style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.BrandForest))
            Text(visible.lastOrNull()?.date?.takeLast(5) ?: "", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ReportStatRow(label: String, value: String, valueColor: Color = AndaColors.InkDark) {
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

