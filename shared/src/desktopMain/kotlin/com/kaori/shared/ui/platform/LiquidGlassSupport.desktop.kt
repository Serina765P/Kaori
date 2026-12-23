package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable
import com.kyant.backdrop.isRuntimeShaderSupported

@Composable
actual fun isLiquidGlassSupported(): Boolean = isRuntimeShaderSupported()
