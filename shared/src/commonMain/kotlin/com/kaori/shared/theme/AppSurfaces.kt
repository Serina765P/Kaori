package com.kaori.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * 四层表面深度 + 模态/浮层语义 token：
 * - page：页面底色；
 * - card：卡片与列表项；
 * - inset：卡片内嵌控件（搜索框、分段选择器等）；
 * - insetActive：内嵌控件的展开/激活态；
 * - modal：对话框、弹出面板与不透明降级表面。
 *
 * UI 只使用这些语义名，不直接依赖 surfaceContainer* 档位；不使用 tonalElevation。
 */
object AppSurfaces {
    fun pageContainerColor(scheme: ColorScheme): Color =
        if (scheme.usesPureBlackSurfaces()) scheme.surface else scheme.surfaceContainer

    fun cardContainerColor(scheme: ColorScheme): Color =
        if (scheme.usesPureBlackSurfaces()) scheme.surfaceContainerHigh else scheme.surfaceBright

    fun modalContainerColor(scheme: ColorScheme): Color = scheme.surfaceContainerHighest

    fun floatingPanelContainerColor(scheme: ColorScheme): Color =
        if (scheme.usesDarkSurfaces()) modalContainerColor(scheme) else cardContainerColor(scheme)

    fun insetContainerColor(scheme: ColorScheme): Color = when {
        scheme.usesPureBlackSurfaces() -> scheme.surfaceContainer
        scheme.usesDarkSurfaces() -> scheme.surfaceContainerHigh
        else -> lerp(scheme.surfaceContainerLow, scheme.surfaceContainer, 0.5f)
    }

    fun insetActiveContainerColor(scheme: ColorScheme): Color =
        if (scheme.usesPureBlackSurfaces()) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest

    val pageContainerColor: Color
        @Composable get() = pageContainerColor(MaterialTheme.colorScheme)

    val cardContainerColor: Color
        @Composable get() = cardContainerColor(MaterialTheme.colorScheme)

    val modalContainerColor: Color
        @Composable get() = modalContainerColor(MaterialTheme.colorScheme)

    val floatingPanelContainerColor: Color
        @Composable get() = floatingPanelContainerColor(MaterialTheme.colorScheme)

    val insetContainerColor: Color
        @Composable get() = insetContainerColor(MaterialTheme.colorScheme)

    val insetActiveContainerColor: Color
        @Composable get() = insetActiveContainerColor(MaterialTheme.colorScheme)

    fun surfaceBorderColor(scheme: ColorScheme): Color = when {
        scheme.usesPureBlackSurfaces() -> scheme.outlineVariant.copy(alpha = 0.50f)
        scheme.usesDarkSurfaces() -> scheme.outlineVariant.copy(alpha = 0.30f)
        else -> Color.Transparent
    }

    val surfaceBorderColor: Color
        @Composable get() = surfaceBorderColor(MaterialTheme.colorScheme)
}

fun ColorScheme.usesPureBlackSurfaces(): Boolean =
    surface == Color.Black && background == Color.Black

/**
 * 从最终 ColorScheme 的亮度关系推导深浅，而不是调用 isSystemInDarkTheme()：
 * 应用内主题模式可覆盖系统深浅，且动态取色同样会改变最终色值。
 */
fun ColorScheme.usesDarkSurfaces(): Boolean =
    surfaceContainerHighest.luminance() > surface.luminance()
