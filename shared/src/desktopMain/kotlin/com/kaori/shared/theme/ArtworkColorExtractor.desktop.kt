package com.kaori.shared.theme

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.roundToInt

actual suspend fun decodeCoverPixelsForPalette(
    imageBytes: ByteArray,
    maxDim: Int,
): IntArray? = withContext(Dispatchers.IO) {
    if (imageBytes.isEmpty()) return@withContext null
    try {
        val source = ByteArrayInputStream(imageBytes).use { ImageIO.read(it) } ?: return@withContext null
        val limit = maxDim.coerceAtLeast(1)
        val maxSide = maxOf(source.width, source.height)
        val scale = if (maxSide > limit) limit.toFloat() / maxSide.toFloat() else 1f
        val targetWidth = maxOf(1, (source.width * scale).roundToInt())
        val targetHeight = maxOf(1, (source.height * scale).roundToInt())
        val scaled = BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB)
        val graphics = scaled.createGraphics()
        try {
            graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR,
            )
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null)
        } finally {
            graphics.dispose()
        }
        IntArray(targetWidth * targetHeight).also { pixels ->
            scaled.getRGB(0, 0, targetWidth, targetHeight, pixels, 0, targetWidth)
        }
    } catch (_: Throwable) {
        null
    }
}
