package com.kaori.shared.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.sign

const val NativePageEnterDurationMillis: Int = 220
const val NativePageBackDurationMillis: Int = 170
const val NativePageCancelDurationMillis: Int = 180
const val NativePageTransitionDurationMillis: Int = NativePageEnterDurationMillis

const val KaoriSwipeEdgeLeft: Int = 0
const val KaoriSwipeEdgeRight: Int = 1

val NativePageEaseOutEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val M3EmphasizedEasing: Easing = NativePageEaseOutEasing
val M3EmphasizedEnterEasing: Easing = NativePageEaseOutEasing
val M3EmphasizedExitEasing: Easing = NativePageEaseOutEasing

val NativePageEnterFloatSpec = tween<Float>(
    durationMillis = NativePageEnterDurationMillis,
    easing = NativePageEaseOutEasing,
)
val NativePageBackFloatSpec = tween<Float>(
    durationMillis = NativePageBackDurationMillis,
    easing = NativePageEaseOutEasing,
)
val NativePageCancelFloatSpec = tween<Float>(
    durationMillis = NativePageCancelDurationMillis,
    easing = NativePageEaseOutEasing,
)
val NativePageEnterOffsetSpec = tween<IntOffset>(
    durationMillis = NativePageEnterDurationMillis,
    easing = NativePageEaseOutEasing,
)
val NativePageBackOffsetSpec = tween<IntOffset>(
    durationMillis = NativePageBackDurationMillis,
    easing = NativePageEaseOutEasing,
)
val M3EmphasizedFloatSpec = NativePageBackFloatSpec
val M3EmphasizedEnterFloatSpec = NativePageEnterFloatSpec
val M3EmphasizedExitFloatSpec = NativePageBackFloatSpec
val M3EmphasizedEnterOffsetSpec = NativePageEnterOffsetSpec
val M3EmphasizedExitOffsetSpec = NativePageBackOffsetSpec

const val FadeForwardsSlideFraction: Float = 0.08f
const val FadeForwardsEnterAlphaWindow: Float = 0.75f
const val FadeForwardsScrimLightAlpha: Float = 0.10f
const val FadeForwardsScrimDarkAlpha: Float = 0.22f

/** Material 3 predictive back page transition constants. */
const val PredictiveBackMinScale: Float = 0.90f
const val PredictiveBackUnderlyingMinScale: Float = 0.96f
const val PredictiveBackDivisionFactor: Float = 20f
val PredictiveBackMargin: Dp = 8.dp
val PredictiveBackCornerRadius: Dp = 32.dp
const val PredictiveBackCommitShiftYFactor: Float = 0.10f
const val PredictiveBackScrimMaxAlpha: Float = 0.18f
const val PredictiveBackPopThreshold: Float = 0.30f

enum class SecondaryTransitionMode {
    FadeForwards,
    PredictiveBackDrag,
    PredictiveBackCommit,
}

@Immutable
data class NativeLayerTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scale: Float = 1f,
    val alpha: Float = 1f,
    val cornerRadiusPx: Float = 0f,
    val scrimAlpha: Float = 0f,
)

/**
 * Forward push / programmatic pop foreground transform (`FadeForwards`).
 * [progress]: `0f` = dismissed, `1f` = fully shown.
 */
fun computeFadeForwardsForeground(
    progress: Float,
    widthPx: Float,
): NativeLayerTransform {
    val p = progress.coerceIn(0f, 1f)
    return NativeLayerTransform(
        translationX = FadeForwardsSlideFraction * widthPx * (1f - p),
        alpha = (p / FadeForwardsEnterAlphaWindow).coerceIn(0f, 1f),
    )
}

/**
 * Forward push / programmatic pop underlying page transform (`FadeForwards`).
 * Uses a soft dim scrim (0.10f light / 0.22f dark) instead of full-tree alpha `saveLayer`.
 * [progress]: `0f` = revealed, `1f` = covered by secondary page.
 */
fun computeFadeForwardsBackground(
    progress: Float,
    widthPx: Float,
    isDark: Boolean,
): NativeLayerTransform {
    val p = progress.coerceIn(0f, 1f)
    val maxScrim = if (isDark) FadeForwardsScrimDarkAlpha else FadeForwardsScrimLightAlpha
    return NativeLayerTransform(
        translationX = -FadeForwardsSlideFraction * widthPx * p,
        alpha = 1f,
        scrimAlpha = p * maxScrim,
    )
}

/**
 * Pre-commit predictive back transform (`0f..1f` drag progress) for the dragged page.
 * Matches `PredictiveBackPageTransitionsBuilder`:
 * - scale `1.0f -> 0.90f`
 * - shiftX `(if (EDGE_LEFT) +1 else -1) * ((widthPx / 20f) - 8.dp) * progress`
 * - shiftY `EaseOut(|dy| / heightPx) * sign(dy) * ((heightPx / 20f) - 8.dp) * progress`
 * - cornerRadius `0.dp -> 32.dp`
 */
fun computePredictiveBackForegroundDrag(
    dragProgress: Float,
    swipeEdge: Int,
    touchDeltaY: Float,
    widthPx: Float,
    heightPx: Float,
    marginPx: Float,
    maxCornerRadiusPx: Float,
): NativeLayerTransform {
    val p = dragProgress.coerceIn(0f, 1f)
    val edgeSign = if (swipeEdge == KaoriSwipeEdgeLeft) 1f else -1f
    val xShiftMax = ((widthPx / PredictiveBackDivisionFactor) - marginPx).coerceAtLeast(0f)
    val yShiftMax = ((heightPx / PredictiveBackDivisionFactor) - marginPx).coerceAtLeast(0f)
    val normalizedDy = (abs(touchDeltaY) / heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val shiftY = (EaseOut.transform(normalizedDy) * sign(touchDeltaY) * yShiftMax)
        .coerceIn(-yShiftMax, yShiftMax) * p
    return NativeLayerTransform(
        translationX = edgeSign * xShiftMax * p,
        translationY = shiftY,
        scale = lerp(1f, PredictiveBackMinScale, p),
        alpha = 1f,
        cornerRadiusPx = lerp(0f, maxCornerRadiusPx, p),
    )
}

/**
 * Pre-commit predictive back transform for the revealed underlying page.
 * Gently settles `0.96f -> 1.0f` behind a soft dim scrim (`(1 - dragProgress) * 0.18f`).
 */
fun computePredictiveBackBackgroundDrag(
    dragProgress: Float,
): NativeLayerTransform {
    val p = dragProgress.coerceIn(0f, 1f)
    return NativeLayerTransform(
        scale = lerp(PredictiveBackUnderlyingMinScale, 1f, p),
        alpha = 1f,
        scrimAlpha = (1f - p) * PredictiveBackScrimMaxAlpha,
    )
}

fun computePredictiveBackForegroundCommit(
    commitProgress: Float,
    startDragProgress: Float,
    swipeEdge: Int,
    startTouchDeltaY: Float,
    widthPx: Float,
    heightPx: Float,
    marginPx: Float,
    maxCornerRadiusPx: Float,
): NativeLayerTransform {
    val c = commitProgress.coerceIn(0f, 1f)
    val start = computePredictiveBackForegroundDrag(
        dragProgress = startDragProgress,
        swipeEdge = swipeEdge,
        touchDeltaY = startTouchDeltaY,
        widthPx = widthPx,
        heightPx = heightPx,
        marginPx = marginPx,
        maxCornerRadiusPx = maxCornerRadiusPx,
    )
    val edgeSign = if (swipeEdge == KaoriSwipeEdgeLeft) 1f else -1f
    val targetX = edgeSign * heightPx * PredictiveBackCommitShiftYFactor
    return NativeLayerTransform(
        translationX = lerp(start.translationX, targetX, c),
        translationY = lerp(start.translationY, 0f, c),
        scale = lerp(start.scale, 1f, c),
        alpha = 1f - c,
        cornerRadiusPx = lerp(start.cornerRadiusPx, 0f, c),
    )
}

/**
 * Commit pop transform for the revealed underlying page.
 * Continues settling from [startDragProgress] to `1.0f` as the dim scrim clears to `0f`.
 */
fun computePredictiveBackBackgroundCommit(
    commitProgress: Float,
    startDragProgress: Float,
): NativeLayerTransform {
    val c = commitProgress.coerceIn(0f, 1f)
    val start = computePredictiveBackBackgroundDrag(startDragProgress)
    return NativeLayerTransform(
        scale = lerp(start.scale, 1f, c),
        alpha = 1f,
        scrimAlpha = lerp(start.scrimAlpha, 0f, c),
    )
}

fun fadeForwardsContentTransform(reverse: Boolean = false): ContentTransform {
    val slideSign = if (reverse) -1 else 1
    return if (!reverse) {
        (slideInHorizontally(NativePageEnterOffsetSpec) { (it * FadeForwardsSlideFraction * slideSign).toInt() } +
            fadeIn(
                tween(
                    durationMillis = (NativePageEnterDurationMillis * FadeForwardsEnterAlphaWindow).toInt(),
                    easing = NativePageEaseOutEasing,
                ),
            )) togetherWith (
            slideOutHorizontally(NativePageBackOffsetSpec) { (-it * FadeForwardsSlideFraction * slideSign).toInt() } +
                fadeOut(tween(durationMillis = NativePageBackDurationMillis, easing = NativePageEaseOutEasing))
            )
    } else {
        (slideInHorizontally(NativePageBackOffsetSpec) { (-it * FadeForwardsSlideFraction).toInt() } +
            fadeIn(
                tween(
                    durationMillis = NativePageBackDurationMillis,
                    easing = NativePageEaseOutEasing,
                ),
            )) togetherWith (
            slideOutHorizontally(NativePageBackOffsetSpec) { (it * FadeForwardsSlideFraction).toInt() } +
                fadeOut(tween(durationMillis = NativePageBackDurationMillis, easing = NativePageEaseOutEasing))
            )
    }
}
