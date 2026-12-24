package com.kaori.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.kaori.shared.theme.generated.KaoriPalettes

@Composable
expect fun dynamicColorScheme(darkTheme: Boolean): ColorScheme?

expect fun isDynamicColorAvailable(): Boolean

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NaviGlassTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val darkTheme = when (appearance.themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> systemDark
    }

    val palette = KaoriPalettes.byId(appearance.paletteId)
    val paletteScheme = remember(palette, darkTheme) {
        if (darkTheme) palette.dark else palette.light
    }
    val dynamicScheme = if (appearance.dynamicColorEnabled && isDynamicColorAvailable()) {
        dynamicColorScheme(darkTheme)
    } else {
        null
    }
    val baseScheme = dynamicScheme ?: paletteScheme
    val scheme = remember(baseScheme, darkTheme, appearance.amoledPureBlack) {
        if (darkTheme && appearance.amoledPureBlack) {
            KaoriPalettes.pureBlackOverlay(baseScheme)
        } else {
            baseScheme
        }
    }

    val info = ResolvedThemeInfo(
        scheme = scheme,
        darkTheme = darkTheme,
        usingDynamicColor = dynamicScheme != null,
        palette = palette,
        appearance = appearance,
    )

    val typography = rememberKaoriTypography()

    CompositionLocalProvider(LocalKaoriResolvedTheme provides info) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            typography = typography,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
