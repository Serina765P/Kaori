package com.kaori.shared.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.LocalSharedTransitionActive
import com.kaori.shared.ui.platform.isLiquidGlassSupported
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.sign

/** 悬浮面板液态玻璃配方。 */
data class PanelGlassStyle(
    val cornerRadiusDp: Float = 22f,
    val blurRadiusDp: Float = 6f,
    val refractionHeightDp: Float = 12f,
    val refractionAmountFrac: Float = 0.5f,
    val chromaticAberration: Boolean = true,
    val surfaceAlpha: Float = 0.7f,
)

@Composable
fun rememberLiquidGlassAvailable(): Boolean = isLiquidGlassSupported()

@Composable
fun glassTintColor(surfaceAlpha: Float = 0.7f): Color {
    val scheme = MaterialTheme.colorScheme
    return if (scheme.usesDarkSurfaces()) {
        AppSurfaces.modalContainerColor(scheme).copy(alpha = 0.78f)
    } else {
        Color.White.copy(alpha = surfaceAlpha.coerceIn(0f, 1f))
    }
}

/**
 * 浮窗面板表面 Modifier：
 * - 开启且支持时：colorControls(luminance 0.58/0.42, saturation 1.5) + blur(6.dp) +
 *   lens(12.dp, minDimension * 0.5, depthEffect = true, chromaticAberration = true) +
 *   纯白/纯黑 @ 0.70f 表层 + Highlight.Plain；
 * - 关闭或不支持时：shadow(8.dp) + AppSurfaces.floatingPanelContainerColor + appDialogBorder(shape)。
 */
@Composable
fun Modifier.panelGlassSurface(
    backdrop: Backdrop,
    glassEnabled: Boolean,
    style: PanelGlassStyle = PanelGlassStyle(),
    shape: Shape = RoundedCornerShape(style.cornerRadiusDp.dp),
    fallbackColor: Color = AppSurfaces.floatingPanelContainerColor,
    shadowElevation: Dp = 8.dp,
    shadow: () -> Shadow = { Shadow.Default },
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    if (!glassEnabled || !isLiquidGlassSupported() || LocalSharedTransitionActive.current) {
        return this
            .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
            .shadow(elevation = shadowElevation, shape = shape, clip = false)
            .background(fallbackColor, shape)
            .appDialogBorder(shape)
            .clip(shape)
    }

    val scheme = MaterialTheme.colorScheme
    val isLightTheme = !scheme.usesDarkSurfaces()
    val luminance = if (isLightTheme) 0.58f else 0.42f
    val surfaceTint = if (isLightTheme) {
        Color.White.copy(alpha = style.surfaceAlpha.coerceIn(0f, 1f))
    } else {
        AppSurfaces.modalContainerColor(scheme).copy(alpha = 0.78f)
    }
    val highlight = Highlight.Plain.copy(alpha = if (isLightTheme) 0.75f else 0.28f)

    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            val l = (luminance * 2f - 1f).let { sign(it) * it * it }
            colorControls(
                brightness = if (l > 0f) lerp(0.1f, 0.5f, l) else lerp(0.1f, -0.2f, -l),
                contrast = if (l > 0f) lerp(1f, 0f, l) else 1f,
                saturation = 1.5f,
            )
            blur(style.blurRadiusDp.dp.toPx())
            lens(
                style.refractionHeightDp.dp.toPx(),
                size.minDimension * style.refractionAmountFrac.coerceIn(0f, 1f),
                depthEffect = true,
                chromaticAberration = style.chromaticAberration,
            )
        },
        highlight = { highlight },
        shadow = shadow,
        layerBlock = layerBlock,
        onDrawSurface = {
            drawRect(surfaceTint)
        },
    )
}

/**
 * 液态玻璃与不透明 Material 降级的统一容器（保留兼容既有调用签名）。
 */
@Composable
fun GlassSurface(
    backdrop: Backdrop,
    glassEnabled: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    style: PanelGlassStyle = PanelGlassStyle(),
    containerColor: Color = glassTintColor(style.surfaceAlpha),
    fallbackColor: Color = AppSurfaces.floatingPanelContainerColor,
    shadowElevation: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val sharedTransitionActive = LocalSharedTransitionActive.current
    val active = glassEnabled && rememberLiquidGlassAvailable() && !sharedTransitionActive
    val isLightTheme = !MaterialTheme.colorScheme.usesDarkSurfaces()
    val luminance = if (isLightTheme) 0.58f else 0.42f
    val highlight = Highlight.Plain.copy(alpha = if (isLightTheme) 0.75f else 0.28f)

    Box(modifier = modifier, contentAlignment = contentAlignment) {
        if (sharedTransitionActive) {
            Box(
                Modifier
                    .matchParentSize()
                    .shadow(elevation = shadowElevation, shape = shape, clip = false)
                    .background(fallbackColor, shape)
                    .appDialogBorder(shape)
                    .clip(shape),
            )
        } else {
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
                                    val l = (luminance * 2f - 1f).let { sign(it) * it * it }
                                    colorControls(
                                        brightness = if (l > 0f) lerp(0.1f, 0.5f, l) else lerp(0.1f, -0.2f, -l),
                                        contrast = if (l > 0f) lerp(1f, 0f, l) else 1f,
                                        saturation = 1.5f,
                                    )
                                    blur(style.blurRadiusDp.dp.toPx())
                                    lens(
                                        style.refractionHeightDp.dp.toPx(),
                                        size.minDimension * style.refractionAmountFrac.coerceIn(0f, 1f),
                                        depthEffect = true,
                                        chromaticAberration = style.chromaticAberration,
                                    )
                                },
                                highlight = { highlight },
                                shadow = { Shadow.Default },
                                onDrawSurface = { drawRect(containerColor) },
                            ),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .shadow(elevation = shadowElevation, shape = shape, clip = false)
                            .background(fallbackColor, shape)
                            .appDialogBorder(shape)
                            .clip(shape),
                    )
                }
            }
        }
        Box(
            modifier = Modifier.padding(contentPadding),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}
