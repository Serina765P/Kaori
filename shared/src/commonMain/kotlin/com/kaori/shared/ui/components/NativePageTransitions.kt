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

/** Material 3 native transition duration for Material 3 native FadeForwards transition. */
const val NativePageTransitionDurationMillis: Int = 300

/** Platform-agnostic swipe edge constants matching `BackEventCompat`. */
const val KaoriSwipeEdgeLeft: Int = 0
const val KaoriSwipeEdgeRight: Int = 1

/** Material 3 emphasized curves (aligning with Flutter `Curves.easeInOutCubicEmphasized` & M3 spec). */
val M3EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val M3EmphasizedEnterEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
val M3EmphasizedExitEasing: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

val M3EmphasizedFloatSpec = tween<Float>(
    durationMillis = NativePageTransitionDurationMillis,
    easing = M3EmphasizedEasing,
)
val M3EmphasizedEnterFloatSpec = tween<Float>(
    durationMillis = NativePageTransitionDurationMillis,
    easing = M3EmphasizedEnterEasing,
)
val M3EmphasizedExitFloatSpec = tween<Float>(
    durationMillis = NativePageTransitionDurationMillis,
    easing = M3EmphasizedExitEasing,
)
val M3EmphasizedEnterOffsetSpec = tween<IntOffset>(
    durationMillis = NativePageTransitionDurationMillis,
    easing = M3EmphasizedEnterEasing,
)
val M3EmphasizedExitOffsetSpec = tween<IntOffset>(
    durationMillis = NativePageTransitionDurationMillis,
    easing = M3EmphasizedExitEasing,
)

/** FadeForwards (Material 3 native) geometry fractions. */
const val FadeForwardsSlideFraction: Float = 0.25f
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

/**
 * Commit pop transform (`0f..1f` animated over `300ms` [M3EmphasizedEasing]).
 * Outgoing page slides `0.1f * heightPx` toward opposite edge and fades `1f -> 0f`
 * smoothly from the exact pre-commit release snapshot.
 */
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

/**
 * Compose `ContentTransform` implementing Material 3 native `FadeForwards`
 * (for wide-pane secondary transitions and nested secondary page switches).
 */
fun fadeForwardsContentTransform(reverse: Boolean = false): ContentTransform {
    val slideSign = if (reverse) -1 else 1
    return if (!reverse) {
        (slideInHorizontally(M3EmphasizedEnterOffsetSpec) { (it * FadeForwardsSlideFraction * slideSign).toInt() } +
            fadeIn(
                tween(
                    durationMillis = (NativePageTransitionDurationMillis * FadeForwardsEnterAlphaWindow).toInt(),
                    easing = M3EmphasizedEnterEasing,
                ),
            )) togetherWith (
            slideOutHorizontally(M3EmphasizedExitOffsetSpec) { (-it * FadeForwardsSlideFraction * slideSign).toInt() } +
                fadeOut(tween(durationMillis = NativePageTransitionDurationMillis / 3, easing = M3EmphasizedExitEasing))
            )
    } else {
        (slideInHorizontally(M3EmphasizedEnterOffsetSpec) { (-it * FadeForwardsSlideFraction).toInt() } +
            fadeIn(
                tween(
                    durationMillis = (NativePageTransitionDurationMillis * FadeForwardsEnterAlphaWindow).toInt(),
                    easing = M3EmphasizedEnterEasing,
                ),
            )) togetherWith (
            slideOutHorizontally(M3EmphasizedExitOffsetSpec) { (it * FadeForwardsSlideFraction).toInt() } +
                fadeOut(tween(durationMillis = NativePageTransitionDurationMillis / 3, easing = M3EmphasizedExitEasing))
            )
    }
}
