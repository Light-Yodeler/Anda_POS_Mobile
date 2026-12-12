package com.andapos.android.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import uniffi.anda_pos_core.PosCoreException
import uniffi.anda_pos_core.PosEngine
import java.io.File

class PosRepository(context: Context) {
    private val appContext = context.applicationContext
    val dbFile: File = File(appContext.filesDir, "anda-pos.db")
    private val engine: PosEngine = PosEngine.open(dbFile.absolutePath)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(decodeState(engine.getStateJson()))
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _allowedViews = MutableStateFlow(engine.getAllowedViews())
    val allowedViews: StateFlow<List<String>> = _allowedViews.asStateFlow()

    private val _totals = MutableStateFlow(decodeTotals(engine.getCurrentTotalsJson()))
    val totals: StateFlow<CartTotals> = _totals.asStateFlow()

    private val _dashboard = MutableStateFlow(decodeDashboard(engine.getShiftDashboardJson()))
    val dashboard: StateFlow<LiveShiftDashboard> = _dashboard.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val engineMutex = Mutex()

    private fun decodeState(raw: String): AppState = json.decodeFromString(raw)
    private fun decodeTotals(raw: String): CartTotals = json.decodeFromString(raw)
    private fun decodeDashboard(raw: String): LiveShiftDashboard = json.decodeFromString(raw)

    fun clearMessage() {
        _toastMessage.value = null
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun logout() {
        _isLoggedIn.value = false
    }

    private fun applyStateJson(rawState: String): AppState {
        val next = decodeState(rawState)
        _state.value = next
        _allowedViews.value = engine.getAllowedViews()
        _totals.value = decodeTotals(engine.getCurrentTotalsJson())
        _dashboard.value = decodeDashboard(engine.getShiftDashboardJson())
        return next
    }

    private fun coreErrorMessage(e: PosCoreException): String = when (e) {
        is PosCoreException.Validation -> e.msg
        is PosCoreException.Unauthorized -> e.msg
        is PosCoreException.Database -> e.msg
        is PosCoreException.Io -> e.msg
    }.ifBlank { "Terjadi kesalahan." }

    private suspend fun <T> runCore(block: () -> T): Result<T> = engineMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: PosCoreException) {
                Result.failure(Exception(coreErrorMessage(e)))
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    suspend fun refreshDashboard(): Result<LiveShiftDashboard> = runCore {
        val dash = decodeDashboard(engine.getShiftDashboardJson())
        _dashboard.value = dash
        _totals.value = decodeTotals(engine.getCurrentTotalsJson())
        dash
    }

    suspend fun loginWithPin(userId: Long, pin: String): Result<AppState> = runCore {
        val next = applyStateJson(engine.loginWithPin(userId, pin))
        _isLoggedIn.value = true
        next
    }

    suspend fun setLanguage(lang: String): Result<AppState> = runCore {
        applyStateJson(engine.setLanguage(lang))
    }

    suspend fun setOrderContext(orderType: String, tableId: String): Result<AppState> = runCore {
        applyStateJson(engine.setOrderContext(orderType, tableId))
    }

    suspend fun setOrderWaiter(waiter: String): Result<AppState> = runCore {
        applyStateJson(engine.setOrderWaiter(waiter))
    }

    suspend fun addProduct(productId: Long): Result<AppState> = runCore {
        applyStateJson(engine.addProductToCart(productId))
    }

    suspend fun changeCartQty(productId: Long, delta: Long): Result<AppState> = runCore {
        applyStateJson(engine.changeCartQty(productId, delta))
    }

    suspend fun clearCurrentCart(): Result<AppState> = runCore {
        applyStateJson(engine.clearCurrentCart())
    }

    suspend fun addMiscellaneousItem(
        name: String,
        price: Double,
        qty: Long,
        taxable: Boolean
    ): Result<AppState> = runCore {
        applyStateJson(engine.addMiscellaneousItem(name, price, qty, taxable))
    }

    suspend fun setOrderDiscount(discountId: String?): Result<AppState> = runCore {
        applyStateJson(engine.setOrderDiscount(discountId))
    }

    suspend fun setItemDiscount(productId: Long, discountOptionId: String?): Result<AppState> =
        runCore {
            applyStateJson(engine.setItemDiscount(productId, discountOptionId))
        }

    suspend fun calculateItemsTotals(items: List<CartItem>): Result<CartTotals> = runCore {
        decodeTotals(engine.calculateItemsTotalsJson(json.encodeToString(items)))
    }

    suspend fun transferTableOrder(sourceTable: String, targetTable: String): Result<AppState> =
        runCore {
            applyStateJson(engine.transferTableOrder(sourceTable, targetTable))
        }

    suspend fun saveSplitBill(
        billId: String?,
        customLabel: String?,
        allocations: List<SplitAllocationInput>
    ): Result<AppState> = runCore {
        applyStateJson(
            engine.saveSplitBillAllocations(
                billId,
                customLabel,
                json.encodeToString(allocations)
            )
        )
    }

    suspend fun returnSplitBillItem(billId: String, productId: Long): Result<AppState> = runCore {
        applyStateJson(engine.returnSplitBillItem(billId, productId))
    }

    suspend fun returnSplitBillWhole(billId: String): Result<AppState> = runCore {
        applyStateJson(engine.returnSplitBillWhole(billId))
    }

    suspend fun completePayment(
        billId: String?,
        method: String,
        tendered: Double?,
        cardRef: String?
    ): Result<TransactionRecord> = runCore {
        val rawTx = engine.completePayment(billId, method, tendered, cardRef)
        applyStateJson(engine.getStateJson())
        json.decodeFromString<TransactionRecord>(rawTx)
    }

    suspend fun buildUnpaidBill(billId: String?): Result<TransactionRecord> = runCore {
        val raw = engine.buildUnpaidBillJson(billId)
        applyStateJson(engine.getStateJson())
        json.decodeFromString<TransactionRecord>(raw)
    }

    suspend fun advanceKitchenTicket(ticketId: String): Result<AppState> = runCore {
        applyStateJson(engine.advanceKitchenTicket(ticketId))
    }

    suspend fun startShift(name: String, openingCash: Double): Result<AppState> = runCore {
        applyStateJson(engine.startShift(name, openingCash))
    }

    suspend fun endShift(closingCash: Double): Result<AppState> = runCore {
        applyStateJson(engine.endShift(closingCash))
    }

    suspend fun voidTransaction(
        txId: String,
        authorizerId: Long,
        pin: String,
        reason: String
    ): Result<TransactionRecord> = runCore {
        val rawTx = engine.voidTransaction(txId, authorizerId, pin, reason)
        applyStateJson(engine.getStateJson())
        json.decodeFromString<TransactionRecord>(rawTx)
    }

    suspend fun queryTransactions(options: TransactionQueryOptions): Result<TransactionQueryResult> =
        runCore {
            val raw = engine.queryTransactionsJson(json.encodeToString(options))
            json.decodeFromString(raw)
        }

    suspend fun queryShifts(options: ShiftQueryOptions): Result<ShiftQueryResult> = runCore {
        val raw = engine.queryShiftsJson(json.encodeToString(options))
        json.decodeFromString(raw)
    }

    suspend fun exportExcelReport(
        outputPath: String,
        from: String,
        to: String,
        payment: String,
        cashier: String,
        search: String
    ): Result<ULong> = runCore {
        engine.exportExcelReport(outputPath, from, to, payment, cashier, search)
    }

    suspend fun saveCategory(oldName: String?, newName: String): Result<AppState> = runCore {
        applyStateJson(engine.saveCategory(oldName, newName))
    }

    suspend fun deleteCategory(name: String): Result<AppState> = runCore {
        applyStateJson(engine.deleteCategory(name))
    }

    suspend fun saveProduct(product: ProductRecord): Result<AppState> = runCore {
        applyStateJson(engine.saveProductJson(json.encodeToString(product)))
    }

    suspend fun deleteProduct(productId: Long): Result<AppState> = runCore {
        applyStateJson(engine.deleteProduct(productId))
    }

    suspend fun saveTable(originalId: String?, tableId: String, seats: Int): Result<AppState> =
        runCore {
            applyStateJson(engine.saveTable(originalId, tableId, seats.toUInt()))
        }

    suspend fun deleteTable(tableId: String): Result<AppState> = runCore {
        applyStateJson(engine.deleteTable(tableId))
    }

    suspend fun saveUser(
        id: Long?,
        name: String,
        role: String,
        pin: String?,
        active: Boolean
    ): Result<AppState> = runCore {
        applyStateJson(engine.saveUser(id, name, role, pin, active))
    }

    suspend fun toggleUserActive(userId: Long): Result<AppState> = runCore {
        applyStateJson(engine.toggleUserActive(userId))
    }

    suspend fun saveRole(
        roleId: String?,
        nameId: String,
        nameEn: String,
        permissions: List<String>
    ): Result<AppState> = runCore {
        applyStateJson(engine.saveRole(roleId, nameId, nameEn, permissions))
    }

    suspend fun deleteRole(roleId: String): Result<AppState> = runCore {
        applyStateJson(engine.deleteRole(roleId))
    }

    suspend fun saveSettings(settings: AppSettings): Result<AppState> = runCore {
        applyStateJson(engine.saveSettingsJson(json.encodeToString(settings)))
    }

    suspend fun buildReceiptModel(tx: TransactionRecord, copyType: String): Result<NativeReceipt> =
        runCore {
            val raw = engine.buildReceiptModelJson(json.encodeToString(tx), copyType)
            json.decodeFromString(raw)
        }

    suspend fun buildTestReceiptModel(): Result<NativeReceipt> = runCore {
        val sampleTxJson = engine.buildTestReceiptJson()
        json.decodeFromString(engine.buildReceiptModelJson(sampleTxJson, "guest"))
    }

    suspend fun buildTestEscposBytes(): Result<ByteArray> = runCore {
        val sampleTxJson = engine.buildTestReceiptJson()
        engine.buildEscposBytes(sampleTxJson, "guest")
    }

    suspend fun buildEscposBytes(tx: TransactionRecord, copyType: String): Result<ByteArray> =
        runCore {
            engine.buildEscposBytes(json.encodeToString(tx), copyType)
        }

    suspend fun rgbaToEscposRaster(rgba: ByteArray, width: Int, height: Int): Result<ByteArray> =
        runCore {
            engine.rgbaToEscposRaster(rgba, width.toUInt(), height.toUInt())
        }

    suspend fun backupDatabase(destPath: String): Result<Unit> = runCore {
        engine.backupDatabase(destPath)
    }

    suspend fun restoreDatabase(sourcePath: String, ownerPin: String): Result<String> = runCore {
        val safety = engine.restoreDatabase(sourcePath, ownerPin)
        applyStateJson(engine.getStateJson())
        safety
    }

    suspend fun exportMenuAndamenu(destPath: String): Result<Unit> = runCore {
        engine.exportMenuAndamenu(destPath)
    }

    suspend fun importMenuAndamenu(sourcePath: String, ownerPin: String): Result<AppState> =
        runCore {
            applyStateJson(engine.importMenuAndamenu(sourcePath, ownerPin))
        }

    suspend fun resetTransactions(ownerPin: String): Result<ResetResult> = runCore {
        val raw = engine.resetTransactions(ownerPin)
        applyStateJson(engine.getStateJson())
        json.decodeFromString(raw)
    }

    suspend fun getDatabaseCounts(): Result<List<Long>> = runCore {
        engine.getDatabaseCounts()
    }
}

