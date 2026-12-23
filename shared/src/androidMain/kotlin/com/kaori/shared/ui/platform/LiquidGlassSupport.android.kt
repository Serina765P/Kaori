package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import com.kyant.backdrop.isRuntimeShaderSupported

@Composable
actual fun isLiquidGlassSupported(): Boolean =
    isRuntimeShaderSupported() && LocalView.current.isHardwareAccelerated
