package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable

/**
 * 同步 Compose Dialog 宿主窗口的背景遮罩透明度。
 * Android 端直接更新 DialogWindow 的 dimAmount；Desktop 端为空实现（由 Compose 层自行绘制遮罩）。
 */
@Composable
expect fun ConfigureAppDialogWindow(scrimAlpha: Float)
