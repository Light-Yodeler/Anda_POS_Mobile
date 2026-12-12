package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppSettings
import com.andapos.android.data.AppState
import com.andapos.android.data.DiscountOption
import com.andapos.android.data.PosFormat
import com.andapos.android.data.t
import com.andapos.android.printer.PairedPrinterDevice
import com.andapos.android.printer.SunmiStatus
import com.andapos.android.ui.components.AuthorizationPinDialog
import com.andapos.android.ui.components.BrandLogoMark
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: AppState,
    sunmiStatus: SunmiStatus,
    pairedBluetoothDevices: List<PairedPrinterDevice>,
    onRefreshBluetooth: () -> Unit,
    onSaveSettings: (AppSettings) -> Unit,
    onPickBrandLogo: () -> Unit,
    onTestPrint: () -> Unit,
    onBackupDb: () -> Unit,
    onRestoreDb: (ownerPin: String) -> Unit,
    onExportAndamenu: () -> Unit,
    onImportAndamenu: (ownerPin: String) -> Unit,
    onResetTransactions: (ownerPin: String) -> Unit
) {
    var lastSyncedSettings by remember { mutableStateOf(state.settings) }
    var draft by remember { mutableStateOf(state.settings) }
    var taxRateText by remember { mutableStateOf(PosFormat.formatDecimalInput(state.settings.taxRate)) }
    var showAddDiscount by remember { mutableStateOf(false) }
    var pendingPinAction by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.settings) {
        if (state.settings != lastSyncedSettings) {
            val logoOnlyUpdated =
                state.settings == lastSyncedSettings.copy(brandLogo = state.settings.brandLogo)
            if (logoOnlyUpdated && draft != lastSyncedSettings) {
                draft = draft.copy(brandLogo = state.settings.brandLogo)
            } else {
                draft = state.settings
                taxRateText = PosFormat.formatDecimalInput(state.settings.taxRate)
            }
            lastSyncedSettings = state.settings
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
    ) {
        // 1. Branding & Language
        item {
            PaperCard {
                Text(state.t("Identitas Restoran & Bahasa", "Restaurant Identity & Language"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BrandLogoMark(logoDataUri = draft.brandLogo, restaurantName = draft.restaurantName, size = 54.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(text = state.t("Pilih Logo", "Pick Logo"), onClick = onPickBrandLogo)
                        if (draft.brandLogo.isNotBlank()) {
                            SecondaryActionButton(
                                text = state.t("Hapus", "Clear"),
                                borderColor = AndaColors.Terracotta,
                                textColor = AndaColors.Terracotta,
                                onClick = { draft = draft.copy(brandLogo = "") }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.restaurantName,
                    onValueChange = { draft = draft.copy(restaurantName = it) },
                    label = { Text(state.t("Nama Restoran / Usaha", "Restaurant Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.t("Aktifkan Layar Dapur (Kitchen)", "Enable Kitchen Screen"))
                    Switch(checked = draft.kitchenEnabled, onCheckedChange = { draft = draft.copy(kitchenEnabled = it) })
                }
            }
        }

        // 2. Tax & Discount Presets
        item {
            PaperCard {
                Text(state.t("Pajak & Opsi Diskon", "Tax & Discount Presets"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = taxRateText,
                    onValueChange = { raw ->
                        val cleaned = PosFormat.filterDecimalInput(raw)
                        taxRateText = cleaned
                        cleaned.toDoubleOrNull()?.let { parsed ->
                            draft = draft.copy(taxRate = parsed.coerceIn(0.0, 100.0))
                        }
                    },
                    label = { Text(state.t("Tarif Pajak (%)", "Tax Rate (%)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.t("Preset Diskon (${draft.discountOptions.size})", "Discount Presets (${draft.discountOptions.size})"), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showAddDiscount = true }) {
                        Text(state.t("+ Tambah", "+ Add"), color = AndaColors.BrandForest)
                    }
                }
                draft.discountOptions.forEach { opt ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${opt.label} (${if (opt.type == "percent") "${opt.value.toInt()}%" else PosFormat.idr(opt.value)})",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            draft = draft.copy(discountOptions = draft.discountOptions.filterNot { it.id == opt.id })
                        }) {
                            Text(state.t("Hapus", "Delete"), color = AndaColors.Terracotta)
                        }
                    }
                }
            }
        }

        // 3. Printer Thermal (SUNMI V2 58mm, Bluetooth SPP, Wi-Fi/TCP)
        item {
            PaperCard {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.t("Printer Thermal & Struk", "Thermal Printer & Receipt"), style = MaterialTheme.typography.titleLarge)
                    StatusPill(
                        text = if (sunmiStatus.bound) "Sunmi OK" else "External / Offline",
                        bgColor = if (sunmiStatus.bound) AndaColors.SageBg else AndaColors.AmberWash,
                        fgColor = if (sunmiStatus.bound) AndaColors.LeafGreen else AndaColors.AmberText
                    )
                }
                Text(sunmiStatus.statusLabel, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))

                Text(state.t("Jalur Koneksi Printer", "Printer Transport"), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "sunmi_builtin" to "SUNMI Built-in 58mm",
                        "bluetooth" to "Bluetooth SPP",
                        "tcp" to "Wi-Fi / LAN (9100)"
                    ).forEach { (code, label) ->
                        val active = draft.printerTransport == code
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier.clickable { draft = draft.copy(printerTransport = code) }
                        ) {
                            Text(label, color = if (active) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                }

                if (draft.printerTransport == "bluetooth") {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(state.t("Perangkat Bluetooth Terpasang", "Paired Bluetooth Printers"), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = onRefreshBluetooth) { Text(state.t("Muat Ulang", "Refresh")) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pairedBluetoothDevices.forEach { dev ->
                            val sel = draft.printerAddress == dev.address
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) AndaColors.BrandForest else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier.clickable {
                                    draft = draft.copy(printerAddress = dev.address, printerName = dev.name)
                                }
                            ) {
                                Text(
                                    "${dev.name} (${dev.address})",
                                    color = if (sel) Color.White else AndaColors.InkDark,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = draft.printerAddress,
                        onValueChange = { draft = draft.copy(printerAddress = it) },
                        label = { Text("MAC / Nama Bluetooth") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                } else if (draft.printerTransport == "tcp") {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draft.printerAddress,
                        onValueChange = { draft = draft.copy(printerAddress = it) },
                        label = { Text("Alamat IP:Port (contoh 192.168.1.50:9100)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(58 to "58 mm (Sunmi V2)", 80 to "80 mm").forEach { (w, label) ->
                        val active = draft.printerWidth == w
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    draft = draft.copy(
                                        printerWidth = w,
                                        directPrintColumns = if (w <= 58) 32 else 48
                                    )
                                }
                        ) {
                            Text(label, color = if (active) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("escpos" to "Teks ESC/POS (Cepat)", "raster" to "Gambar Raster").forEach { (mode, label) ->
                        val active = draft.directPrintMode == mode
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, AndaColors.Hairline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { draft = draft.copy(directPrintMode = mode) }
                        ) {
                            Text(label, color = if (active) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    state.t(
                        "Jarak Feed Sebelum Potong Kertas (Standar Sunmi V2: 3 baris)",
                        "Bottom Feed Before Tear/Cut (Sunmi V2 default: 3 lines)"
                    ),
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(2, 3, 4, 6).forEach { lines ->
                        val active = draft.cutFeedLines == lines
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.CanvasCream,
                            border = BorderStroke(1.dp, if (active) AndaColors.BrandForest else AndaColors.Hairline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { draft = draft.copy(cutFeedLines = lines) }
                        ) {
                            Text(
                                text = "$lines ${state.t("baris", "ln")}",
                                color = if (active) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.t("Potong Kertas Otomatis (Auto-Cut)", "Auto Cut Paper"))
                    Switch(checked = draft.autoCut, onCheckedChange = { draft = draft.copy(autoCut = it) })
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryActionButton(
                        text = state.t("Test Cetak Struk", "Test Print"),
                        onClick = onTestPrint,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryActionButton(
                        text = state.t("Simpan Pengaturan", "Save Settings"),
                        onClick = {
                            val resolvedTax = (taxRateText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                            onSaveSettings(draft.copy(taxRate = resolvedTax))
                        },
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }

        // 4. Data Portability (.db & .andamenu) & Owner Reset
        item {
            PaperCard {
                Text(state.t("Cadangan Data & Menu (.db / .andamenu)", "Database & Menu Portability"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(text = state.t("Backup .db", "Backup .db"), onClick = onBackupDb)
                    SecondaryActionButton(text = state.t("Pulihkan .db", "Restore .db"), onClick = { pendingPinAction = "restore_db" })
                    SecondaryActionButton(text = state.t("Ekspor .andamenu", "Export .andamenu"), onClick = onExportAndamenu)
                    SecondaryActionButton(text = state.t("Impor .andamenu", "Import .andamenu"), onClick = { pendingPinAction = "import_menu" })
                }

                if (state.user.role == "owner") {
                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 12.dp))
                    Text(
                        text = state.t("Zona Berbahaya (Owner Only)", "Danger Zone (Owner Only)"),
                        style = MaterialTheme.typography.titleMedium.copy(color = AndaColors.Terracotta)
                    )
                    Spacer(Modifier.height(6.dp))
                    PrimaryActionButton(
                        text = state.t("Reset Semua Transaksi & Shift", "Reset Transactions & Shifts"),
                        containerColor = AndaColors.Terracotta,
                        onClick = { pendingPinAction = "reset_tx" },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (showAddDiscount) {
        var label by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("percent") }
        var value by remember { mutableStateOf("10") }
        AlertDialog(
            onDismissRequest = { showAddDiscount = false },
            containerColor = AndaColors.PaperCard,
            title = { Text(state.t("Tambah Opsi Diskon", "Add Discount Option"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (mis. Member 15%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("percent" to "Persen (%)", "fixed" to "Nominal (Rp)").forEach { (code, txt) ->
                            val sel = type == code
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) AndaColors.BrandForest else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { type = code }
                            ) {
                                Text(txt, color = if (sel) Color.White else AndaColors.InkDark, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it.filter { c -> c.isDigit() } },
                        label = { Text("Nilai") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Tambah", "Add"),
                    enabled = label.isNotBlank() && (value.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        val opt = DiscountOption(
                            id = "disc-${System.currentTimeMillis()}",
                            label = label.trim(),
                            type = type,
                            value = value.toDoubleOrNull() ?: 0.0
                        )
                        draft = draft.copy(discountOptions = draft.discountOptions + opt)
                        showAddDiscount = false
                    }
                )
            },
            dismissButton = { TextButton(onClick = { showAddDiscount = false }) { Text(state.t("Batal", "Cancel")) } }
        )
    }

    pendingPinAction?.let { action ->
        val ownerOnly = state.users.filter { it.role == "owner" && it.active }
        val subtitle = when (action) {
            "restore_db" -> state.t("Masukkan PIN Owner untuk mengganti database dari berkas cadangan.", "Enter Owner PIN to restore database.")
            "import_menu" -> state.t("Masukkan PIN Owner untuk mengimpor kategori & menu dari .andamenu.", "Enter Owner PIN to import .andamenu.")
            else -> state.t("Masukkan PIN Owner untuk menghapus seluruh transaksi dan riwayat shift.", "Enter Owner PIN to wipe transactions and shifts.")
        }
        AuthorizationPinDialog(
            title = state.t("Konfirmasi PIN Owner", "Owner PIN Confirmation"),
            subtitle = subtitle,
            users = ownerOnly,
            requireReason = false,
            onDismiss = { pendingPinAction = null },
            onSubmit = { _, pin, _ ->
                pendingPinAction = null
                when (action) {
                    "restore_db" -> onRestoreDb(pin)
                    "import_menu" -> onImportAndamenu(pin)
                    "reset_tx" -> onResetTransactions(pin)
                }
            }
        )
    }
}

