package com.kaori.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import com.kaori.shared.theme.generated.KaoriPalette
import com.kaori.shared.theme.generated.KaoriPaletteId

enum class ThemeMode(val label: String) {
    Light("浅色"),
    Dark("深色"),
    System("跟随系统"),
}

const val DEFAULT_GLASS_BOTTOM_BAR_WIDTH_FRACTION: Float = 0.8f
const val MIN_GLASS_BOTTOM_BAR_WIDTH_FRACTION: Float = 0.6f
const val MAX_GLASS_BOTTOM_BAR_WIDTH_FRACTION: Float = 1f

fun resolvedGlassBottomBarWidthFraction(value: Float): Float =
    if (value.isFinite()) {
        value.coerceIn(MIN_GLASS_BOTTOM_BAR_WIDTH_FRACTION, MAX_GLASS_BOTTOM_BAR_WIDTH_FRACTION)
    } else {
        DEFAULT_GLASS_BOTTOM_BAR_WIDTH_FRACTION
    }

data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val paletteId: KaoriPaletteId = KaoriPaletteId.Periwinkle,
    val dynamicColorEnabled: Boolean = false,
    val amoledPureBlack: Boolean = false,
    val glassBottomBarEnabled: Boolean = true,
    val glassPanelsEnabled: Boolean = true,
    val glassBottomBarWidthFraction: Float = DEFAULT_GLASS_BOTTOM_BAR_WIDTH_FRACTION,
) {
    val effectiveGlassBottomBarWidthFraction: Float
        get() = resolvedGlassBottomBarWidthFraction(glassBottomBarWidthFraction)
}

data class ResolvedThemeInfo(
    val scheme: ColorScheme,
    val darkTheme: Boolean,
    val usingDynamicColor: Boolean,
    val palette: KaoriPalette,
    val appearance: AppearanceSettings,
) {
    val amoledApplied: Boolean
        get() = darkTheme && appearance.amoledPureBlack
}

val LocalKaoriResolvedTheme = staticCompositionLocalOf<ResolvedThemeInfo> {
    error("ResolvedThemeInfo is only available inside NaviGlassTheme")
}
