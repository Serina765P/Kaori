package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun KaoriBackHandler(enabled: Boolean, onBack: () -> Unit)

@Composable
expect fun KaoriPredictiveBackHandler(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onProgressWithEdge: ((progress: Float, swipeEdge: Int, touchDeltaY: Float) -> Unit)? = null,
)
