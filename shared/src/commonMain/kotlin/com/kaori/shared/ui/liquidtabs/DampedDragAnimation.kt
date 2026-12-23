// Ported from Kyant0/AndroidLiquidGlass (Apache-2.0) and BiliTools (GPL-3.0); see README.md credits.
// 改动：SystemClock.uptimeMillis 替换为 KMP 兼容的 TimeSource.Monotonic。
package com.kaori.shared.ui.liquidtabs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val monotonicStart = TimeSource.Monotonic.markNow()

private fun defaultUptimeMillis(): Long = monotonicStart.elapsedNow().inWholeMilliseconds

internal class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    private val uptimeMillis: () -> Long = ::defaultUptimeMillis,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private var releaseJob: Job? = null
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    var targetValue: Float = initialValue
        private set
    var isPressed: Boolean = false
        private set
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    fun pressAt(value: Float) {
        isPressed = true
        press()
        animatePosition(value)
    }

    fun dragBy(delta: Float) {
        val target = (targetValue + delta).coerceIn(valueRange)
        animatePosition(target, trackVelocity = true)
    }

    fun finishGesture(value: Float) {
        isPressed = false
        settleTo(value)
    }

    fun animateToValue(value: Float) {
        if (isPressed || value.coerceIn(valueRange) == targetValue) return
        press()
        settleTo(value)
    }

    private fun press() {
        releaseJob?.cancel()
        velocityTracker.resetTracking()
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec)
        }
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec)
        }
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec)
        }
    }

    private fun settleTo(value: Float) {
        val target = value.coerceIn(valueRange)
        if (target != targetValue) {
            animatePosition(target)
        }
        animationScope.launch {
            velocityAnimation.animateTo(0f, velocityAnimationSpec)
        }
        releaseJob?.cancel()
        releaseJob = animationScope.launch {
            withFrameNanos { }
            val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
            snapshotFlow { abs(valueAnimation.value - target) < threshold }.first { it }
            animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec)
            }
            animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec)
            }
            animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec)
            }
        }
    }

    private fun animatePosition(
        value: Float,
        trackVelocity: Boolean = false,
    ) {
        targetValue = value.coerceIn(valueRange)
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            valueAnimation.animateTo(targetValue, valueAnimationSpec) {
                if (trackVelocity && isPressed) updateVelocity()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            uptimeMillis(),
            Offset(value, 0f),
        )
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
        val targetVelocity = velocityTracker.calculateVelocity().x / span
        animationScope.launch {
            velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec)
        }
    }
}
