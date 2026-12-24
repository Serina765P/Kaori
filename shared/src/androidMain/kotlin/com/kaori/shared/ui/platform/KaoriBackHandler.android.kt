package com.kaori.shared.ui.platform

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException

@Composable
actual fun KaoriBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun KaoriPredictiveBackHandler(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onProgressWithEdge: ((progress: Float, swipeEdge: Int, touchDeltaY: Float) -> Unit)?,
) {
    PredictiveBackHandler(enabled = enabled) { progress ->
        var initialTouchY: Float? = null
        try {
            progress.collect { backEvent ->
                val clamped = backEvent.progress.coerceIn(0f, 1f)
                val startY = initialTouchY ?: backEvent.touchY.also { initialTouchY = it }
                val touchDeltaY = backEvent.touchY - startY
                if (onProgressWithEdge != null) {
                    onProgressWithEdge(clamped, backEvent.swipeEdge, touchDeltaY)
                } else {
                    onProgress(clamped)
                }
            }
            onBack()
        } catch (_: CancellationException) {
            onCancel()
        }
    }
}
