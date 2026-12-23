// Ported from BiliTools (GPL-3.0); see README.md credits.
package com.kaori.shared.ui.liquidtabs

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs
import kotlin.math.sign

/**
 * 底板上统一的触摸入口；横向阈值区分点击与拖动，竖向只上报越过触摸阈值之后的位移。
 */
internal suspend fun PointerInputScope.detectLiquidTabGestures(
    onPress: (Offset) -> Unit,
    onDrag: (deltaX: Float) -> Unit,
    onPull: (verticalTravel: Float) -> Unit,
    onRelease: (dragged: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        var pointerId = down.id
        var horizontalTravel = 0f
        var upwardTravel = 0f
        var reportedPullTravel = 0f
        var dragged = false
        var released = false
        onPress(down.position)
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                if (change.isConsumed) break

                val delta = change.positionChange()
                horizontalTravel += delta.x
                dragged = dragged || abs(horizontalTravel) > viewConfiguration.touchSlop
                if (delta.x != 0f) onDrag(delta.x)
                upwardTravel -= delta.y
                val pullTravel = sign(upwardTravel) *
                    (abs(upwardTravel) - viewConfiguration.touchSlop).coerceAtLeast(0f)
                if (pullTravel != reportedPullTravel) {
                    reportedPullTravel = pullTravel
                    onPull(pullTravel)
                }
                change.consume()

                if (!change.pressed) {
                    val otherDown = event.changes.firstOrNull { it.pressed }
                    if (otherDown != null) {
                        pointerId = otherDown.id
                    } else {
                        val inside = change.position.x in 0f..size.width.toFloat() &&
                            change.position.y in 0f..size.height.toFloat()
                        if (dragged || inside) {
                            onRelease(dragged)
                            released = true
                        }
                        break
                    }
                }
            }
        } finally {
            if (!released) onCancel()
        }
    }
}

internal fun liquidTabIndexAt(
    x: Float,
    tabWidth: Float,
    horizontalPadding: Float,
    tabsCount: Int,
    isLtr: Boolean,
): Int {
    val physicalIndex = ((x - horizontalPadding) / tabWidth).toInt().coerceIn(0, tabsCount - 1)
    return if (isLtr) physicalIndex else tabsCount - 1 - physicalIndex
}
