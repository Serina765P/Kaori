package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable

@Composable
actual fun KaoriBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
actual fun KaoriPredictiveBackHandler(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onProgressWithEdge: ((progress: Float, swipeEdge: Int, touchDeltaY: Float) -> Unit)?,
) = Unit
