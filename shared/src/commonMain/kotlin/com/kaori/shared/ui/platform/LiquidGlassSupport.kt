package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable

/**
 * 液态玻璃的折射依赖运行时着色器（Android 13+ RuntimeShader + 硬件加速，或 Desktop Skia RuntimeShader）。
 * 底栏、面板与设置页共用此判断；能力不足时只切换渲染方式，不改写用户偏好。
 */
@Composable
expect fun isLiquidGlassSupported(): Boolean
