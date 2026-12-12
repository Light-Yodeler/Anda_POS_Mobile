package com.andapos.android.printer

import android.content.Context
import android.graphics.Bitmap
import android.os.RemoteException
import com.sunmi.peripheral.printer.InnerPrinterCallback
import com.sunmi.peripheral.printer.InnerPrinterException
import com.sunmi.peripheral.printer.InnerPrinterManager
import com.sunmi.peripheral.printer.InnerResultCallback
import com.sunmi.peripheral.printer.SunmiPrinterService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class SunmiStatus(
    val bound: Boolean = false,
    val statusCode: Int = -1,
    val statusLabel: String = "Belum terhubung",
    val printerSerial: String = ""
)

class SunmiPrinterClient(private val context: Context) {
    private val appContext = context.applicationContext

    @Volatile
    private var service: SunmiPrinterService? = null

    private val _status = MutableStateFlow(SunmiStatus())
    val status: StateFlow<SunmiStatus> = _status.asStateFlow()

    private val callback = object : InnerPrinterCallback() {
        override fun onConnected(svc: SunmiPrinterService?) {
            service = svc
            refreshStatus()
        }

        override fun onDisconnected() {
            service = null
            _status.value = SunmiStatus(
                bound = false,
                statusCode = -1,
                statusLabel = "Layanan printer Sunmi terputus"
            )
        }
    }

    fun bind() {
        try {
            InnerPrinterManager.getInstance().bindService(appContext, callback)
        } catch (_: InnerPrinterException) {
            _status.value = SunmiStatus(
                bound = false,
                statusCode = -1,
                statusLabel = "Perangkat ini tidak memiliki layanan Sunmi InnerPrinter"
            )
        } catch (_: Throwable) {
            _status.value = SunmiStatus(
                bound = false,
                statusCode = -1,
                statusLabel = "Gagal mengikat layanan printer Sunmi"
            )
        }
    }

    fun unbind() {
        try {
            InnerPrinterManager.getInstance().unBindService(appContext, callback)
        } catch (_: Throwable) {
        }
        service = null
    }

    fun refreshStatus(): SunmiStatus {
        val svc = service ?: return SunmiStatus(
            bound = false,
            statusCode = -1,
            statusLabel = "Layanan Sunmi belum terikat"
        ).also { _status.value = it }

        val next = try {
            val code = svc.updatePrinterState()
            val serial = try {
                svc.printerSerialNo ?: ""
            } catch (_: Throwable) {
                ""
            }
            SunmiStatus(
                bound = true,
                statusCode = code,
                statusLabel = describeStatusCode(code),
                printerSerial = serial
            )
        } catch (e: RemoteException) {
            SunmiStatus(
                bound = false,
                statusCode = -1,
                statusLabel = e.message ?: "Kesalahan IPC printer Sunmi"
            )
        }
        _status.value = next
        return next
    }

    suspend fun sendRawEscPos(bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val svc = readyServiceOrFailure().getOrElse { return@withContext Result.failure(it) }
            // Sequential 1 KB IPC chunks prevent Sunmi binder buffer drops on logos/raster commands.
            val chunkSize = 1024
            var offset = 0
            while (offset < bytes.size) {
                val end = (offset + chunkSize).coerceAtMost(bytes.size)
                val slice = bytes.copyOfRange(offset, end)
                val step = awaitSunmiCall { cb -> svc.sendRAWData(slice, cb) }
                if (step.isFailure) return@withContext step
                offset = end
            }
            refreshStatus()
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun printBitmapReceipt(bitmap: Bitmap, feedLines: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val svc = readyServiceOrFailure().getOrElse { return@withContext Result.failure(it) }
                awaitSunmiCall { cb -> svc.printerInit(cb) }.getOrElse { return@withContext Result.failure(it) }
                awaitSunmiCall { cb -> svc.printBitmap(bitmap, cb) }.getOrElse { return@withContext Result.failure(it) }
                awaitSunmiCall { cb -> svc.lineWrap(feedLines.coerceIn(1, 10), cb) }.getOrElse {
                    return@withContext Result.failure(it)
                }
                refreshStatus()
                Result.success(Unit)
            } catch (e: TimeoutCancellationException) {
                Result.failure(e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

    private fun readyServiceOrFailure(): Result<SunmiPrinterService> {
        val svc = service ?: run {
            bind()
            return Result.failure(
                IllegalStateException("Printer bawaan Sunmi belum siap. Pastikan menjalankan di perangkat SUNMI V2.")
            )
        }
        val code = svc.updatePrinterState()
        return when (code) {
            4 -> Result.failure(IllegalStateException("Kertas thermal habis (out of paper)."))
            5 -> Result.failure(IllegalStateException("Head printer terlalu panas (overheated)."))
            7 -> Result.failure(IllegalStateException("Penutup kertas printer terbuka."))
            else -> Result.success(svc)
        }
    }

    private suspend fun awaitSunmiCall(block: (InnerResultCallback) -> Unit): Result<Unit> {
        val done = CompletableDeferred<Result<Unit>>()
        block(
            object : InnerResultCallback() {
                override fun onRunResult(isSuccess: Boolean) {
                    if (!done.isCompleted) {
                        done.complete(
                            if (isSuccess) Result.success(Unit)
                            else Result.failure(IllegalStateException("Printer Sunmi gagal menjalankan perintah cetak."))
                        )
                    }
                }

                override fun onReturnString(result: String?) {}

                override fun onRaiseException(code: Int, msg: String?) {
                    if (!done.isCompleted) {
                        done.complete(
                            Result.failure(
                                IllegalStateException("Error Sunmi ($code): ${msg ?: "Unknown"}")
                            )
                        )
                    }
                }

                override fun onPrintResult(code: Int, msg: String?) {
                    if (!done.isCompleted) {
                        if (code == 0) done.complete(Result.success(Unit))
                        else done.complete(
                            Result.failure(
                                IllegalStateException("Cetak Sunmi gagal ($code): ${msg ?: ""}")
                            )
                        )
                    }
                }
            }
        )
        return withTimeout(12_000L) { done.await() }
    }

    companion object {
        private fun describeStatusCode(code: Int): String = when (code) {
            1 -> "Printer Sunmi 58mm siap digunakan"
            2 -> "Sedang menyiapkan / update printer"
            3 -> "Komunikasi printer bermasalah"
            4 -> "Kertas thermal habis"
            5 -> "Printer terlalu panas"
            6 -> "Penutup kertas terbuka"
            7 -> "Penutup kertas terbuka"
            8 -> "Pisau pemotong macet"
            9 -> "Cutter kembali normal"
            505 -> "Printer tidak terdeteksi"
            else -> "Status printer: kode $code"
        }
    }
}

