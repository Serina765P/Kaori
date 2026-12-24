package com.kaori.shared.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.kaori.shared.resources.Res
import com.kaori.shared.resources.google_sans_flex
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getFontResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontVariation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KaoriTypographyFontTest {

    @Test
    fun googleSansFlexResourceLoadsAndSupportsVariableWeightsOnSkia() = runTest {
        val env = getSystemResourceEnvironment()
        val bytes = getFontResourceBytes(env, Res.font.google_sans_flex)
        assertTrue(bytes.size > 1_000_000, "Expected full Google Sans Flex TTF, got ${bytes.size} bytes")

        val baseTypeface = FontMgr.default.makeFromData(Data.makeFromBytes(bytes))
        assertNotNull(baseTypeface, "Skia failed to parse google_sans_flex.ttf")
        assertTrue(
            baseTypeface.familyName.contains("Google Sans Flex", ignoreCase = true),
            "Unexpected familyName: ${baseTypeface.familyName}",
        )
        assertTrue(
            baseTypeface.variationAxes?.any { it.tag == "wght" } == true,
            "Expected wght variation axis in google_sans_flex.ttf",
        )

        for (weight in listOf(400f, 500f, 600f, 700f, 800f)) {
            val cloned = baseTypeface.makeClone(FontVariation("wght", weight))
            assertNotNull(cloned, "Skia failed to clone google_sans_flex.ttf with wght=$weight")
            val wght = cloned.variations?.firstOrNull { it.tag == "wght" }
            assertNotNull(wght, "Missing wght variation on cloned typeface for $weight")
            assertEquals(weight, wght.value)
        }
    }

    @Test
    fun typographyHierarchySetsExpressiveWeightsAndTabularNumerals() {
        val typography = buildKaoriTypography(FontFamily.SansSerif)

        assertEquals(FontWeight.ExtraBold, typography.displayLarge.fontWeight)
        assertEquals(FontWeight.ExtraBold, typography.displayMedium.fontWeight)
        assertEquals(FontWeight.ExtraBold, typography.headlineLarge.fontWeight)
        assertEquals(FontWeight.Bold, typography.headlineMedium.fontWeight)
        assertEquals(FontWeight.Bold, typography.headlineSmall.fontWeight)
        assertEquals(FontWeight.SemiBold, typography.titleLarge.fontWeight)
        assertEquals(FontWeight.SemiBold, typography.titleMedium.fontWeight)
        assertEquals(FontWeight.SemiBold, typography.titleSmall.fontWeight)
        assertEquals(FontWeight.Normal, typography.bodyLarge.fontWeight)
        assertEquals(FontWeight.Normal, typography.bodyMedium.fontWeight)
        assertEquals(FontWeight.Normal, typography.bodySmall.fontWeight)
        assertEquals(FontWeight.SemiBold, typography.labelLarge.fontWeight)
        assertEquals(FontWeight.Medium, typography.labelMedium.fontWeight)
        assertEquals("tnum", typography.labelMedium.fontFeatureSettings)
        assertEquals(FontWeight.Medium, typography.labelSmall.fontWeight)
        assertEquals("tnum", typography.labelSmall.fontFeatureSettings)
    }
}
