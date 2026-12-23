package com.kaori.shared.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HUE_BUCKET_COUNT = 24
private const val MIN_SATURATION = 0.16f
private const val MIN_VALUE = 0.12f
private const val BRIGHT_WASH_VALUE = 0.96f
private const val BRIGHT_WASH_MAX_SATURATION = 0.45f

expect suspend fun decodeCoverPixelsForPalette(
    imageBytes: ByteArray,
    maxDim: Int = 48,
): IntArray?

object ArtworkColorExtractor {
    fun extractSeedColor(pixels: IntArray): Int? = extractSeedColorInternal(pixels)

    fun deriveArtworkTint(seedArgb: Int, darkTheme: Boolean): Color =
        deriveArtworkTintInternal(seedArgb, darkTheme)

    suspend fun decodeCoverPixelsForPalette(
        imageBytes: ByteArray,
        maxDim: Int = 48,
    ): IntArray? = com.kaori.shared.theme.decodeCoverPixelsForPalette(imageBytes, maxDim)
}

fun extractSeedColor(pixels: IntArray): Int? = ArtworkColorExtractor.extractSeedColor(pixels)

fun deriveArtworkTint(seedArgb: Int, darkTheme: Boolean): Color =
    ArtworkColorExtractor.deriveArtworkTint(seedArgb, darkTheme)

private data class Hsv(
    val hue: Float,
    val saturation: Float,
    val value: Float,
)

private fun extractSeedColorInternal(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    val weights = DoubleArray(HUE_BUCKET_COUNT)
    val weightedR = DoubleArray(HUE_BUCKET_COUNT)
    val weightedG = DoubleArray(HUE_BUCKET_COUNT)
    val weightedB = DoubleArray(HUE_BUCKET_COUNT)

    for (pixel in pixels) {
        val alpha = (pixel ushr 24) and 0xFF
        if (alpha < 128) continue
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        val hsv = rgbToHsv(r, g, b)
        if (hsv.saturation < MIN_SATURATION) continue
        if (hsv.value < MIN_VALUE) continue
        if (hsv.value > BRIGHT_WASH_VALUE && hsv.saturation < BRIGHT_WASH_MAX_SATURATION) continue

        val bucket = ((hsv.hue / 360f) * HUE_BUCKET_COUNT.toFloat())
            .toInt()
            .coerceIn(0, HUE_BUCKET_COUNT - 1)
        val weight = hsv.saturation.toDouble()
        weights[bucket] += weight
        weightedR[bucket] += r * weight
        weightedG[bucket] += g * weight
        weightedB[bucket] += b * weight
    }

    var bestBucket = -1
    var bestWeight = 0.0
    for (index in weights.indices) {
        if (weights[index] > bestWeight) {
            bestWeight = weights[index]
            bestBucket = index
        }
    }
    if (bestBucket < 0 || bestWeight <= 0.0) return null

    val r = (weightedR[bestBucket] / bestWeight).roundToInt().coerceIn(0, 255)
    val g = (weightedG[bestBucket] / bestWeight).roundToInt().coerceIn(0, 255)
    val b = (weightedB[bestBucket] / bestWeight).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun deriveArtworkTintInternal(seedArgb: Int, darkTheme: Boolean): Color {
    val r = (seedArgb ushr 16) and 0xFF
    val g = (seedArgb ushr 8) and 0xFF
    val b = seedArgb and 0xFF
    val hsv = rgbToHsv(r, g, b)
    val targetSaturation = when {
        hsv.saturation <= 0.02f -> 0f
        darkTheme -> (hsv.saturation * 0.55f).coerceIn(0.14f, 0.34f)
        else -> (hsv.saturation * 0.50f).coerceIn(0.10f, 0.30f)
    }
    val targetValue = if (darkTheme) 0.24f else 0.94f
    val (tr, tg, tb) = hsvToRgb(hsv.hue, targetSaturation, targetValue)
    return Color(
        red = tr / 255f,
        green = tg / 255f,
        blue = tb / 255f,
        alpha = 1f,
    )
}

private fun rgbToHsv(r: Int, g: Int, b: Int): Hsv {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val max = maxOf(rf, gf, bf)
    val min = minOf(rf, gf, bf)
    val delta = max - min

    var hue = 0f
    if (delta > 1e-6f) {
        hue = when (max) {
            rf -> 60f * (((gf - bf) / delta) % 6f)
            gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }
        if (hue < 0f) hue += 360f
    }
    val saturation = if (max <= 1e-6f) 0f else delta / max
    return Hsv(hue = hue, saturation = saturation, value = max)
}

private fun hsvToRgb(hue: Float, saturation: Float, value: Float): Triple<Int, Int, Int> {
    val h = ((hue % 360f) + 360f) % 360f
    val c = value * saturation
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = value - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun channel(component: Float): Int =
        ((component + m) * 255f).roundToInt().coerceIn(0, 255)
    return Triple(channel(r1), channel(g1), channel(b1))
}
