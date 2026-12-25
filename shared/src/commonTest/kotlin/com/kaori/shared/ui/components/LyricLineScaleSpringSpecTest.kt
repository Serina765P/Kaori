package com.kaori.shared.ui.components

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class LyricLineScaleSpringSpecTest {
    @Test
    fun endFrameGapToTargetStaysBelowThreshold() {
        val animation = TargetBasedAnimation(
            animationSpec = LyricLineScaleSpringSpec,
            typeConverter = Float.VectorConverter,
            initialValue = 0.95f,
            targetValue = 1f,
        )
        val nearEnd = animation.getValueFromNanos(animation.durationNanos - 1L)
        assertTrue(abs(1f - nearEnd) < 0.001f)
    }

    @Test
    fun activationIsMonotonicWithoutOvershoot() {
        val animation = TargetBasedAnimation(
            animationSpec = LyricLineScaleSpringSpec,
            typeConverter = Float.VectorConverter,
            initialValue = 0.95f,
            targetValue = 1f,
        )
        val durationNanos = animation.durationNanos
        val sampleCount = 1_000
        var previous = 0.95f
        for (index in 0..sampleCount) {
            val value = animation.getValueFromNanos(durationNanos * index / sampleCount)
            assertTrue(value >= previous)
            assertTrue(value <= 1f)
            previous = value
        }
    }
}
