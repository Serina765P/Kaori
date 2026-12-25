package com.kaori.shared.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class NowPlayingPull(private val scope: CoroutineScope) {
    var offsetPx by mutableFloatStateOf(0f)
        private set

    private var settling: Job? = null
    private var closing = false

    fun dragBy(deltaPx: Float, viewportHeightPx: Float): Float {
        if (closing || deltaPx == 0f) return 0f
        val oldOffset = offsetPx
        val newOffset = (oldOffset + deltaPx).coerceIn(0f, viewportHeightPx)
        if (newOffset == oldOffset) return 0f
        settling?.cancel()
        offsetPx = newOffset
        return newOffset - oldOffset
    }

    fun release(
        velocityPx: Float,
        viewportHeightPx: Float,
        density: Float,
        onDismiss: () -> Unit,
    ): Boolean {
        if (closing || offsetPx <= 0f) return false
        val start = offsetPx
        val dismiss = shouldDismissNowPlaying(start, velocityPx, viewportHeightPx, density)
        closing = dismiss
        settling?.cancel()
        settling = scope.launch {
            animate(
                initialValue = start,
                targetValue = if (dismiss) viewportHeightPx else 0f,
                initialVelocity = velocityPx,
                animationSpec = if (dismiss) NativePageBackFloatSpec else NativePageCancelFloatSpec,
            ) { value, _ -> offsetPx = value }
        }
        if (dismiss) onDismiss()
        return true
    }

    fun reset() {
        settling?.cancel()
        settling = null
        closing = false
        offsetPx = 0f
    }
}

internal fun shouldDismissNowPlaying(
    offsetPx: Float,
    velocityPx: Float,
    viewportHeightPx: Float,
    density: Float,
): Boolean {
    val distanceThreshold = minOf(144f * density, 0.24f * viewportHeightPx)
    return offsetPx >= distanceThreshold ||
        (offsetPx >= 22f * density && velocityPx >= 950f * density)
}
