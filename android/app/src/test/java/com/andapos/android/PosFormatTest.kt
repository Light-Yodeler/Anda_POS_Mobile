package com.andapos.android

import com.andapos.android.data.AppSettings
import com.andapos.android.data.AppState
import com.andapos.android.data.CartItem
import com.andapos.android.data.PosFormat
import com.andapos.android.data.ProductRecord
import com.andapos.android.data.TableRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PosFormatTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun idrFormattingUsesIndonesianGrouping() {
        assertEquals("Rp 68.000", PosFormat.idr(68000.0))
        assertEquals("-Rp 5.000", PosFormat.idr(-5000.0))
        assertEquals("Rp 0", PosFormat.idr(0.0))
    }

    @Test
    fun appStateJsonRoundtripPreservesSunmiAndCompatFields() {
        val initial = AppState(
            language = "id",
            orderType = "dineIn",
            table = "M3",
            settings = AppSettings(
                printerWidth = 58,
                directPrintColumns = 32,
                printerTransport = "sunmi_builtin"
            ),
            products = listOf(
                ProductRecord(
                    id = 1,
                    name = "Nasi Goreng Anda",
                    en = "Anda Fried Rice",
                    category = "Makanan",
                    price = 68000.0,
                    stock = 24
                )
            ),
            carts = mapOf(
                "table:M3" to listOf(
                    CartItem(id = 1, name = "Nasi Goreng Anda", price = 68000.0, qty = 2)
                )
            )
        )

        val encoded = json.encodeToString(initial)
        val decoded = json.decodeFromString<AppState>(encoded)
        assertEquals("sunmi_builtin", decoded.settings.printerTransport)
        assertEquals(58, decoded.settings.printerWidth)
        assertEquals(2L, PosFormat.reservedByProduct(decoded, 1L))
        assertTrue(PosFormat.activeCartKey(decoded) == "table:M3")
    }

    @Test
    fun canonicalRoleViewKeysHaveDisplayLabels() {
        assertEquals("Shift", PosFormat.viewLabel("shift", "id"))
        assertEquals("Menu", PosFormat.viewLabel("menuManagement", "id"))
        assertEquals("Tables Setup", PosFormat.viewLabel("tableManagement", "en"))
    }

    @Test
    fun summaryPeriodFormatsDateMonthAndYearAcrossCases() {
        assertEquals(
            "15 November 2026",
            PosFormat.formatSummaryPeriod("", "", "2026-11-15", "2026-11-15", "2026-11", "id")
        )
        assertEquals(
            "1 November 2026 - 15 November 2026",
            PosFormat.formatSummaryPeriod("", "", "2026-11-01", "2026-11-15", "2026-11", "en")
        )
        assertEquals(
            "10 November 2026",
            PosFormat.formatSummaryPeriod("2026-11-10", "", "", "", "2026-11", "en")
        )
        assertEquals(
            "All dates (November 2026)",
            PosFormat.formatSummaryPeriod("", "", "", "", "2026-11", "en")
        )
    }

    @Test
    fun decimalInputHelpersPreserveFractionalTotalsAndSingleDot() {
        assertEquals("0", PosFormat.formatDecimalInput(0.0))
        assertEquals("68000", PosFormat.formatDecimalInput(68000.0))
        assertEquals("1000.5", PosFormat.formatDecimalInput(1000.5))
        assertEquals("10.25", PosFormat.formatDecimalInput(10.25))

        assertEquals("10.52", PosFormat.filterDecimalInput("10.5.2a"))
        assertEquals("1234", PosFormat.filterDecimalInput("Rp 1,234"))
        assertEquals("", PosFormat.filterDecimalInput("abc"))
    }

    @Test
    fun floorTablesIncludesCustomOccupiedTablesWithoutDuplication() {
        val item = CartItem(id = 1, name = "Kopi", price = 15000.0, qty = 1)
        val state = AppState(
            tables = listOf(
                TableRecord(id = "M1", seats = 4, status = "available"),
                TableRecord(id = "M2", seats = 4, status = "occupied")
            ),
            carts = mapOf(
                "table:m2" to listOf(item),
                "table:M22" to listOf(item)
            )
        )

        val floor = PosFormat.floorTables(state)
        assertEquals(listOf("M1", "M2", "M22"), floor.map { it.id })
    }
}

