package com.andapos.android.printer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class TcpPrinterClient {
    suspend fun sendRawEscPos(addressInput: String, bytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            val trimmed = addressInput.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Alamat IP printer jaringan belum diisi (contoh: 192.168.1.50:9100).")
                )
            }
            val parts = trimmed.split(":")
            if (parts.size > 2) {
                return@withContext Result.failure(IllegalStateException("Format IP atau port printer tidak valid."))
            }
            val host = parts[0].trim()
            val port = if (parts.size == 2) {
                parts[1].trim().toIntOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Format port printer tidak valid."))
            } else {
                9100
            }
            if (host.isEmpty() || port !in 1..65535) {
                return@withContext Result.failure(IllegalStateException("Format IP atau port printer tidak valid."))
            }

            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), 4500)
                socket.soTimeout = 6000
                val out = socket.getOutputStream()
                val chunkSize = 4096
                var offset = 0
                while (offset < bytes.size) {
                    val end = (offset + chunkSize).coerceAtMost(bytes.size)
                    out.write(bytes, offset, end - offset)
                    offset = end
                }
                out.flush()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(IllegalStateException("Gagal mengirim ke printer Wi-Fi/LAN ($host:$port): ${e.message ?: "timeout"}"))
            } finally {
                try {
                    socket.close()
                } catch (_: Throwable) {
                }
            }
        }
}

