package com.kaori.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.icons.icon
import com.kaori.shared.ui.liquidtabs.LiquidBottomTab
import com.kaori.shared.ui.liquidtabs.LiquidBottomTabs
import com.kaori.shared.ui.liquidtabs.LiquidGlassStyle
import com.kyant.backdrop.Backdrop

const val DefaultLiquidBarWidthFraction: Float = 0.8f
const val DefaultLiquidBarSurfaceAlpha: Float = 0.55f
val DefaultLiquidBarGlassStyle: LiquidGlassStyle = LiquidGlassStyle(
    blurRadiusDp = 6f,
    refractionHeightDp = 6f,
    refractionAmountFrac = 0.75f,
    chromaticAberration = true,
)

/**
 * 悬浮液态玻璃底部导航：
 * - 玻璃开启且平台支持时：64.dp 外框 / 56.dp 滑动透镜气泡、CircleShape、maxWidth = 440.dp、
 *   blur(6.dp) + refractionHeight(6.dp) + refractionAmount(0.75f) + 纯白/纯黑 @ 0.55f 表层 +
 *   隐藏的 primary 着色副本经透镜折射显示；
 * - 关闭或平台不支持时：回退到不透明 Material 胶囊（0.dp tonalElevation，primaryFixedDim / onPrimaryFixed 激活态）。
 */
@Composable
fun LiquidBottomBar(
    selectedTab: KaoriTab,
    onTabSelected: (KaoriTab) -> Unit,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    glassStyle: LiquidGlassStyle = DefaultLiquidBarGlassStyle,
    surfaceAlpha: Float = DefaultLiquidBarSurfaceAlpha,
) {
    val tabs = KaoriTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val glassActive = glassEnabled && rememberLiquidGlassAvailable()
    val scheme = MaterialTheme.colorScheme
    val isLightTheme = !scheme.usesDarkSurfaces()

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val barModifier = Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth(widthFraction.coerceIn(0.6f, 1f))

        if (glassActive) {
            LiquidBottomTabs(
                selectedTabIndex = { selectedIndex },
                onTabSelected = { index -> onTabSelected(tabs[index]) },
                backdrop = backdrop,
                tabsCount = tabs.size,
                accentColor = scheme.primary,
                containerColor = (if (isLightTheme) Color.White else Color.Black)
                    .copy(alpha = surfaceAlpha.coerceIn(0f, 1f)),
                glassStyle = glassStyle,
                modifier = barModifier,
            ) {
                val contentColor = scheme.onSurfaceVariant
                tabs.forEachIndexed { index, tab ->
                    LiquidBottomTab(onClick = { onTabSelected(tab) }) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = tab.label,
                            color = contentColor,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Surface(
                modifier = barModifier
                    .height(64.dp)
                    .appDialogBorder(CircleShape),
                shape = CircleShape,
                color = AppSurfaces.floatingPanelContainerColor,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = index == selectedIndex
                        val contentColor = if (isSelected) scheme.onPrimaryFixed else scheme.onSurfaceVariant
                        val pillColor = if (isSelected) scheme.primaryFixedDim else Color.Transparent
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(pillColor, CircleShape)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .clickable(onClick = { onTabSelected(tab) }),
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = tab.label,
                                color = contentColor,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
