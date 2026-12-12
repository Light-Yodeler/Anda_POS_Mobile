package com.andapos.android.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

object FileExportHelper {
    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun copyUriToTempFile(context: Context, uri: Uri, targetName: String): File {
        val dest = File(context.cacheDir, targetName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Tidak dapat membaca berkas terpilih.")
        return dest
    }

    fun copyFileToUri(context: Context, source: File, destUri: Uri) {
        context.contentResolver.openOutputStream(destUri)?.use { output ->
            source.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: error("Tidak dapat menulis ke lokasi tujuan.")
    }

    /** Downscales brand logo to max 256px via two-pass stream decoding to prevent large heap allocations. */
    fun encodeBrandLogoDataUri(context: Context, uri: Uri): String {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: error("Gagal membaca gambar logo.")
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            error("Format gambar tidak didukung.")
        }
        val longest = max(opts.outWidth, opts.outHeight)
        var sample = 1
        while (longest / sample > 512) {
            sample *= 2
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(
                stream,
                null,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } ?: error("Format gambar tidak didukung.")

        val targetMax = 256f
        val scale = if (max(decoded.width, decoded.height) > targetMax) {
            targetMax / max(decoded.width, decoded.height).toFloat()
        } else {
            1f
        }
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.PNG, 90, out)
        if (resized !== decoded) resized.recycle()
        decoded.recycle()
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return "data:image/png;base64,$b64"
    }
}

