package com.kaori.shared.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kaori.shared.resources.Res
import com.kaori.shared.resources.google_sans_flex
import org.jetbrains.compose.resources.Font

private val BaseTypography = Typography()

@OptIn(ExperimentalTextApi::class)
@Composable
fun rememberKaoriFontFamily(): FontFamily = FontFamily(
    Font(
        resource = Res.font.google_sans_flex,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resource = Res.font.google_sans_flex,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resource = Res.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resource = Res.font.google_sans_flex,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        resource = Res.font.google_sans_flex,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
)

@Composable
fun rememberKaoriTypography(): Typography {
    val fontFamily = rememberKaoriFontFamily()
    return remember(fontFamily) {
        buildKaoriTypography(fontFamily)
    }
}

internal fun buildKaoriTypography(fontFamily: FontFamily): Typography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
    ),
    displayMedium = BaseTypography.displayMedium.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
    ),
    displaySmall = BaseTypography.displaySmall.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.25).sp,
    ),
    headlineLarge = BaseTypography.headlineLarge.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = BaseTypography.headlineMedium.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp,
    ),
    headlineSmall = BaseTypography.headlineSmall.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.15).sp,
    ),
    titleLarge = BaseTypography.titleLarge.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = BaseTypography.titleMedium.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = BaseTypography.titleSmall.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = BaseTypography.bodyLarge.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = BaseTypography.bodyMedium.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = BaseTypography.bodySmall.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = BaseTypography.labelLarge.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = BaseTypography.labelMedium.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = BaseTypography.labelSmall.copy(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)
