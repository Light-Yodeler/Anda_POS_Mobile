package com.andapos.android

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.andapos.android.data.FileExportHelper
import com.andapos.android.data.PosFormat
import com.andapos.android.data.TransactionRecord
import com.andapos.android.data.t
import com.andapos.android.printer.PairedPrinterDevice
import com.andapos.android.ui.components.BrandLogoMark
import com.andapos.android.ui.components.EditorialTopBar
import com.andapos.android.ui.components.ReceiptPreviewDialog
import com.andapos.android.ui.screens.InventoryScreen
import com.andapos.android.ui.screens.KitchenScreen
import com.andapos.android.ui.screens.LoginScreen
import com.andapos.android.ui.screens.MenuManagementScreen
import com.andapos.android.ui.screens.PaymentScreen
import com.andapos.android.ui.screens.PosScreen
import com.andapos.android.ui.screens.ReportsScreen
import com.andapos.android.ui.screens.SettingsScreen
import com.andapos.android.ui.screens.ShiftScreen
import com.andapos.android.ui.screens.SplitBillScreen
import com.andapos.android.ui.screens.TableManagementScreen
import com.andapos.android.ui.screens.TablesScreen
import com.andapos.android.ui.screens.UsersRolesScreen
import com.andapos.android.ui.theme.AndaColors
import com.andapos.android.ui.theme.AndaPosTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AndaPosApp
        setContent {
            AndaPosTheme {
                AndaPosRoot(app = app)
            }
        }
    }
}

@Composable
private fun AndaPosRoot(app: AndaPosApp) {
    val repository = app.repository
    val printerManager = app.printerManager
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val state by repository.state.collectAsState()
    val allowedViews by repository.allowedViews.collectAsState()
    val totals by repository.totals.collectAsState()
    val dashboard by repository.dashboard.collectAsState()
    val isLoggedIn by repository.isLoggedIn.collectAsState()
    val sunmiStatus by printerManager.sunmiStatus.collectAsState()

    var currentView by remember { mutableStateOf("pos") }
    var splitOverlay by remember { mutableStateOf(false) }
    var paymentBillId by remember { mutableStateOf<String?>(null) }
    var showPaymentOverlay by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var receiptPreviewTx by remember { mutableStateOf<TransactionRecord?>(null) }
    var reportsRefreshNonce by remember { mutableStateOf(0) }
    var pairedDevices by remember { mutableStateOf<List<PairedPrinterDevice>>(emptyList()) }

    var pendingOwnerPinForRestore by remember { mutableStateOf<String?>(null) }
    var pendingOwnerPinForMenuImport by remember { mutableStateOf<String?>(null) }

    fun notify(msg: String) {
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun <T> handleResult(result: Result<T>, successMessage: String? = null, onOk: (T) -> Unit = {}) {
        result.onSuccess {
            if (!successMessage.isNullOrBlank()) notify(successMessage)
            onOk(it)
        }.onFailure { err ->
            notify(err.message ?: "Terjadi kesalahan.")
        }
    }

    // Ensure currentView is valid for the active user's allowed views
    LaunchedEffect(allowedViews) {
        if (allowedViews.isNotEmpty() && !allowedViews.contains(currentView)) {
            currentView = allowedViews.first()
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pairedDevices = printerManager.bluetooth.listPairedDevices()
        } else {
            notify("Izin Bluetooth ditolak.")
        }
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching { FileExportHelper.encodeBrandLogoDataUri(context, uri) }
                }
                res.onSuccess { dataUri ->
                    handleResult(
                        repository.saveSettings(state.settings.copy(brandLogo = dataUri)),
                        state.t("Logo diperbarui.", "Logo updated.")
                    )
                }.onFailure {
                    notify(it.message ?: "Gagal memproses logo.")
                }
            }
        }
    }

    val restoreDbLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pin = pendingOwnerPinForRestore
        pendingOwnerPinForRestore = null
        if (uri != null && pin != null) {
            scope.launch {
                val copyRes = withContext(Dispatchers.IO) {
                    runCatching { FileExportHelper.copyUriToTempFile(context, uri, "restore_import.db") }
                }
                copyRes.onSuccess { tempFile ->
                    handleResult(
                        repository.restoreDatabase(tempFile.absolutePath, pin),
                        state.t("Database berhasil dipulihkan.", "Database restored cleanly.")
                    ) { reportsRefreshNonce++ }
                }.onFailure { notify(it.message ?: "Gagal membaca file.") }
            }
        }
    }

    val importMenuLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pin = pendingOwnerPinForMenuImport
        pendingOwnerPinForMenuImport = null
        if (uri != null && pin != null) {
            scope.launch {
                val copyRes = withContext(Dispatchers.IO) {
                    runCatching { FileExportHelper.copyUriToTempFile(context, uri, "menu_import.andamenu") }
                }
                copyRes.onSuccess { tempFile ->
                    handleResult(
                        repository.importMenuAndamenu(tempFile.absolutePath, pin),
                        state.t("Menu .andamenu berhasil diimpor.", "Menu imported cleanly.")
                    )
                }.onFailure { notify(it.message ?: "Gagal membaca .andamenu.") }
            }
        }
    }

    if (!isLoggedIn) {
        Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { pad ->
            Box(modifier = Modifier.padding(pad)) {
                LoginScreen(
                    state = state,
                    errorMessage = loginError,
                    onToggleLanguage = {
                        scope.launch {
                            repository.setLanguage(if (state.language == "id") "en" else "id")
                        }
                    },
                    onLogin = { userId, pin ->
                        scope.launch {
                            repository.loginWithPin(userId, pin)
                                .onSuccess { next ->
                                    loginError = null
                                    val firstAllowed = repository.allowedViews.value.firstOrNull() ?: "pos"
                                    currentView = firstAllowed
                                    splitOverlay = false
                                    showPaymentOverlay = false
                                    if (next.settings.printerTransport == "bluetooth") {
                                        pairedDevices = printerManager.bluetooth.listPairedDevices()
                                    }
                                }
                                .onFailure { err ->
                                    loginError = err.message ?: "PIN tidak sesuai."
                                }
                        }
                    }
                )
            }
        }
        return
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = AndaColors.PaperCard,
                modifier = Modifier.width(276.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BrandLogoMark(
                            logoDataUri = state.settings.brandLogo,
                            restaurantName = state.settings.restaurantName,
                            size = 44.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(state.settings.restaurantName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${state.user.name} · ${PosFormat.roleLabel(state.roles, state.user.role, state.language)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    HorizontalDivider(color = AndaColors.Hairline, modifier = Modifier.padding(vertical = 14.dp))

                    allowedViews.forEach { view ->
                        val selected = !splitOverlay && !showPaymentOverlay && currentView == view
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) AndaColors.BrandForest else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clickable {
                                    currentView = view
                                    splitOverlay = false
                                    showPaymentOverlay = false
                                    if (view == "settings") {
                                        if (printerManager.bluetooth.hasConnectPermission()) {
                                            pairedDevices = printerManager.bluetooth.listPairedDevices()
                                        }
                                    }
                                    scope.launch { drawerState.close() }
                                }
                        ) {
                            Text(
                                text = PosFormat.viewLabel(view, state.language),
                                color = if (selected) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = AndaColors.Hairline)
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AndaColors.TerracottaBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch { drawerState.close() }
                                repository.logout()
                            }
                    ) {
                        Text(
                            text = state.t("Ganti Staf / Keluar", "Switch User / Logout"),
                            color = AndaColors.Terracotta,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = AndaColors.WarmPaper,
            topBar = {
                EditorialTopBar(
                    state = state,
                    currentView = when {
                        showPaymentOverlay -> "payment"
                        splitOverlay -> "split"
                        else -> currentView
                    },
                    sunmiReady = sunmiStatus.bound && (sunmiStatus.statusCode == 1 || sunmiStatus.statusCode == 2),
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onToggleLanguage = {
                        scope.launch {
                            handleResult(repository.setLanguage(if (state.language == "id") "en" else "id"))
                        }
                    },
                    onOpenShift = {
                        if (allowedViews.contains("shift")) {
                            currentView = "shift"
                            splitOverlay = false
                            showPaymentOverlay = false
                        }
                    },
                    onLogout = { repository.logout() }
                )
            }
        ) { pad ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
            ) {
                if (showPaymentOverlay) {
                    var isPaymentSubmitting by remember(paymentBillId) { mutableStateOf(false) }
                    PaymentScreen(
                        state = state,
                        billId = paymentBillId,
                        defaultTotals = totals,
                        isSubmitting = isPaymentSubmitting,
                        onCalculateItemsTotals = { repository.calculateItemsTotals(it) },
                        onCompletePayment = { billId, method, tendered, cardRef ->
                            if (isPaymentSubmitting) return@PaymentScreen
                            isPaymentSubmitting = true
                            scope.launch {
                                try {
                                    repository.completePayment(billId, method, tendered, cardRef)
                                        .onSuccess { tx ->
                                            showPaymentOverlay = false
                                            paymentBillId = null
                                            reportsRefreshNonce++
                                            receiptPreviewTx = tx
                                            if (state.settings.silentPrint) {
                                                printerManager.printTransaction(tx, "guest")
                                                    .onFailure { err -> notify(err.message ?: "Gagal auto-print.") }
                                            }
                                        }
                                        .onFailure { err -> notify(err.message ?: "Gagal memproses pembayaran.") }
                                } finally {
                                    isPaymentSubmitting = false
                                }
                            }
                        },
                        onPreviewUnpaid = { bId ->
                            scope.launch {
                                repository.buildUnpaidBill(bId)
                                    .onSuccess { tx -> receiptPreviewTx = tx }
                                    .onFailure { err -> notify(err.message ?: "Gagal membuat tagihan unpaid.") }
                            }
                        },
                        onBack = {
                            showPaymentOverlay = false
                            paymentBillId = null
                        }
                    )
                } else if (splitOverlay) {
                    SplitBillScreen(
                        state = state,
                        onCalculateItemsTotals = { repository.calculateItemsTotals(it) },
                        onSaveSplitBill = { billId, customLabel, allocations ->
                            scope.launch {
                                handleResult(
                                    repository.saveSplitBill(billId, customLabel, allocations),
                                    state.t("Split bill disimpan.", "Split bill saved.")
                                )
                            }
                        },
                        onReturnItem = { billId, prodId ->
                            scope.launch { handleResult(repository.returnSplitBillItem(billId, prodId)) }
                        },
                        onReturnWholeBill = { billId ->
                            scope.launch { handleResult(repository.returnSplitBillWhole(billId)) }
                        },
                        onPaySplitBill = { billId ->
                            paymentBillId = billId
                            showPaymentOverlay = true
                        },
                        onPreviewUnpaidBill = { billId ->
                            scope.launch {
                                repository.buildUnpaidBill(billId)
                                    .onSuccess { tx -> receiptPreviewTx = tx }
                                    .onFailure { err -> notify(err.message ?: "Gagal membuat unpaid bill.") }
                            }
                        },
                        onBack = { splitOverlay = false }
                    )
                } else {
                    when (currentView) {
                        "pos" -> PosScreen(
                            state = state,
                            totals = totals,
                            onSetOrderContext = { type, tbl ->
                                scope.launch { handleResult(repository.setOrderContext(type, tbl)) }
                            },
                            onSetWaiter = { waiter ->
                                scope.launch { handleResult(repository.setOrderWaiter(waiter)) }
                            },
                            onAddProduct = { id ->
                                scope.launch { handleResult(repository.addProduct(id)) }
                            },
                            onChangeQty = { id, delta ->
                                scope.launch { handleResult(repository.changeCartQty(id, delta)) }
                            },
                            onClearCart = {
                                scope.launch { handleResult(repository.clearCurrentCart()) }
                            },
                            onAddMisc = { name, price, qty, taxable ->
                                scope.launch {
                                    handleResult(repository.addMiscellaneousItem(name, price, qty, taxable))
                                }
                            },
                            onSetOrderDiscount = { discId ->
                                scope.launch { handleResult(repository.setOrderDiscount(discId)) }
                            },
                            onSetItemDiscount = { prodId, discId ->
                                scope.launch { handleResult(repository.setItemDiscount(prodId, discId)) }
                            },
                            onTransferTable = { src, dst ->
                                scope.launch {
                                    handleResult(
                                        repository.transferTableOrder(src, dst),
                                        state.t("Pesanan dipindah ke $dst.", "Moved to $dst.")
                                    )
                                }
                            },
                            onOpenSplitBill = { splitOverlay = true },
                            onOpenPayment = {
                                paymentBillId = null
                                showPaymentOverlay = true
                            },
                            onPreviewUnpaid = {
                                scope.launch {
                                    repository.buildUnpaidBill(null)
                                        .onSuccess { tx -> receiptPreviewTx = tx }
                                        .onFailure { err -> notify(err.message ?: "Gagal membuat unpaid bill.") }
                                }
                            },
                            onOpenShiftScreen = {
                                if (allowedViews.contains("shift")) currentView = "shift"
                            }
                        )

                        "tables" -> TablesScreen(
                            state = state,
                            onSelectTableToPos = { tableId ->
                                scope.launch {
                                    handleResult(repository.setOrderContext("dineIn", tableId)) {
                                        currentView = "pos"
                                    }
                                }
                            },
                            onTransferTable = { src, dst ->
                                scope.launch {
                                    handleResult(
                                        repository.transferTableOrder(src, dst),
                                        state.t("Pesanan dipindah ke $dst.", "Moved to $dst.")
                                    )
                                }
                            }
                        )

                        "kitchen" -> KitchenScreen(
                            state = state,
                            onAdvanceTicket = { ticketId ->
                                scope.launch { handleResult(repository.advanceKitchenTicket(ticketId)) }
                            }
                        )

                        "inventory" -> InventoryScreen(
                            state = state,
                            onSaveProduct = { prod ->
                                scope.launch {
                                    handleResult(
                                        repository.saveProduct(prod),
                                        state.t("Stok diperbarui.", "Stock saved.")
                                    )
                                }
                            }
                        )

                        "menuManagement" -> MenuManagementScreen(
                            state = state,
                            onSaveCategory = { oldName, newName, onDone ->
                                scope.launch {
                                    val res = repository.saveCategory(oldName, newName)
                                    val msg = if (oldName.isNullOrBlank()) {
                                        state.t("Kategori \"$newName\" berhasil dibuat.", "Category \"$newName\" created.")
                                    } else {
                                        state.t("Kategori \"$newName\" diperbarui.", "Category \"$newName\" updated.")
                                    }
                                    handleResult(res, msg)
                                    onDone(res)
                                }
                            },
                            onDeleteCategory = { cat, onDone ->
                                scope.launch {
                                    val res = repository.deleteCategory(cat)
                                    handleResult(
                                        res,
                                        state.t("Kategori \"$cat\" dihapus.", "Category \"$cat\" removed.")
                                    )
                                    onDone(res)
                                }
                            },
                            onSaveProduct = { prod ->
                                scope.launch {
                                    handleResult(
                                        repository.saveProduct(prod),
                                        state.t("Menu disimpan.", "Menu saved.")
                                    )
                                }
                            },
                            onDeleteProduct = { id ->
                                scope.launch {
                                    handleResult(
                                        repository.deleteProduct(id),
                                        state.t("Menu dihapus.", "Menu deleted.")
                                    )
                                }
                            }
                        )

                        "tableManagement" -> TableManagementScreen(
                            state = state,
                            onSaveTable = { orig, id, seats ->
                                scope.launch {
                                    handleResult(
                                        repository.saveTable(orig, id, seats),
                                        state.t("Meja disimpan.", "Table saved.")
                                    )
                                }
                            },
                            onDeleteTable = { id ->
                                scope.launch {
                                    handleResult(
                                        repository.deleteTable(id),
                                        state.t("Meja dihapus.", "Table removed.")
                                    )
                                }
                            }
                        )

                        "users" -> UsersRolesScreen(
                            state = state,
                            onSaveUser = { id, name, role, pin, active ->
                                scope.launch {
                                    handleResult(
                                        repository.saveUser(id, name, role, pin, active),
                                        state.t("Pengguna disimpan.", "User saved.")
                                    )
                                }
                            },
                            onToggleUserActive = { id ->
                                scope.launch { handleResult(repository.toggleUserActive(id)) }
                            },
                            onSaveRole = { roleId, nId, nEn, perms ->
                                scope.launch {
                                    handleResult(
                                        repository.saveRole(roleId, nId, nEn, perms),
                                        state.t("Role disimpan.", "Role saved.")
                                    )
                                }
                            },
                            onDeleteRole = { roleId ->
                                scope.launch { handleResult(repository.deleteRole(roleId)) }
                            }
                        )

                        "shift" -> ShiftScreen(
                            state = state,
                            dashboard = dashboard,
                            onStartShift = { name, cash ->
                                scope.launch {
                                    handleResult(
                                        repository.startShift(name, cash),
                                        state.t("Shift dibuka.", "Shift started.")
                                    )
                                }
                            },
                            onEndShift = { closingCash ->
                                scope.launch {
                                    handleResult(
                                        repository.endShift(closingCash),
                                        state.t("Shift ditutup & direkonsiliasi.", "Shift closed cleanly.")
                                    )
                                }
                            },
                            onQueryShifts = { opts -> repository.queryShifts(opts) }
                        )

                        "reports" -> ReportsScreen(
                            state = state,
                            refreshNonce = reportsRefreshNonce,
                            onQueryTransactions = { opts -> repository.queryTransactions(opts) },
                            onReprintTransaction = { tx -> receiptPreviewTx = tx },
                            onVoidTransaction = { txId, authId, pin, reason ->
                                scope.launch {
                                    handleResult(
                                        repository.voidTransaction(txId, authId, pin, reason),
                                        state.t("Transaksi di-void & stok dikembalikan.", "Transaction voided.")
                                    ) { reportsRefreshNonce++ }
                                }
                            },
                            onExportExcel = { from, to, pay, cash, q ->
                                scope.launch {
                                    val file = File(context.cacheDir, "laporan-anda-pos-${System.currentTimeMillis()}.xlsx")
                                    repository.exportExcelReport(file.absolutePath, from, to, pay, cash, q)
                                        .onSuccess {
                                            FileExportHelper.shareFile(
                                                context,
                                                file,
                                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                                "Ekspor Laporan Excel"
                                            )
                                        }
                                        .onFailure { err -> notify(err.message ?: "Gagal ekspor Excel.") }
                                }
                            }
                        )

                        "settings" -> SettingsScreen(
                            state = state,
                            sunmiStatus = sunmiStatus,
                            pairedBluetoothDevices = pairedDevices,
                            onRefreshBluetooth = {
                                if (printerManager.bluetooth.hasConnectPermission()) {
                                    pairedDevices = printerManager.bluetooth.listPairedDevices()
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                }
                            },
                            onSaveSettings = { next ->
                                scope.launch {
                                    handleResult(
                                        repository.saveSettings(next),
                                        state.t("Pengaturan disimpan.", "Settings saved.")
                                    )
                                }
                            },
                            onPickBrandLogo = {
                                logoPickerLauncher.launch(arrayOf("image/*"))
                            },
                            onTestPrint = {
                                scope.launch {
                                    printerManager.printTestReceipt()
                                        .onSuccess { notify(state.t("Test cetak berhasil dikirim.", "Test print sent.")) }
                                        .onFailure { err -> notify(err.message ?: "Test cetak gagal.") }
                                }
                            },
                            onBackupDb = {
                                scope.launch {
                                    val outFile = File(context.cacheDir, "anda-pos-backup-${System.currentTimeMillis()}.db")
                                    repository.backupDatabase(outFile.absolutePath)
                                        .onSuccess {
                                            FileExportHelper.shareFile(
                                                context,
                                                outFile,
                                                "application/octet-stream",
                                                "Backup Database SQLite"
                                            )
                                        }
                                        .onFailure { err -> notify(err.message ?: "Gagal backup DB.") }
                                }
                            },
                            onRestoreDb = { pin ->
                                pendingOwnerPinForRestore = pin
                                restoreDbLauncher.launch(arrayOf("*/*"))
                            },
                            onExportAndamenu = {
                                scope.launch {
                                    val outFile = File(context.cacheDir, "anda-pos-menu-${System.currentTimeMillis()}.andamenu")
                                    repository.exportMenuAndamenu(outFile.absolutePath)
                                        .onSuccess {
                                            FileExportHelper.shareFile(
                                                context,
                                                outFile,
                                                "application/json",
                                                "Ekspor .andamenu"
                                            )
                                        }
                                        .onFailure { err -> notify(err.message ?: "Gagal ekspor .andamenu.") }
                                }
                            },
                            onImportAndamenu = { pin ->
                                pendingOwnerPinForMenuImport = pin
                                importMenuLauncher.launch(arrayOf("*/*"))
                            },
                            onResetTransactions = { pin ->
                                scope.launch {
                                    handleResult(
                                        repository.resetTransactions(pin),
                                        state.t("Transaksi dan shift direset.", "Transactions cleared.")
                                    ) { reportsRefreshNonce++ }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    receiptPreviewTx?.let { tx ->
        ReceiptPreviewDialog(
            transaction = tx,
            language = state.language,
            onLoadReceiptModel = { copyType -> repository.buildReceiptModel(tx, copyType) },
            onPrint = { copyType ->
                scope.launch {
                    printerManager.printTransaction(tx, copyType)
                        .onSuccess { notify(state.t("Struk berhasil dicetak.", "Receipt sent to printer.")) }
                        .onFailure { err -> notify(err.message ?: "Gagal mencetak struk.") }
                }
            },
            onDismiss = { receiptPreviewTx = null }
        )
    }
}

