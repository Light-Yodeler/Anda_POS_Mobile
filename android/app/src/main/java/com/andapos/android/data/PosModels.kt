package com.andapos.android.data

import kotlinx.serialization.Serializable

@Serializable
data class DiscountOption(
    val id: String,
    val label: String,
    val type: String = "percent",
    val value: Double = 0.0
)

@Serializable
data class ItemDiscount(
    val id: String? = null,
    val label: String = "",
    val type: String = "percent",
    val value: Double = 0.0,
    val perUnit: Boolean? = null
)

@Serializable
data class AppSettings(
    val kitchenEnabled: Boolean = true,
    val taxRate: Double = 10.0,
    val discountOptions: List<DiscountOption> = emptyList(),
    val printerWidth: Int = 58,
    val receiptContentWidth: Int = 64,
    val receiptFontStyle: String = "distinct",
    val directPrintMode: String = "escpos",
    val directPrintColumns: Int = 32,
    val autoCut: Boolean = true,
    val cutFeedLines: Int = 3,
    val printerName: String = "",
    val silentPrint: Boolean = false,
    val restaurantName: String = "Anda Bungalows & Restaurant",
    val brandLogo: String = "",
    val printerTransport: String = "sunmi_builtin",
    val printerAddress: String = ""
)

@Serializable
data class UserRecord(
    val id: Long,
    val name: String,
    val role: String,
    val pinHash: String = "",
    val active: Boolean = true
)

@Serializable
data class ActiveUser(
    val id: Long = 0,
    val name: String = "",
    val role: String = "cashier"
)

@Serializable
data class RoleRecord(
    val id: String,
    val nameId: String,
    val nameEn: String,
    val system: Boolean = false,
    val permissions: List<String> = emptyList()
)

@Serializable
data class ProductRecord(
    val id: Long = 0,
    val name: String,
    val en: String = "",
    val category: String = "",
    val price: Double = 0.0,
    val stock: Long = 0,
    val icon: String = "",
    val taxable: Boolean = true,
    val unlimitedStock: Boolean = false,
    val active: Boolean = true
)

@Serializable
data class CartItem(
    val id: Long,
    val name: String,
    val en: String = "",
    val category: String = "",
    val icon: String = "",
    val price: Double = 0.0,
    val qty: Long = 1,
    val taxable: Boolean = true,
    val unlimitedStock: Boolean = false,
    val miscellaneous: Boolean = false,
    val itemDiscount: ItemDiscount? = null
)

@Serializable
data class SplitBill(
    val id: String,
    val personNumber: Int = 1,
    val label: String,
    val items: List<CartItem> = emptyList(),
    val createdAt: String = ""
)

@Serializable
data class OrderMeta(
    val waiter: String = "",
    val createdAt: String = "",
    val discountId: String? = null,
    val discountUsed: Double = 0.0
)

@Serializable
data class TableRecord(
    val id: String,
    val seats: Int = 2,
    val status: String = "available"
)

@Serializable
data class KitchenTicket(
    val id: String,
    val orderId: String? = null,
    val table: String,
    val items: List<String> = emptyList(),
    val status: String = "cooking",
    val time: String = ""
)

@Serializable
data class ShiftState(
    val open: Boolean = false,
    val id: String? = null,
    val name: String? = null,
    val cashierId: Long? = null,
    val cashierName: String? = null,
    val openedAt: String? = null,
    val openingCash: Double? = null,
    val lastClosedAt: String? = null,
    val lastShiftId: String? = null
)

@Serializable
data class PaymentTotals(
    val cash: Double = 0.0,
    val card: Double = 0.0,
    val qris: Double = 0.0
)

@Serializable
data class ShiftRecord(
    val id: String,
    val open: Boolean = false,
    val name: String,
    val cashierId: Long? = null,
    val cashierName: String = "",
    val openedAt: String = "",
    val openingCash: Double = 0.0,
    val closedAt: String = "",
    val closingCash: Double = 0.0,
    val expectedCash: Double = 0.0,
    val difference: Double = 0.0,
    val transactionCount: Long = 0,
    val sales: Double = 0.0,
    val payments: PaymentTotals? = null
)

@Serializable
data class TransactionLineItem(
    val productId: Long,
    val name: String,
    val nameEn: String = "",
    val category: String = "",
    val qty: Long = 1,
    val price: Double = 0.0,
    val taxable: Boolean = true,
    val miscellaneous: Boolean = false,
    val itemDiscount: ItemDiscount? = null,
    val discountAmount: Double = 0.0,
    val lineTotal: Double = 0.0,
    val rawLineTotal: Double? = null
)

@Serializable
data class TransactionRecord(
    val id: String,
    val orderId: String = "",
    val status: String = "closed",
    val date: String = "",
    val timestamp: String = "",
    val time: String = "",
    val payment: String = "",
    val paymentCode: String = "",
    val tendered: Double? = null,
    val change: Double? = null,
    val cardRef: String? = null,
    val cashier: String = "",
    val cashierId: Long = 0,
    val shiftId: String? = null,
    val shiftName: String? = null,
    val waiter: String = "",
    val table: String = "",
    val splitPerson: Int? = null,
    val subtotal: Double = 0.0,
    val itemDiscountsTotal: Double = 0.0,
    val orderDiscountAmount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val discountLabel: String = "",
    val taxableSubtotal: Double = 0.0,
    val taxRate: Double = 10.0,
    val tax: Double = 0.0,
    val total: Double = 0.0,
    val lineItems: List<TransactionLineItem> = emptyList(),
    val items: List<String> = emptyList(),
    val voidReason: String? = null,
    val voidAt: String? = null,
    val voidBy: String? = null,
    val voidById: Long? = null,
    val voidAuthorizedRole: String? = null,
    val voidRequestedBy: String? = null,
    val voidRequestedById: Long? = null
)

@Serializable
data class AppState(
    val language: String = "id",
    val activeView: String = "pos",
    val orderType: String = "dineIn",
    val table: String = "M3",
    val carts: Map<String, List<CartItem>> = emptyMap(),
    val splitBills: Map<String, List<SplitBill>> = emptyMap(),
    val splitPersonCounters: Map<String, Int> = emptyMap(),
    val orderIds: Map<String, String> = emptyMap(),
    val orderMeta: Map<String, OrderMeta> = emptyMap(),
    val nextOrderNumber: Long = 1,
    val nextInvoiceNumber: Long = 1,
    val nextSplitBillNumber: Long = 1,
    val nextShiftNumber: Long = 1,
    val settings: AppSettings = AppSettings(),
    val categories: List<String> = emptyList(),
    val users: List<UserRecord> = emptyList(),
    val roles: List<RoleRecord> = emptyList(),
    val user: ActiveUser = ActiveUser(),
    val shift: ShiftState = ShiftState(),
    val shiftHistory: List<ShiftRecord> = emptyList(),
    val products: List<ProductRecord> = emptyList(),
    val tables: List<TableRecord> = emptyList(),
    val tickets: List<KitchenTicket> = emptyList(),
    val transactions: List<TransactionRecord> = emptyList()
)

@Serializable
data class CartTotals(
    val subtotal: Double = 0.0,
    val itemDiscountsTotal: Double = 0.0,
    val orderDiscountAmount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val discountLabel: String = "",
    val taxableSubtotal: Double = 0.0,
    val taxRate: Double = 10.0,
    val tax: Double = 0.0,
    val total: Double = 0.0
)

@Serializable
data class TransactionSummary(
    val count: Long = 0,
    val voidCount: Long = 0,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val tax: Double = 0.0,
    val taxable: Double = 0.0,
    val nonTaxable: Double = 0.0,
    val sales: Double = 0.0,
    val collected: Double = 0.0,
    val cash: Double = 0.0,
    val card: Double = 0.0,
    val qris: Double = 0.0,
    val minDate: String = "",
    val maxDate: String = ""
)

@Serializable
data class TopItemStat(
    val name: String,
    val qty: Long = 0,
    val total: Double = 0.0
)

@Serializable
data class DailyRevenuePoint(
    val date: String,
    val total: Double = 0.0
)

@Serializable
data class TransactionQueryResult(
    val rows: List<TransactionRecord> = emptyList(),
    val total: Long = 0,
    val page: Int = 1,
    val pageSize: Int = 25,
    val totalPages: Int = 1,
    val summary: TransactionSummary = TransactionSummary(),
    val topItems: List<TopItemStat> = emptyList(),
    val daily: List<DailyRevenuePoint> = emptyList(),
    val month: String = ""
)

@Serializable
data class ShiftQueryResult(
    val rows: List<ShiftRecord> = emptyList(),
    val total: Long = 0,
    val page: Int = 1,
    val pageSize: Int = 10,
    val totalPages: Int = 1
)

@Serializable
data class LiveShiftDashboard(
    val todaySales: Double = 0.0,
    val todayCount: Long = 0,
    val todayVoidCount: Long = 0,
    val activeShiftSales: Double = 0.0,
    val activeShiftCount: Long = 0,
    val activeShiftPayments: PaymentTotals = PaymentTotals(),
    val expectedCash: Double = 0.0,
    val suggestedShiftName: String = "Shift Pagi"
)

@Serializable
data class ReceiptRow(
    val left: String,
    val right: String,
    val sectionStart: Boolean = false,
    val emphasis: Boolean = false
)

@Serializable
data class NativeReceipt(
    val logo: String = "",
    val heading: String = "",
    val meta: List<String> = emptyList(),
    val rows: List<ReceiptRow> = emptyList(),
    val notes: List<String> = emptyList(),
    val footer: List<String> = emptyList()
)

@Serializable
data class ResetResult(
    val deletedTransactions: Int = 0,
    val deletedShifts: Int = 0
)

@Serializable
data class SplitAllocationInput(
    val id: Long,
    val qty: Long
)

@Serializable
data class TransactionQueryOptions(
    val page: Int = 1,
    val pageSize: Int = 25,
    val from: String = "",
    val to: String = "",
    val payment: String = "",
    val cashier: String = "",
    val search: String = "",
    val month: String = ""
)

@Serializable
data class ShiftQueryOptions(
    val page: Int = 1,
    val pageSize: Int = 10,
    val search: String = ""
)

