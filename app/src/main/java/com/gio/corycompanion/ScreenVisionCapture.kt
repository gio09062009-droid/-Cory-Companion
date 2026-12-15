package com.gio.corycompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Captura local cada 2 s. Solo entrega JPEG cuando el muestreo local detecta
 * un cambio visual relevante. La app nunca guarda las capturas en almacenamiento.
 */
class ScreenVisionCapture(
    private val context: Context,
    private val projection: MediaProjection,
    private val onChangedFrame: (String) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var running = false
    private var lastSignature: IntArray? = null
    private var lastSentAt = 0L
    private val intervalMs = 2000L
    private val minSendGapMs = 6000L

    private val captureTask = object : Runnable {
        override fun run() {
            if (!running) return
            tryCapture()
            if (running) handler.postDelayed(this, intervalMs)
        }
    }

    fun start() {
        if (running) return
        val metrics = context.resources.displayMetrics
        val originalWidth = metrics.widthPixels.coerceAtLeast(1)
        val originalHeight = metrics.heightPixels.coerceAtLeast(1)
        val scale = min(1f, 720f / originalWidth.toFloat())
        val width = max(1, (originalWidth * scale).toInt())
        val height = max(1, (originalHeight * scale).toInt())

        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        display = projection.createVirtualDisplay(
            "CoryScreenVision",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface,
            null,
            handler
        )
        running = true
        onStatus("Visión activa · revisando cada 2 s")
        handler.post(captureTask)
    }

    private fun tryCapture() {
        val image = try { reader?.acquireLatestImage() } catch (_: Exception) { null } ?: return
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedWidth = image.width + rowPadding / pixelStride
            val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            padded.copyPixelsFromBuffer(buffer)
            val bitmap = if (paddedWidth != image.width) {
                Bitmap.createBitmap(padded, 0, 0, image.width, image.height).also { padded.recycle() }
            } else padded

            val signature = sample(bitmap)
            val previous = lastSignature
            val changed = previous == null || meaningfulChange(previous, signature)
            lastSignature = signature

            val now = System.currentTimeMillis()
            if (changed && now - lastSentAt >= minSendGapMs) {
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 58, output)
                val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                lastSentAt = now
                onChangedFrame(encoded)
            }
            bitmap.recycle()
        } catch (_: Exception) {
            onStatus("No pude leer la captura")
        } finally {
            image.close()
        }
    }

    private fun sample(bitmap: Bitmap): IntArray {
        val cols = 16
        val rows = 16
        val values = IntArray(cols * rows)
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val px = min(bitmap.width - 1, (x + 0.5f).times(bitmap.width / cols.toFloat()).toInt())
                val py = min(bitmap.height - 1, (y + 0.5f).times(bitmap.height / rows.toFloat()).toInt())
                val color = bitmap.getPixel(px, py)
                val red = (color shr 16) and 0xff
                val green = (color shr 8) and 0xff
                val blue = color and 0xff
                values[y * cols + x] = (red * 299 + green * 587 + blue * 114) / 1000
            }
        }
        return values
    }

    private fun meaningfulChange(old: IntArray, fresh: IntArray): Boolean {
        var changedCells = 0
        var totalDifference = 0
        for (i in fresh.indices) {
            val difference = abs(fresh[i] - old[i])
            totalDifference += difference
            if (difference >= 24) changedCells++
        }
        return changedCells >= 12 && totalDifference / fresh.size >= 9
    }

    fun stop() {
        if (!running && display == null && reader == null) return
        running = false
        handler.removeCallbacks(captureTask)
        try { display?.release() } catch (_: Exception) {}
        display = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        lastSignature = null
        onStatus("Visión pausada")
    }
}
