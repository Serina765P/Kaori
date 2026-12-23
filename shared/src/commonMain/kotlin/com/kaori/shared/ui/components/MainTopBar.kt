package com.kaori.shared.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.icons.KaoriIcons
import kotlin.math.roundToInt

/** 顶栏折叠后的高度，不含状态栏。 */
val MainTopBarCollapsedHeight: Dp = 56.dp

/** 顶栏完全展开时的高度，不含状态栏。 */
val MainTopBarExpandedHeight: Dp = 96.dp

/** 宽屏上二级页面内容的最大宽度，两侧留出页面底色。 */
val SubpagePaneMaxWidth: Dp = 600.dp

/** 主界面底部导航区占据的高度，不含系统安全边距。 */
val MainBottomBarHeight: Dp = 80.dp

/** 标题起始侧边距；展开态与折叠态取值相同，折叠过程中标题不横向移动。 */
private val MainTopBarTitleStartPadding = 16.dp

/** 两端图标按钮与屏幕边缘的距离，使 24dp 图标落在 16dp 边距上。 */
private val MainTopBarIconEdgePadding = 4.dp

/** 有导航图标时标题起点为 56dp（16dp 边距 + 24dp 图标 + 16dp 间距）。 */
private val MainTopBarNavigationTitleOffset = 8.dp

/** 展开态标题基线到顶栏底边的距离。 */
private val MainTopBarExpandedTitleBaselineMargin = 28.dp

private data class MainTopBarTitle(val text: String, val fontFamily: FontFamily?, val key: Any)

/**
 * 主界面折叠顶栏：
 * - 平坦实色 AppSurfaces.pageContainerColor，延伸至状态栏，滚动不发生色移；
 * - 单一标题元素按减速曲线从 headlineMedium 连续缩放到 titleLarge；
 * - 折叠进度仅在测量与放置阶段读取，滚动时不触发重组。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainCollapsingTopBar(
    title: String,
    state: TopAppBarState,
    modifier: Modifier = Modifier,
    titleFontFamily: FontFamily? = null,
    titleKey: Any = Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
) {
    val typography = MaterialTheme.typography
    val motionScheme = MaterialTheme.motionScheme
    val containerColor = AppSurfaces.pageContainerColor
    val titleColor = MaterialTheme.colorScheme.onSurface

    val expandedHeightPx: Int
    val collapsedHeightPx: Int
    val titleStartPaddingPx: Int
    val iconEdgePaddingPx: Int
    val navigationTitleOffsetPx: Int
    val expandedBaselineMarginPx: Float
    val collapsedTitleScale: Float
    with(LocalDensity.current) {
        expandedHeightPx = MainTopBarExpandedHeight.roundToPx()
        collapsedHeightPx = MainTopBarCollapsedHeight.roundToPx()
        titleStartPaddingPx = MainTopBarTitleStartPadding.roundToPx()
        iconEdgePaddingPx = MainTopBarIconEdgePadding.roundToPx()
        navigationTitleOffsetPx = MainTopBarNavigationTitleOffset.roundToPx()
        expandedBaselineMarginPx = MainTopBarExpandedTitleBaselineMargin.toPx()
        collapsedTitleScale =
            typography.titleLarge.fontSize.toPx() / typography.headlineMedium.fontSize.toPx()
    }

    SideEffect {
        state.heightOffsetLimit = (collapsedHeightPx - expandedHeightPx).toFloat()
    }

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(1f)
            .background(containerColor)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contents = listOf(
            {
                AnimatedContent(
                    targetState = MainTopBarTitle(title, titleFontFamily, titleKey),
                    contentKey = { it.key },
                    contentAlignment = Alignment.CenterStart,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                            fadeOut(motionScheme.fastEffectsSpec()) using SizeTransform(clip = false)
                    },
                    label = "mainTopBarTitle",
                ) { current ->
                    Text(
                        text = current.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = typography.headlineMedium.copy(
                            color = titleColor,
                            fontWeight = FontWeight.Bold,
                            fontFamily = current.fontFamily ?: typography.headlineMedium.fontFamily,
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both,
                            ),
                        ),
                    )
                }
            },
            navigationIcon,
            actions,
        ),
    ) { (titleMeasurables, navigationMeasurables, actionMeasurables), constraints ->
        val iconConstraints = Constraints()
        val navigationPlaceable = navigationMeasurables.firstOrNull()?.measure(iconConstraints)
        val actionsPlaceable = actionMeasurables.firstOrNull()?.measure(iconConstraints)
        val titleStart = titleStartPaddingPx +
            ((navigationPlaceable?.width ?: 0) - navigationTitleOffsetPx).coerceAtLeast(0)
        val titleEndReserve = actionsPlaceable?.let { it.width + iconEdgePaddingPx } ?: 0
        val titlePlaceable = titleMeasurables.first().measure(
            Constraints(maxWidth = (constraints.maxWidth - titleStart - titleEndReserve).coerceAtLeast(0)),
        )
        val height = (expandedHeightPx + state.heightOffset)
            .roundToInt()
            .coerceIn(collapsedHeightPx, expandedHeightPx)
        val titleTransformOrigin = TransformOrigin(
            pivotFractionX = if (layoutDirection == LayoutDirection.Rtl) 1f else 0f,
            pivotFractionY = 0f,
        )

        layout(constraints.maxWidth, height) {
            val fraction = state.collapsedFraction.coerceIn(0f, 1f)
            val baseline = titlePlaceable[FirstBaseline]
            val expandedY = height - expandedBaselineMarginPx - baseline
            val collapsedShift = baseline - collapsedTitleScale * titlePlaceable.height / 2f
            val scale = 1f + (collapsedTitleScale - 1f) * decelerate(fraction)
            val titleY = expandedY + fraction * collapsedShift
            titlePlaceable.placeRelativeWithLayer(
                x = titleStart,
                y = titleY.roundToInt(),
            ) {
                transformOrigin = titleTransformOrigin
                scaleX = scale
                scaleY = scale
            }
            val titleCenterY = titleY + titlePlaceable.height * scale / 2f
            navigationPlaceable?.placeRelative(
                x = iconEdgePaddingPx,
                y = (titleCenterY - navigationPlaceable.height / 2f).roundToInt(),
            )
            actionsPlaceable?.placeRelative(
                x = constraints.maxWidth - iconEdgePaddingPx - actionsPlaceable.width,
                y = (titleCenterY - actionsPlaceable.height / 2f).roundToInt(),
            )
        }
    }
}

/**
 * 在布局阶段读取 [heightOffset]（0 到负的折叠区间），整体上移页面并扩充测量高度以钉住底边，
 * 滚动过程中不触发页面重组。
 */
fun Modifier.collapsingTopBarOffset(heightOffset: () -> Float): Modifier =
    layout { measurable, constraints ->
        val offset = heightOffset().roundToInt().coerceAtMost(0)
        val extraHeight = -offset
        val placeable = measurable.measure(
            constraints.copy(
                minHeight = constraints.minHeight + extraHeight,
                maxHeight = if (constraints.maxHeight == Constraints.Infinity) {
                    Constraints.Infinity
                } else {
                    constraints.maxHeight + extraHeight
                },
            ),
        )
        layout(placeable.width, (placeable.height - extraHeight).coerceAtLeast(0)) {
            placeable.place(0, offset)
        }
    }

/**
 * 二级页面的统一骨架：
 * - 宽屏下内容居中并限制最大宽度 600.dp，两侧留出页面底色；
 * - 使用 M3 Expressive LargeFlexibleTopAppBar，containerColor 与 scrolledContainerColor 同为 pageContainerColor；
 * - 返回按钮为悬浮在底色上的圆形 FilledTonalIconButton（cardContainerColor）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SubpageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    backContentDescription: String = "返回",
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(AppSurfaces.pageContainerColor),
    ) {
        Scaffold(
            topBar = {
                LargeFlexibleTopAppBar(
                    title = {
                        Text(
                            text = title,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    subtitle = subtitle?.let { text -> { Text(text) } },
                    navigationIcon = {
                        FilledTonalIconButton(
                            onClick = onBack,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = AppSurfaces.cardContainerColor,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Icon(
                                imageVector = KaoriIcons.ArrowBack,
                                contentDescription = backContentDescription,
                            )
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = AppSurfaces.pageContainerColor,
                        scrolledContainerColor = AppSurfaces.pageContainerColor,
                    ),
                    scrollBehavior = scrollBehavior,
                )
            },
            containerColor = AppSurfaces.pageContainerColor,
            modifier = modifier
                .widthIn(max = SubpagePaneMaxWidth)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) { innerPadding ->
            content(innerPadding)
        }
    }
}

/** 主界面底部控件共用的系统安全边距（不包含 IME）。 */
@Composable
fun mainBottomBarWindowInsets(): WindowInsets =
    WindowInsets.safeDrawing
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

/** 主界面页面内容需预留的底部净空：底栏高度 + 系统安全边距。 */
@Composable
fun mainBottomBarBottomInset(): Dp =
    MainBottomBarHeight + mainBottomBarWindowInsets().asPaddingValues().calculateBottomPadding()

private fun decelerate(fraction: Float): Float = 1f - (1f - fraction) * (1f - fraction)
