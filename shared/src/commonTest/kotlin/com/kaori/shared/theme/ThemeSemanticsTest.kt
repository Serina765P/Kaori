package com.kaori.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.kaori.shared.theme.generated.KaoriPaletteId
import com.kaori.shared.theme.generated.KaoriPalettes
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeSemanticsTest {
    private val expectedOrder = listOf(
        KaoriPaletteId.Periwinkle,
        KaoriPaletteId.Iris,
        KaoriPaletteId.Sky,
        KaoriPaletteId.Lagoon,
        KaoriPaletteId.Seafoam,
        KaoriPaletteId.Mint,
        KaoriPaletteId.Matcha,
        KaoriPaletteId.Sand,
        KaoriPaletteId.Apricot,
        KaoriPaletteId.Coral,
        KaoriPaletteId.Sakura,
        KaoriPaletteId.Orchid,
        KaoriPaletteId.Lilac,
    )

    @Test
    fun paletteCatalogFollowsSpecifiedOrderAndHues() {
        assertEquals(expectedOrder, KaoriPalettes.all.map { it.id })
        assertEquals(
            listOf(269, 252, 228, 202, 178, 152, 125, 90, 62, 32, 5, 332, 302),
            KaoriPalettes.all.map { it.hue },
        )
        assertEquals(KaoriPaletteId.Periwinkle, KaoriPalettes.default.id)
        assertEquals(KaoriPalettes.default, KaoriPalettes.byId(KaoriPaletteId.Periwinkle))
    }

    @Test
    fun defaultSkinUsesSpecifiedDeepNavyAsLightPrimary() {
        val periwinkle = KaoriPalettes.default
        val expected = Color(0xFF274079)
        assertEquals(expected, periwinkle.brandColor)
        assertEquals(expected, periwinkle.light.primary)
        assertEquals(Color.White, periwinkle.light.onPrimary)
        assertEquals(expected, periwinkle.light.surfaceTint)
    }

    @Test
    fun specifiedSkinColorsAreUsedAsFixedFillColors() {
        val cases = mapOf(
            KaoriPaletteId.Iris to 0xFF7278A8,
            KaoriPaletteId.Sky to 0xFF788BC5,
            KaoriPaletteId.Lagoon to 0xFF6BB6B0,
            KaoriPaletteId.Coral to 0xFFF19591,
            KaoriPaletteId.Sakura to 0xFFF1BECB,
        )
        cases.forEach { (id, value) ->
            val palette = KaoriPalettes.byId(id)
            assertEquals(Color(value), palette.light.primaryFixedDim, "$id light fixed fill")
            assertEquals(Color(value), palette.dark.primaryFixedDim, "$id dark fixed fill")
        }
    }

    @Test
    fun fixedRolesStayIdenticalAcrossLightAndDark() {
        KaoriPalettes.all.forEach { palette ->
            listOf(
                palette.light.primaryFixed to palette.dark.primaryFixed,
                palette.light.primaryFixedDim to palette.dark.primaryFixedDim,
                palette.light.onPrimaryFixed to palette.dark.onPrimaryFixed,
                palette.light.onPrimaryFixedVariant to palette.dark.onPrimaryFixedVariant,
                palette.light.secondaryFixed to palette.dark.secondaryFixed,
                palette.light.secondaryFixedDim to palette.dark.secondaryFixedDim,
                palette.light.onSecondaryFixed to palette.dark.onSecondaryFixed,
                palette.light.onSecondaryFixedVariant to palette.dark.onSecondaryFixedVariant,
                palette.light.tertiaryFixed to palette.dark.tertiaryFixed,
                palette.light.tertiaryFixedDim to palette.dark.tertiaryFixedDim,
                palette.light.onTertiaryFixed to palette.dark.onTertiaryFixed,
                palette.light.onTertiaryFixedVariant to palette.dark.onTertiaryFixedVariant,
            ).forEachIndexed { index, (light, dark) ->
                assertEquals(light, dark, "${palette.id} fixed role #$index")
            }
        }
    }

    @Test
    fun amoledOverlayMatchesRequiredPureBlackHierarchy() {
        KaoriPalettes.all.forEach { palette ->
            val amoled = palette.amoled
            assertEquals(Color.Black, amoled.background)
            assertEquals(Color.Black, amoled.surface)
            assertEquals(Color(0xFF171717), amoled.surfaceContainerHigh)
            assertEquals(Color(0xFF101010), amoled.surfaceContainer)
            assertEquals(Color(0xFF1F1F1F), amoled.surfaceContainerHighest)
            assertTrue(amoled.usesDarkSurfaces())
            assertTrue(amoled.usesPureBlackSurfaces())
            assertFalse(palette.light.usesDarkSurfaces())
            assertFalse(palette.light.usesPureBlackSurfaces())
            assertTrue(palette.dark.usesDarkSurfaces())
            assertFalse(palette.dark.usesPureBlackSurfaces())
            assertEquals(palette.dark.primaryFixedDim, amoled.primaryFixedDim)
            assertEquals(palette.dark.onSurface, amoled.onSurface)
        }
    }

    @Test
    fun semanticSurfaceLayersFollowFourLevelHierarchy() {
        val light = KaoriPalettes.default.light
        val dark = KaoriPalettes.default.dark
        val amoled = KaoriPalettes.default.amoled

        assertEquals(light.surfaceContainer, AppSurfaces.pageContainerColor(light))
        assertEquals(light.surfaceBright, AppSurfaces.cardContainerColor(light))
        assertEquals(lerp(light.surfaceContainerLow, light.surfaceContainer, 0.5f), AppSurfaces.insetContainerColor(light))
        assertEquals(light.surfaceContainerHighest, AppSurfaces.insetActiveContainerColor(light))
        assertEquals(light.surfaceContainerHighest, AppSurfaces.modalContainerColor(light))

        assertEquals(dark.surfaceContainer, AppSurfaces.pageContainerColor(dark))
        assertEquals(dark.surfaceBright, AppSurfaces.cardContainerColor(dark))
        assertEquals(dark.surfaceContainerHigh, AppSurfaces.insetContainerColor(dark))
        assertEquals(dark.surfaceContainerHighest, AppSurfaces.modalContainerColor(dark))

        assertEquals(Color.Black, AppSurfaces.pageContainerColor(amoled))
        assertEquals(Color(0xFF171717), AppSurfaces.cardContainerColor(amoled))
        assertEquals(Color(0xFF101010), AppSurfaces.insetContainerColor(amoled))
        assertEquals(Color(0xFF171717), AppSurfaces.insetActiveContainerColor(amoled))
        assertEquals(Color(0xFF1F1F1F), AppSurfaces.modalContainerColor(amoled))
    }

    @Test
    fun accentsSeparateFixedFillFromModeDependentColor() {
        val light = KaoriPalettes.default.light
        val dark = KaoriPalettes.default.dark
        val amoled = KaoriPalettes.default.amoled

        assertEquals(light.primaryFixedDim, AppAccents.filledButtonColors(light).containerColor)
        assertEquals(light.onPrimaryFixed, AppAccents.filledButtonColors(light).contentColor)

        val lightSwitch = AppAccents.switchColors(light)
        assertEquals(light.primary, lightSwitch.checkedTrackColor)
        assertEquals(light.onPrimary, lightSwitch.checkedThumbColor)

        val darkSwitch = AppAccents.switchColors(dark)
        assertEquals(dark.primaryFixedDim, darkSwitch.checkedTrackColor)
        assertEquals(dark.onPrimaryFixed, darkSwitch.checkedThumbColor)

        val amoledSwitch = AppAccents.switchColors(amoled)
        assertEquals(amoled.primaryFixedDim, amoledSwitch.checkedTrackColor)
        assertEquals(amoled.outline, amoledSwitch.uncheckedBorderColor)
        assertEquals(amoled.surfaceContainerHighest, amoledSwitch.uncheckedTrackColor)

        val lightCheckbox = AppAccents.checkboxColors(light)
        assertEquals(light.primary, lightCheckbox.checkedBoxColor)
        assertEquals(light.onPrimary, lightCheckbox.checkedCheckmarkColor)

        val darkCheckbox = AppAccents.checkboxColors(dark)
        assertEquals(dark.primaryFixedDim, darkCheckbox.checkedBoxColor)
        assertEquals(dark.onPrimaryFixed, darkCheckbox.checkedCheckmarkColor)

        listOf(light, dark, amoled).forEach { scheme ->
            val slider = AppAccents.sliderColors(scheme)
            assertEquals(scheme.primaryFixedDim, slider.activeTrackColor)
            assertEquals(scheme.onPrimaryFixed, slider.activeTickColor)
            val expectedFabContainer = if (scheme.usesDarkSurfaces()) scheme.primaryFixedDim else scheme.secondaryContainer
            assertEquals(expectedFabContainer, AppAccents.fabColors(scheme).containerColor)
        }
        assertEquals(light.secondaryContainer, AppAccents.fabColors(light).containerColor)
        assertEquals(light.onSecondaryContainer, AppAccents.fabColors(light).contentColor)
        assertEquals(dark.primaryFixedDim, AppAccents.fabColors(dark).containerColor)
        assertEquals(dark.onPrimaryFixed, AppAccents.fabColors(dark).contentColor)
    }

    @Test
    fun paletteContrastPassesAccessibilityRegressionRules() {
        val rules = listOf(
            ContrastRule("primary", "onPrimary", 4.5),
            ContrastRule("primaryContainer", "onPrimaryContainer", 4.5),
            ContrastRule("secondary", "onSecondary", 4.5),
            ContrastRule("secondaryContainer", "onSecondaryContainer", 4.5),
            ContrastRule("tertiary", "onTertiary", 4.5),
            ContrastRule("tertiaryContainer", "onTertiaryContainer", 4.5),
            ContrastRule("error", "onError", 4.5),
            ContrastRule("errorContainer", "onErrorContainer", 4.5),
            ContrastRule("surface", "onSurface", 4.5),
            ContrastRule("surfaceBright", "onSurface", 4.5),
            ContrastRule("surfaceContainer", "onSurface", 4.5),
            ContrastRule("surfaceContainerHigh", "onSurface", 4.5),
            ContrastRule("surfaceContainerHighest", "onSurface", 4.5),
            ContrastRule("surfaceContainer", "onSurfaceVariant", 4.5),
            ContrastRule("surfaceContainerHigh", "onSurfaceVariant", 4.5),
            ContrastRule("surfaceBright", "onSurfaceVariant", 4.5),
            ContrastRule("surfaceBright", "outline", 3.0),
            ContrastRule("surfaceContainerHigh", "outline", 3.0),
            ContrastRule("primaryFixed", "onPrimaryFixed", 4.5),
            ContrastRule("primaryFixedDim", "onPrimaryFixed", 4.5),
        )
        KaoriPalettes.all.forEach { palette ->
            listOf("light" to palette.light, "dark" to palette.dark, "amoled" to palette.amoled).forEach { (mode, scheme) ->
                rules.forEach { rule ->
                    val ratio = contrastRatio(scheme.color(rule.foreground), scheme.color(rule.background))
                    assertTrue(
                        ratio + 1e-6 >= rule.minimum,
                        "${palette.id}.$mode ${rule.background}/${rule.foreground} = $ratio < ${rule.minimum}",
                    )
                }
            }
        }
    }

    private data class ContrastRule(val background: String, val foreground: String, val minimum: Double)

    private fun ColorScheme.color(name: String): Color = when (name) {
        "primary" -> primary
        "onPrimary" -> onPrimary
        "primaryContainer" -> primaryContainer
        "onPrimaryContainer" -> onPrimaryContainer
        "secondary" -> secondary
        "onSecondary" -> onSecondary
        "secondaryContainer" -> secondaryContainer
        "onSecondaryContainer" -> onSecondaryContainer
        "tertiary" -> tertiary
        "onTertiary" -> onTertiary
        "tertiaryContainer" -> tertiaryContainer
        "onTertiaryContainer" -> onTertiaryContainer
        "error" -> error
        "onError" -> onError
        "errorContainer" -> errorContainer
        "onErrorContainer" -> onErrorContainer
        "surface" -> surface
        "onSurface" -> onSurface
        "surfaceBright" -> surfaceBright
        "surfaceContainer" -> surfaceContainer
        "surfaceContainerHigh" -> surfaceContainerHigh
        "surfaceContainerHighest" -> surfaceContainerHighest
        "onSurfaceVariant" -> onSurfaceVariant
        "outline" -> outline
        "primaryFixed" -> primaryFixed
        "primaryFixedDim" -> primaryFixedDim
        "onPrimaryFixed" -> onPrimaryFixed
        else -> error("Unknown role $name")
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }
}
