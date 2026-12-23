package com.kaori.shared.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 圆角仅用于绘制按压色层，不裁切文字，也不改变内容的尺寸、间距或对齐。
 * [includeHover] 为 true 时在 Desktop 指针悬停态叠加 0.06f 透明度的 onSurface 色层。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Modifier.pressFeedback(
    interactionSource: InteractionSource,
    shape: Shape = MaterialTheme.shapes.medium,
    outset: Dp = 0.dp,
    includeHover: Boolean = false,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val targetAlpha = when {
        pressed -> 0.1f
        includeHover && hovered -> 0.06f
        else -> 0f
    }
    val opacity = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "PressFeedbackOpacity",
    )
    val color = MaterialTheme.colorScheme.onSurface
    return drawWithCache {
        val expansion = outset.toPx()
        val outline = shape.createOutline(
            Size(size.width + expansion * 2, size.height + expansion * 2),
            layoutDirection,
            this,
        )
        onDrawWithContent {
            drawContent()
            val alpha = opacity.value
            if (alpha > 0f) {
                translate(-expansion, -expansion) {
                    drawOutline(outline, color, alpha = alpha)
                }
            }
        }
    }
}

/** 轻量 Desktop 悬停色层（onSurface @ 0.06f），不裁切内容且不影响布局测量。 */
@Composable
fun Modifier.hoverFeedback(
    interactionSource: InteractionSource,
    shape: Shape = MaterialTheme.shapes.medium,
    outset: Dp = 0.dp,
): Modifier = pressFeedback(
    interactionSource = interactionSource,
    shape = shape,
    outset = outset,
    includeHover = true,
)
