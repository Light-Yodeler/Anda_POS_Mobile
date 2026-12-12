package com.andapos.android.printer

import android.content.Context
import com.andapos.android.data.NativeReceipt
import com.andapos.android.data.PosRepository
import com.andapos.android.data.TransactionRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class PrinterManager(
    context: Context,
    private val repository: PosRepository
) {
    val sunmi = SunmiPrinterClient(context)
    val bluetooth = BluetoothPrinterClient(context)
    val tcp = TcpPrinterClient()

    val sunmiStatus: StateFlow<SunmiStatus> = sunmi.status

    fun start() {
        sunmi.bind()
    }

    fun stop() {
        sunmi.unbind()
    }

    suspend fun printTransaction(tx: TransactionRecord, copyType: String): Result<Unit> =
        dispatchReceipt(
            buildModel = { repository.buildReceiptModel(tx, copyType) },
            buildEscpos = { repository.buildEscposBytes(tx, copyType) }
        )

    suspend fun printTestReceipt(): Result<Unit> =
        dispatchReceipt(
            buildModel = { repository.buildTestReceiptModel() },
            buildEscpos = { repository.buildTestEscposBytes() }
        )

    private suspend fun dispatchReceipt(
        buildModel: suspend () -> Result<NativeReceipt>,
        buildEscpos: suspend () -> Result<ByteArray>
    ): Result<Unit> {
        val settings = repository.state.value.settings
        if (settings.directPrintMode == "raster") {
            val model = buildModel().getOrElse { return Result.failure(it) }
            if (settings.printerTransport != "bluetooth" && settings.printerTransport != "tcp") {
                val bitmap = withContext(Dispatchers.Default) {
                    ReceiptBitmapRenderer.renderBitmap(
                        receipt = model,
                        paperWidthMm = settings.printerWidth,
                        fontStyle = settings.receiptFontStyle
                    )
                }
                return sunmi.printBitmapReceipt(bitmap, settings.cutFeedLines)
            }
            val raster = withContext(Dispatchers.Default) {
                ReceiptBitmapRenderer.render(
                    receipt = model,
                    paperWidthMm = settings.printerWidth,
                    fontStyle = settings.receiptFontStyle
                )
            }
            val bytes = repository.rgbaToEscposRaster(raster.rgba, raster.width, raster.height)
                .getOrElse { return Result.failure(it) }
            return dispatchRaw(bytes)
        }

        val bytes = buildEscpos().getOrElse { return Result.failure(it) }
        return dispatchRaw(bytes)
    }

    private suspend fun dispatchRaw(bytes: ByteArray): Result<Unit> {
        val settings = repository.state.value.settings
        return when (settings.printerTransport) {
            "bluetooth" -> {
                val target = settings.printerAddress.ifBlank { settings.printerName }
                bluetooth.sendRawEscPos(target, bytes)
            }
            "tcp" -> {
                tcp.sendRawEscPos(settings.printerAddress, bytes)
            }
            else -> sunmi.sendRawEscPos(bytes)
        }
    }
}

