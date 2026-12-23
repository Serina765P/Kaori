// Ported from BiliTools (GPL-3.0); see README.md credits.
package com.kaori.shared.ui.liquidtabs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private val LiquidPullMaxLift = 2.5.dp
private const val LiquidPullMaxSqueeze = 0.1f
private const val LiquidPullMaxStretch = 0.03f
internal val LiquidPullHalfTravel = 28.dp

/**
 * 按住底栏向上拖动时的整体「果冻」跟随：横向收紧、纵向拉长并上移，
 * 松手后以单一弹簧弹回（dampingRatio=0.6, stiffness=310）。
 */
internal class LiquidPullAnimation(
    private val animationScope: CoroutineScope,
    private val halfPullTravel: Float,
) {
    private val releaseAnimationSpec = spring(0.6f, 310f, 0.001f)
    private val progressAnimation = Animatable(0f, 0.001f)

    private var gestureBaseTravel: Float? = null

    val progress: Float get() = progressAnimation.value

    fun press() {
        gestureBaseTravel = null
    }

    fun pullTo(travel: Float) {
        val baseTravel = gestureBaseTravel
            ?: liquidPullTravelOf(progress.coerceAtLeast(0f), halfPullTravel)
                .also { gestureBaseTravel = it }
        val target = liquidPullProgressOf(
            travel = (baseTravel + travel).coerceAtLeast(0f),
            halfTravel = halfPullTravel,
        )
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            progressAnimation.snapTo(target)
        }
    }

    fun release() {
        gestureBaseTravel = null
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            progressAnimation.animateTo(0f, releaseAnimationSpec)
        }
    }
}

internal fun liquidPullProgressOf(travel: Float, halfTravel: Float): Float =
    travel / (travel + halfTravel)

internal fun liquidPullTravelOf(progress: Float, halfTravel: Float): Float =
    halfTravel * progress / (1f - progress)

/**
 * 把上拽形变叠加到图层上，须在该层自身的缩放写入之后调用。
 * 只能写进 drawBackdrop 的 layerBlock，玻璃采样才会抵消这一层的缩放。
 */
internal fun GraphicsLayerScope.applyLiquidPull(pull: LiquidPullAnimation, centerOffsetX: Float = 0f) {
    val progress = pull.progress
    val squeeze = LiquidPullMaxSqueeze * progress
    scaleX *= 1f - squeeze
    scaleY *= 1f + LiquidPullMaxStretch * progress
    translationX -= centerOffsetX * squeeze
    translationY -= LiquidPullMaxLift.toPx() * progress
}
