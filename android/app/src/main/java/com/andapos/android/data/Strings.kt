package com.andapos.android.data

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

object PosFormat {
    private val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()

    fun idr(amount: Double): String {
        val rounded = amount.roundToLong()
        val nf = NumberFormat.getIntegerInstance(idLocale)
        val absFormatted = nf.format(kotlin.math.abs(rounded))
        return if (rounded < 0) "-Rp $absFormatted" else "Rp $absFormatted"
    }

    fun compactNumber(amount: Double): String {
        val nf = NumberFormat.getIntegerInstance(idLocale)
        return nf.format(amount.roundToLong())
    }

    fun activeCartKey(state: AppState): String =
        if (state.orderType == "dineIn") "table:${state.table}" else "takeaway"

    fun reservedByProduct(state: AppState, productId: Long): Long {
        var total = 0L
        for (items in state.carts.values) {
            for (item in items) {
                if (item.id == productId) total += item.qty
            }
        }
        for (bills in state.splitBills.values) {
            for (bill in bills) {
                for (item in bill.items) {
                    if (item.id == productId) total += item.qty
                }
            }
        }
        return total
    }

    fun allOpenItems(state: AppState, key: String): List<CartItem> {
        val list = mutableListOf<CartItem>()
        list.addAll(state.carts[key].orEmpty())
        state.splitBills[key].orEmpty().forEach { list.addAll(it.items) }
        return list
    }

    fun viewLabel(view: String, lang: String): String {
        val en = lang == "en"
        return when (view) {
            "pos" -> if (en) "POS" else "Kasir"
            "tables" -> if (en) "Tables" else "Meja"
            "kitchen" -> if (en) "Kitchen" else "Dapur"
            "inventory" -> if (en) "Stock" else "Stok"
            "menuManagement" -> "Menu"
            "tableManagement" -> if (en) "Tables Setup" else "Atur Meja"
            "users" -> if (en) "Users & Roles" else "Staf & Role"
            "shift" -> "Shift"
            "reports" -> if (en) "Reports" else "Laporan"
            "settings" -> if (en) "Settings" else "Pengaturan"
            else -> view
        }
    }

    fun roleLabel(roles: List<RoleRecord>, roleId: String, lang: String): String {
        val found = roles.firstOrNull { it.id == roleId } ?: return roleId
        return if (lang == "en") found.nameEn else found.nameId
    }

    fun productName(product: ProductRecord, lang: String): String =
        if (lang == "en" && product.en.isNotBlank()) product.en else product.name

    fun cartItemName(item: CartItem, lang: String): String =
        if (lang == "en" && item.en.isNotBlank()) item.en else item.name

    private val idMonths = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )
    private val enMonths = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    fun formatFullDate(isoDate: String, lang: String): String {
        val parts = isoDate.trim().split("-")
        if (parts.size != 3) return isoDate.trim()
        val year = parts[0]
        val monthIdx = (parts[1].toIntOrNull() ?: 0) - 1
        val day = parts[2].toIntOrNull() ?: return isoDate.trim()
        val months = if (lang == "en") enMonths else idMonths
        val monthName = months.getOrNull(monthIdx) ?: return isoDate.trim()
        return "$day $monthName $year"
    }

    fun formatMonthYear(yearMonth: String, lang: String): String {
        val parts = yearMonth.trim().split("-")
        if (parts.size != 2) return yearMonth.trim()
        val monthIdx = (parts[1].toIntOrNull() ?: 0) - 1
        val months = if (lang == "en") enMonths else idMonths
        val monthName = months.getOrNull(monthIdx) ?: return yearMonth.trim()
        return "$monthName ${parts[0]}"
    }

    fun formatSummaryPeriod(
        fromFilter: String,
        toFilter: String,
        minDate: String,
        maxDate: String,
        fallbackMonth: String,
        lang: String
    ): String {
        val f = fromFilter.trim()
        val t = toFilter.trim()
        val (filterStart, filterEnd) = when {
            f.isEmpty() && t.length >= 7 -> "${t.substring(0, 7)}-01" to t
            f.isNotEmpty() && t.isEmpty() -> f to f
            else -> f to t
        }
        val start = minDate.trim().ifEmpty { filterStart }
        val end = maxDate.trim().ifEmpty { filterEnd }
        return when {
            start.isNotEmpty() && end.isNotEmpty() -> {
                if (start == end) formatFullDate(start, lang)
                else "${formatFullDate(start, lang)} - ${formatFullDate(end, lang)}"
            }
            start.isNotEmpty() -> formatFullDate(start, lang)
            fallbackMonth.isNotBlank() -> {
                val monthLabel = formatMonthYear(fallbackMonth, lang)
                if (lang == "en") "All dates ($monthLabel)" else "Semua tanggal ($monthLabel)"
            }
            else -> if (lang == "en") "All dates" else "Semua tanggal"
        }
    }

    /** Formats a numeric value for text field editing without losing fractional cents or using scientific notation. */
    fun formatDecimalInput(value: Double): String {
        if (!value.isFinite() || value == 0.0) return "0"
        val bd = java.math.BigDecimal.valueOf(value).stripTrailingZeros()
        return if (bd.compareTo(java.math.BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
    }

    /** Sanitizes user numeric input to digits and at most a single decimal point. */
    fun filterDecimalInput(raw: String): String {
        var dotSeen = false
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch.isDigit()) {
                out.append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                out.append(ch)
            }
        }
        return out.toString()
    }

    /** Returns floor tables plus any custom ad-hoc tables (e.g. M22) that hold open items or split bills. */
    fun floorTables(state: AppState): List<TableRecord> {
        val known = state.tables.map { it.id.uppercase() }.toMutableSet()
        val extra = (state.carts.keys + state.splitBills.keys)
            .mapNotNull { it.removePrefix("table:").takeIf { k -> k != it && k.isNotBlank() } }
            .filter { id ->
                allOpenItems(state, "table:$id").isNotEmpty() && known.add(id.uppercase())
            }
            .map { TableRecord(id = it, seats = 4, status = "occupied") }
        return state.tables + extra
    }
}

data class BilingualText(val id: String, val en: String)

fun AppState.t(idText: String, enText: String): String =
    if (language == "en") enText else idText

