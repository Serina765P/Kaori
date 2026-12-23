package com.kaori.shared.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.Shadow

@Composable
fun rememberLiquidGlassAvailable(): Boolean =
    remember { isRenderEffectSupported() && isRuntimeShaderSupported() }

@Composable
fun glassTintColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return scheme.surfaceContainerHigh.copy(alpha = if (scheme.usesDarkSurfaces()) 0.74f else 0.68f)
}

/**
 * 液态玻璃与不透明 Material 降级的统一容器：
 * - 开启且当前平台可用（Android 13+ / Desktop Skia）时，用 Backdrop 绘制模糊、折射、高光与投影；
 * - 关闭或不可用时，Crossfade 到同尺寸、同布局的不透明 Material 表面。
 */
@Composable
fun GlassSurface(
    backdrop: Backdrop,
    glassEnabled: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    containerColor: Color = glassTintColor(),
    fallbackColor: Color = AppSurfaces.modalContainerColor,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
    shadowElevation: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val available = rememberLiquidGlassAvailable()
    val active = glassEnabled && available
    val dark = MaterialTheme.colorScheme.usesDarkSurfaces()

    Box(modifier = modifier, contentAlignment = contentAlignment) {
        Crossfade(
            targetState = active,
            modifier = Modifier.matchParentSize(),
            animationSpec = tween(durationMillis = 240),
            label = "GlassSurfaceBackground",
        ) { glass ->
            if (glass) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { shape },
                            effects = {
                                vibrancy()
                                blur(18f.dp.toPx())
                                lens(18f.dp.toPx(), 26f.dp.toPx())
                            },
                            highlight = { Highlight.Default.copy(alpha = 0.8f) },
                            shadow = {
                                Shadow(
                                    radius = shadowElevation,
                                    color = Color.Black.copy(alpha = if (dark) 0.28f else 0.12f),
                                )
                            },
                            onDrawSurface = { drawRect(containerColor) },
                        ),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(elevation = shadowElevation, shape = shape, clip = false)
                        .clip(shape)
                        .background(fallbackColor, shape)
                        .border(1.dp, borderColor, shape),
                )
            }
        }
        Box(
            modifier = Modifier.padding(contentPadding),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}
