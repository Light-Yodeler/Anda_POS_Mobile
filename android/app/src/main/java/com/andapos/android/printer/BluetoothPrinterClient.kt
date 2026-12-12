package com.andapos.android.printer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID

data class PairedPrinterDevice(
    val name: String,
    val address: String
)

class BluetoothPrinterClient(private val context: Context) {
    private val appContext = context.applicationContext
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<PairedPrinterDevice> {
        if (!hasConnectPermission()) return emptyList()
        val adapter = getAdapter() ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices
            .orEmpty()
            .map { dev ->
                PairedPrinterDevice(
                    name = dev.name ?: "Bluetooth Printer",
                    address = dev.address
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendRawEscPos(addressOrName: String, bytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!hasConnectPermission()) {
                return@withContext Result.failure(
                    IllegalStateException("Izin Bluetooth belum diberikan. Aktifkan izin Perangkat Sekitar di pengaturan.")
                )
            }
            val adapter = getAdapter()
                ?: return@withContext Result.failure(IllegalStateException("Adapter Bluetooth tidak tersedia."))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth perangkat masih nonaktif."))
            }

            val device: BluetoothDevice = findDevice(adapter, addressOrName)
                ?: return@withContext Result.failure(
                    IllegalStateException("Printer Bluetooth \"$addressOrName\" tidak ditemukan di daftar perangkat terhubung.")
                )

            try {
                adapter.cancelDiscovery()
            } catch (_: Throwable) {
            }

            var socket = try {
                device.createRfcommSocketToServiceRecord(sppUuid)
            } catch (e: Throwable) {
                return@withContext Result.failure(e)
            }

            try {
                try {
                    socket.connect()
                } catch (_: Throwable) {
                    socket.close()
                    val fallback = device.javaClass
                        .getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                        .invoke(device, 1) as android.bluetooth.BluetoothSocket
                    socket = fallback
                    socket.connect()
                }
                val out = socket.outputStream
                val chunkSize = 1024
                var offset = 0
                while (offset < bytes.size) {
                    val end = (offset + chunkSize).coerceAtMost(bytes.size)
                    out.write(bytes, offset, end - offset)
                    out.flush()
                    offset = end
                    if (offset < bytes.size) {
                        delay(20)
                    }
                }
                delay(150)
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(IllegalStateException("Gagal mencetak via Bluetooth: ${e.message ?: "koneksi gagal"}"))
            } finally {
                try {
                    socket.close()
                } catch (_: Throwable) {
                }
            }
        }

    private fun getAdapter(): BluetoothAdapter? {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    @SuppressLint("MissingPermission")
    private fun findDevice(adapter: BluetoothAdapter, query: String): BluetoothDevice? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        if (BluetoothAdapter.checkBluetoothAddress(trimmed.uppercase())) {
            return adapter.getRemoteDevice(trimmed.uppercase())
        }
        return adapter.bondedDevices
            .orEmpty()
            .firstOrNull { dev ->
                dev.address.equals(trimmed, ignoreCase = true) ||
                    (dev.name ?: "").contains(trimmed, ignoreCase = true)
            }
    }
}

