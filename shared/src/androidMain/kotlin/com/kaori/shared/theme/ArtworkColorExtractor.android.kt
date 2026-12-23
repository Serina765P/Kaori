package com.kaori.shared.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

actual suspend fun decodeCoverPixelsForPalette(
    imageBytes: ByteArray,
    maxDim: Int,
): IntArray? = withContext(Dispatchers.IO) {
    if (imageBytes.isEmpty()) return@withContext null
    val decoded = try {
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
    } catch (_: Throwable) {
        null
    } ?: return@withContext null
    var scaled: Bitmap? = null
    try {
        val limit = maxDim.coerceAtLeast(1)
        val maxSide = maxOf(decoded.width, decoded.height)
        val scale = if (maxSide > limit) limit.toFloat() / maxSide.toFloat() else 1f
        val targetWidth = maxOf(1, (decoded.width * scale).roundToInt())
        val targetHeight = maxOf(1, (decoded.height * scale).roundToInt())
        scaled = if (targetWidth != decoded.width || targetHeight != decoded.height) {
            Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
        } else {
            decoded
        }
        val pixels = IntArray(targetWidth * targetHeight)
        scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
        pixels
    } catch (_: Throwable) {
        null
    } finally {
        if (scaled != null && scaled !== decoded && !scaled.isRecycled) {
            scaled.recycle()
        }
        if (!decoded.isRecycled) {
            decoded.recycle()
        }
    }
}
