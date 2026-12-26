package com.example.dragodino.detection

import android.media.Image

/**
 * Stride-aware converter that downsamples an RGBA_8888 [Image] directly into a reusable [LumaFrame]
 * without allocating full-resolution Bitmaps every frame.
 */
class ImageToLumaConverter(private var targetWidth: Int = 320) {
    private var reusableBuffer: ByteArray = ByteArray(0)

    fun setTargetWidth(width: Int) {
        targetWidth = width.coerceIn(160, 640)
    }

    fun convert(image: Image, timestampMs: Long = System.currentTimeMillis()): LumaFrame? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val srcWidth = image.width
        val srcHeight = image.height
        if (srcWidth <= 0 || srcHeight <= 0 || pixelStride < 3 || rowStride < srcWidth * pixelStride) {
            return null
        }

        val outWidth = targetWidth.coerceAtMost(srcWidth)
        val outHeight = ((srcHeight.toLong() * outWidth) / srcWidth).toInt().coerceAtLeast(1)
        val needed = outWidth * outHeight
        if (reusableBuffer.size < needed) {
            reusableBuffer = ByteArray(needed)
        }

        val limit = buffer.limit()
        var outIdx = 0
        for (oy in 0 until outHeight) {
            val sy = (oy * srcHeight) / outHeight
            val rowOffset = sy.toLong() * rowStride.toLong()
            for (ox in 0 until outWidth) {
                val sx = (ox * srcWidth) / outWidth
                val offsetLong = rowOffset + sx.toLong() * pixelStride.toLong()
                if (offsetLong >= 0L && offsetLong + 2L < limit.toLong()) {
                    val offset = offsetLong.toInt()
                    val r = buffer.get(offset).toInt() and 0xFF
                    val g = buffer.get(offset + 1).toInt() and 0xFF
                    val b = buffer.get(offset + 2).toInt() and 0xFF
                    // Fast integer BT.601 luminance approximation
                    val luma = (77 * r + 150 * g + 29 * b) ushr 8
                    reusableBuffer[outIdx] = luma.toByte()
                } else {
                    reusableBuffer[outIdx] = 0
                }
                outIdx++
            }
        }

        return LumaFrame(
            width = outWidth,
            height = outHeight,
            pixels = reusableBuffer,
            timestampMs = timestampMs
        )
    }
}
