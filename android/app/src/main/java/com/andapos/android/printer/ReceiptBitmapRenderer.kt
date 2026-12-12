package com.andapos.android.printer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.Base64
import com.andapos.android.data.NativeReceipt
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

data class RenderedRaster(
    val rgba: ByteArray,
    val width: Int,
    val height: Int
)

object ReceiptBitmapRenderer {
    fun render(receipt: NativeReceipt, paperWidthMm: Int, fontStyle: String): RenderedRaster {
        val bitmap = renderBitmap(receipt, paperWidthMm, fontStyle)
        val buffer = ByteBuffer.allocate(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(buffer)
        val rgba = buffer.array()
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()
        return RenderedRaster(rgba = rgba, width = width, height = height)
    }

    fun renderBitmap(receipt: NativeReceipt, paperWidthMm: Int, fontStyle: String): Bitmap {
        val targetWidth = if (paperWidthMm <= 58) 384 else 576
        val sidePad = if (paperWidthMm <= 58) 8f else 12f
        val contentWidth = targetWidth - sidePad * 2f
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val useSans = fontStyle == "sansClean" || fontStyle == "distinct"

        val baseSize = if (paperWidthMm <= 58) 20f else 22f
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = baseSize + 5f
            typeface = if (useSans) sansBold else monoBold
            textAlign = Paint.Align.CENTER
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = baseSize - 2f
            typeface = if (useSans) sans else mono
            textAlign = Paint.Align.CENTER
        }
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = baseSize
            typeface = if (fontStyle == "bold") {
                if (useSans) sansBold else monoBold
            } else {
                if (useSans) sans else mono
            }
        }
        val rowBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = baseSize
            typeface = if (useSans) sansBold else monoBold
        }
        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
        }

        val logoBitmap = decodeDataUriBitmap(receipt.logo, if (paperWidthMm <= 58) 180 else 240)
        val lineHeight = baseSize * 1.32f
        var estimatedHeight = 24f
        if (logoBitmap != null) estimatedHeight += logoBitmap.height + 16f
        estimatedHeight += wrapText(receipt.heading, contentWidth, headingPaint).size * (baseSize + 10f)
        receipt.meta.forEach { m ->
            estimatedHeight += wrapText(m, contentWidth, metaPaint).size * (baseSize + 2f)
        }
        estimatedHeight += 18f
        receipt.rows.forEach { row ->
            if (row.sectionStart) estimatedHeight += 14f
            val paint = if (row.emphasis) rowBoldPaint else rowPaint
            val rightW = if (row.right.isNotBlank()) paint.measureText(row.right) + 8f else 0f
            val leftW = (contentWidth - rightW).coerceAtLeast(contentWidth * 0.45f)
            val wrapped = wrapText(row.left, leftW, paint)
            estimatedHeight += max(1, wrapped.size) * lineHeight
        }
        estimatedHeight += 24f
        receipt.notes.forEach { n ->
            estimatedHeight += wrapText(n, contentWidth, rowPaint).size * lineHeight
        }
        receipt.footer.forEach { f ->
            estimatedHeight += wrapText(f, contentWidth, metaPaint).size * (baseSize + 3f)
        }
        estimatedHeight += 56f

        val finalHeight = ceil(estimatedHeight).toInt().coerceAtLeast(120)
        val bitmap = Bitmap.createBitmap(targetWidth, finalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        var y = 16f
        if (logoBitmap != null) {
            val left = (targetWidth - logoBitmap.width) / 2f
            canvas.drawBitmap(logoBitmap, left, y, null)
            y += logoBitmap.height + 14f
            logoBitmap.recycle()
        }

        val centerX = targetWidth / 2f
        for (line in wrapText(receipt.heading, contentWidth, headingPaint)) {
            y += baseSize + 6f
            canvas.drawText(line, centerX, y, headingPaint)
        }
        for (meta in receipt.meta) {
            for (line in wrapText(meta, contentWidth, metaPaint)) {
                y += baseSize + 2f
                canvas.drawText(line, centerX, y, metaPaint)
            }
        }
        y += 14f

        for (row in receipt.rows) {
            if (row.sectionStart) {
                y += 4f
                canvas.drawLine(sidePad, y, targetWidth - sidePad, y, linePaint)
                y += 10f
            }
            val paint = if (row.emphasis) rowBoldPaint else rowPaint
            val rightW = if (row.right.isNotBlank()) paint.measureText(row.right) + 8f else 0f
            val leftMax = (contentWidth - rightW).coerceAtLeast(contentWidth * 0.45f)
            val lines = wrapText(row.left, leftMax, paint)
            lines.forEachIndexed { idx, part ->
                y += lineHeight
                canvas.drawText(part, sidePad, y, paint)
                if (idx == 0 && row.right.isNotBlank()) {
                    val rw = paint.measureText(row.right)
                    canvas.drawText(row.right, targetWidth - sidePad - rw, y, paint)
                }
            }
        }

        y += 12f
        for (note in receipt.notes) {
            for (part in wrapText(note, contentWidth, rowPaint)) {
                y += lineHeight
                canvas.drawText(part, sidePad, y, rowPaint)
            }
        }

        y += 8f
        for (footer in receipt.footer) {
            for (part in wrapText(footer, contentWidth, metaPaint)) {
                y += baseSize + 3f
                canvas.drawText(part, centerX, y, metaPaint)
            }
        }

        val usedHeight = (y + 16f).roundToInt().coerceIn(80, finalHeight)
        return if (usedHeight < finalHeight) {
            Bitmap.createBitmap(bitmap, 0, 0, targetWidth, usedHeight).also { bitmap.recycle() }
        } else {
            bitmap
        }
    }

    private fun decodeDataUriBitmap(dataUri: String, maxWidth: Int): Bitmap? {
        if (!dataUri.startsWith("data:image")) return null
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0) return null
        return try {
            val raw = Base64.decode(dataUri.substring(commaIdx + 1), Base64.DEFAULT)
            val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
            if (decoded.width <= maxWidth) {
                decoded
            } else {
                val h = (decoded.height * (maxWidth.toFloat() / decoded.width)).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, maxWidth, h, true)
                decoded.recycle()
                scaled
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun wrapText(text: String, maxWidth: Float, paint: Paint): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("")
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        val bounds = Rect()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            paint.getTextBounds(candidate, 0, candidate.length, bounds)
            if (bounds.width() <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                lines.add(current)
                current = word
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}

