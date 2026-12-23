package com.kaori.shared.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.icons.icon
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlin.math.roundToInt

/**
 * 悬浮液态玻璃底部导航：
 * - 玻璃开启时，选中项图标/文字使用模式相关 primary；
 * - 关闭或平台不支持时，Crossfade 到不透明 Material 表面，选中胶囊改用 primaryFixedDim / onPrimaryFixed；
 * - 支持在整条底栏上左右拖动，松手吸附到最近的导航项。
 */
@Composable
fun LiquidBottomBar(
    selectedTab: KaoriTab,
    onTabSelected: (KaoriTab) -> Unit,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val tabs = KaoriTab.entries
    val tabsCount = tabs.size
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val glassActive = glassEnabled && rememberLiquidGlassAvailable()
    val topGlassTint = glassTintColor()
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val shape = remember { Capsule() }

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    val animatedFraction by animateFloatAsState(
        targetValue = if (dragging) dragFraction else selectedIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "BottomBarSelection",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp),
    ) {
        val horizontalPadding = 8.dp
        val itemWidth = (maxWidth - horizontalPadding * 2) / tabsCount
        val indicatorWidth = itemWidth - 8.dp
        val indicatorX = horizontalPadding + itemWidth * animatedFraction + (itemWidth - indicatorWidth) / 2
        val density = LocalDensity.current
        val itemWidthPx = with(density) { itemWidth.toPx() }

        Crossfade(
            targetState = glassActive,
            modifier = Modifier.matchParentSize(),
            animationSpec = tween(240),
            label = "BottomBarSurface",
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
                                blur(16f.dp.toPx())
                                lens(22f.dp.toPx(), 28f.dp.toPx())
                            },
                            highlight = { Highlight.Default.copy(alpha = 0.85f) },
                            shadow = {
                                Shadow(
                                    radius = 20.dp,
                                    color = Color.Black.copy(alpha = if (dark) 0.30f else 0.12f),
                                )
                            },
                            onDrawSurface = { drawRect(topGlassTint) },
                        ),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(elevation = 16.dp, shape = shape, clip = false)
                        .clip(shape)
                        .background(AppSurfaces.modalContainerColor, shape)
                        .border(1.dp, scheme.outlineVariant.copy(alpha = 0.46f), shape),
                )
            }
        }

        val indicatorColor by animateColorAsState(
            targetValue = if (glassActive) {
                scheme.primary.copy(alpha = if (dark) 0.22f else 0.12f)
            } else {
                scheme.primaryFixedDim
            },
            label = "BottomBarIndicator",
        )
        Box(
            Modifier
                .offset(x = indicatorX, y = 8.dp)
                .size(indicatorWidth, 52.dp)
                .clip(shape)
                .background(indicatorColor, shape),
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding)
                .pointerInput(itemWidthPx, tabsCount, selectedIndex) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragFraction = selectedIndex.toFloat()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragFraction = (dragFraction + dragAmount / itemWidthPx)
                                .coerceIn(0f, (tabsCount - 1).toFloat())
                        },
                        onDragEnd = {
                            val target = dragFraction.roundToInt().coerceIn(0, tabsCount - 1)
                            dragging = false
                            onTabSelected(tabs[target])
                        },
                        onDragCancel = {
                            dragging = false
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selectedIndex
                val activeColor = if (glassActive) scheme.primary else scheme.onPrimaryFixed
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) activeColor else scheme.onSurfaceVariant,
                    label = "BottomBarItemContent",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        }
                        .clickable(onClick = { onTabSelected(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}
