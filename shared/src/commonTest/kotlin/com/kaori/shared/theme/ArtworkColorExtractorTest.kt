package com.kaori.shared.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtworkColorExtractorTest {
    @Test
    fun pureGrayscaleAndNearWhitePixelsReturnNull() {
        val grayscale = intArrayOf(
            0xFF000000.toInt(),
            0xFF202020.toInt(),
            0xFF808080.toInt(),
            0xFFD0D0D0.toInt(),
            0xFFFFFFFF.toInt(),
        )
        assertNull(ArtworkColorExtractor.extractSeedColor(grayscale))
        assertNull(extractSeedColor(grayscale))
        assertNull(ArtworkColorExtractor.extractSeedColor(IntArray(0)))

        val darkAndWashedOut = intArrayOf(
            0xFF050505.toInt(),
            0xFF101010.toInt(),
            0xFFFFFDF5.toInt(),
            0xFFF8F8F8.toInt(),
        )
        assertNull(extractSeedColor(darkAndWashedOut))
    }

    @Test
    fun warmHighSaturationCoverExtractsWarmSeedAndPastelTints() {
        val pixels = IntArray(100) { index ->
            when (index % 10) {
                0 -> 0xFF424242.toInt()
                1 -> 0xFFFFFFFF.toInt()
                else -> 0xFFE53935.toInt()
            }
        }

        val seed = assertNotNull(ArtworkColorExtractor.extractSeedColor(pixels))
        val r = red(seed)
        val g = green(seed)
        val b = blue(seed)
        assertEquals(0xFF, alpha(seed))
        assertTrue(r > g && r > b)
        assertEquals(seed, extractSeedColor(pixels))

        val lightTint = deriveArtworkTint(seed, darkTheme = false)
        val darkTint = ArtworkColorExtractor.deriveArtworkTint(seed, darkTheme = true)
        assertTrue(lightTint.red > lightTint.green && lightTint.red > lightTint.blue)
        assertTrue(darkTint.red > darkTint.green && darkTint.red > darkTint.blue)
        assertTrue(luminance(darkTint) < luminance(lightTint))
        assertTrue(saturation(lightTint) < 0.4f)
        assertTrue(saturation(darkTint) < 0.4f)
        assertEquals(1f, lightTint.alpha)
    }

    @Test
    fun coolHighSaturationCoverExtractsCoolSeedAndTint() {
        val pixels = IntArray(64) { 0xFF1E88E5.toInt() }

        val seed = assertNotNull(extractSeedColor(pixels))
        val r = red(seed)
        val g = green(seed)
        val b = blue(seed)
        assertTrue(b > r && b > g)

        val tint = deriveArtworkTint(seed, darkTheme = true)
        assertTrue(tint.blue > tint.red)
        assertTrue(saturation(tint) < 0.4f)
        assertTrue(luminance(tint) < 0.35f)
    }

    @Test
    fun dominantColorWinsBySaturationTimesProportion() {
        val pixels = IntArray(100) { index ->
            if (index < 75) 0xFF1E88E5.toInt() else 0xFFFB8C00.toInt()
        }

        val seed = assertNotNull(extractSeedColor(pixels))
        assertTrue(blue(seed) > red(seed))
    }

    private fun alpha(argb: Int): Int = (argb ushr 24) and 0xFF
    private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
    private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
    private fun blue(argb: Int): Int = argb and 0xFF

    private fun luminance(color: Color): Float =
        0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue

    private fun saturation(color: Color): Float {
        val max = maxOf(color.red, color.green, color.blue)
        val min = minOf(color.red, color.green, color.blue)
        return if (max <= 0f) 0f else (max - min) / max
    }
}
