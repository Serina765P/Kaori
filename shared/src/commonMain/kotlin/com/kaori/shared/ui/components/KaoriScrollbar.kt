package com.kaori.shared.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val ScrollbarRestWidth = 4.dp
private val ScrollbarActiveWidth = 7.dp
private val ScrollbarHitZoneWidth = 20.dp
private const val ScrollbarRestAlpha = 0.42f
private const val ScrollbarActiveAlpha = 0.84f
private const val ScrollbarIdleHideDelayMs = 1100L

private data class ScrollbarSnapshot(
    val scrollFraction: Float,
    val thumbFraction: Float,
    val totalItemsCount: Int,
)

private data class ScrollbarGeometry(
    val trackTopPx: Float,
    val trackHeightPx: Float,
    val thumbTopPx: Float,
    val thumbHeightPx: Float,
)

/**
 * 垂直滚动条（支持指针悬停加宽、拖动定位、空闲自动淡出）。
 * 通过 [topPadding] / [bottomPadding] 避让顶栏与悬浮 PlayerBar。
 */
@Composable
fun Modifier.kaoriVerticalScrollbar(
    state: LazyListState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    endPadding: Dp = 3.dp,
    minThumbHeight: Dp = 36.dp,
): Modifier {
    val scope = rememberCoroutineScope()
    val snapshot by remember(state) {
        derivedStateOf { computeListSnapshot(state) }
    }
    return kaoriVerticalScrollbarImpl(
        snapshot = snapshot,
        isScrolling = state.isScrollInProgress,
        onScrubToFraction = { fraction ->
            val layoutInfo = state.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val total = layoutInfo.totalItemsCount
            if (visibleItems.isEmpty() || total <= 0) return@kaoriVerticalScrollbarImpl
            val avgStride = estimateListRowStride(visibleItems, layoutInfo.mainAxisItemSpacing)
            val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
            val estimatedContentPx = avgStride * total + layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding
            val maxScrollPx = (estimatedContentPx - viewportPx).coerceAtLeast(0f)
            val targetPx = (fraction.coerceIn(0f, 1f) * maxScrollPx).coerceAtLeast(0f)
            val targetIndex = floor(targetPx / avgStride).toInt().coerceIn(0, total - 1)
            val targetOffset = (targetPx - targetIndex * avgStride).roundToInt().coerceAtLeast(0)
            scope.launch { state.scrollToItem(targetIndex, targetOffset) }
        },
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        endPadding = endPadding,
        minThumbHeight = minThumbHeight,
    )
}

/**
 * 垂直滚动条（[LazyGridState] 重载）。
 */
@Composable
fun Modifier.kaoriVerticalScrollbar(
    state: LazyGridState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    endPadding: Dp = 3.dp,
    minThumbHeight: Dp = 36.dp,
): Modifier {
    val scope = rememberCoroutineScope()
    val snapshot by remember(state) {
        derivedStateOf { computeGridSnapshot(state) }
    }
    return kaoriVerticalScrollbarImpl(
        snapshot = snapshot,
        isScrolling = state.isScrollInProgress,
        onScrubToFraction = { fraction ->
            val layoutInfo = state.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val total = layoutInfo.totalItemsCount
            if (visibleItems.isEmpty() || total <= 0) return@kaoriVerticalScrollbarImpl
            val targetIndex = (fraction.coerceIn(0f, 1f) * (total - 1)).roundToInt().coerceIn(0, total - 1)
            scope.launch { state.scrollToItem(targetIndex, 0) }
        },
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        endPadding = endPadding,
        minThumbHeight = minThumbHeight,
    )
}

@Composable
private fun Modifier.kaoriVerticalScrollbarImpl(
    snapshot: ScrollbarSnapshot?,
    isScrolling: Boolean,
    onScrubToFraction: (Float) -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    endPadding: Dp,
    minThumbHeight: Dp,
): Modifier {
    val density = LocalDensity.current
    val topPaddingPx = with(density) { topPadding.toPx() }
    val bottomPaddingPx = with(density) { bottomPadding.toPx() }
    val endPaddingPx = with(density) { endPadding.toPx() }
    val minThumbHeightPx = with(density) { minThumbHeight.toPx() }
    val hitZoneWidthPx = with(density) { ScrollbarHitZoneWidth.toPx() }

    var isHovered by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var showAfterScroll by remember { mutableStateOf(false) }

    val canDisplay = snapshot != null && snapshot.thumbFraction < 0.999f

    LaunchedEffect(isScrolling, isHovered, isDragging, canDisplay) {
        if (!canDisplay) {
            showAfterScroll = false
        } else if (isScrolling || isHovered || isDragging) {
            showAfterScroll = true
        } else {
            delay(ScrollbarIdleHideDelayMs)
            showAfterScroll = false
        }
    }

    val active = isHovered || isDragging
    val visibilityAlpha by animateFloatAsState(
        targetValue = if (canDisplay && (showAfterScroll || active)) 1f else 0f,
        animationSpec = tween(durationMillis = if (showAfterScroll || active) 140 else 320),
        label = "KaoriScrollbarVisibility",
    )
    val thumbColorAlpha by animateFloatAsState(
        targetValue = if (active) ScrollbarActiveAlpha else ScrollbarRestAlpha,
        animationSpec = tween(durationMillis = 160),
        label = "KaoriScrollbarAlpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (active) ScrollbarActiveWidth else ScrollbarRestWidth,
        animationSpec = tween(durationMillis = 160),
        label = "KaoriScrollbarWidth",
    )
    val thumbColor = MaterialTheme.colorScheme.primary

    fun computeGeometry(containerHeightPx: Float, current: ScrollbarSnapshot): ScrollbarGeometry? {
        val trackTop = topPaddingPx.coerceAtLeast(0f)
        val trackBottom = (containerHeightPx - bottomPaddingPx).coerceAtLeast(trackTop)
        val trackHeight = trackBottom - trackTop
        if (trackHeight <= 4f) return null
        val thumbHeight = (trackHeight * current.thumbFraction).coerceIn(
            minThumbHeightPx.coerceAtMost(trackHeight),
            trackHeight,
        )
        val travel = (trackHeight - thumbHeight).coerceAtLeast(0f)
        val thumbTop = trackTop + travel * current.scrollFraction.coerceIn(0f, 1f)
        return ScrollbarGeometry(
            trackTopPx = trackTop,
            trackHeightPx = trackHeight,
            thumbTopPx = thumbTop,
            thumbHeightPx = thumbHeight,
        )
    }

    return this
        .pointerInput(canDisplay, topPaddingPx, bottomPaddingPx, hitZoneWidthPx, minThumbHeightPx) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val pos = event.changes.firstOrNull()?.position
                    val inHitX = pos != null && pos.x >= size.width - hitZoneWidthPx
                    val inTrackY = pos != null &&
                        pos.y >= topPaddingPx &&
                        pos.y <= (size.height - bottomPaddingPx)
                    when (event.type) {
                        PointerEventType.Enter,
                        PointerEventType.Move,
                        -> {
                            val hoveredNow = canDisplay && inHitX && inTrackY
                            if (hoveredNow != isHovered) {
                                isHovered = hoveredNow
                            }
                        }

                        PointerEventType.Exit -> {
                            if (isHovered) isHovered = false
                        }

                        else -> Unit
                    }
                }
            }
        }
        .pointerInput(canDisplay, snapshot, topPaddingPx, bottomPaddingPx, hitZoneWidthPx, minThumbHeightPx) {
            if (!canDisplay || snapshot == null) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val geometry = computeGeometry(size.height.toFloat(), snapshot) ?: return@awaitEachGesture
                val inHitX = down.position.x >= size.width - hitZoneWidthPx
                val inTrackY = down.position.y >= geometry.trackTopPx &&
                    down.position.y <= geometry.trackTopPx + geometry.trackHeightPx
                if (!inHitX || !inTrackY) return@awaitEachGesture

                down.consume()
                isDragging = true
                val pointerId = down.id
                val grabOffsetPx = if (
                    down.position.y >= geometry.thumbTopPx &&
                    down.position.y <= geometry.thumbTopPx + geometry.thumbHeightPx
                ) {
                    down.position.y - geometry.thumbTopPx
                } else {
                    geometry.thumbHeightPx / 2f
                }

                fun updateFromPointer(yPx: Float) {
                    val travel = (geometry.trackHeightPx - geometry.thumbHeightPx).coerceAtLeast(1f)
                    val fraction = ((yPx - geometry.trackTopPx - grabOffsetPx) / travel).coerceIn(0f, 1f)
                    onScrubToFraction(fraction)
                }

                updateFromPointer(down.position.y)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        updateFromPointer(change.position.y)
                    }
                } finally {
                    isDragging = false
                }
            }
        }
        .drawWithContent {
            drawContent()
            val current = snapshot ?: return@drawWithContent
            val alpha = visibilityAlpha * thumbColorAlpha
            if (alpha <= 0.005f) return@drawWithContent
            val geometry = computeGeometry(size.height, current) ?: return@drawWithContent
            val widthPx = thumbWidth.toPx()
            val leftPx = (size.width - endPaddingPx - widthPx).coerceAtLeast(0f)
            drawRoundRect(
                color = thumbColor.copy(alpha = alpha),
                topLeft = Offset(leftPx, geometry.thumbTopPx),
                size = Size(widthPx, geometry.thumbHeightPx),
                cornerRadius = CornerRadius(widthPx / 2f, widthPx / 2f),
            )
        }
}

private fun estimateListRowStride(
    visibleItems: List<androidx.compose.foundation.lazy.LazyListItemInfo>,
    mainAxisItemSpacing: Int,
): Float {
    if (visibleItems.size >= 2) {
        val first = visibleItems.first()
        val last = visibleItems.last()
        val span = (last.offset + last.size - first.offset).toFloat()
        if (span > 0f) return (span / visibleItems.size).coerceAtLeast(1f)
    }
    return (visibleItems.first().size + mainAxisItemSpacing).toFloat().coerceAtLeast(1f)
}

private fun computeListSnapshot(state: LazyListState): ScrollbarSnapshot? {
    val layoutInfo = state.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    val totalItems = layoutInfo.totalItemsCount
    if (visibleItems.isEmpty() || totalItems <= 0) return null
    if (!state.canScrollForward && !state.canScrollBackward) return null

    val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(1f)
    val avgStride = estimateListRowStride(visibleItems, layoutInfo.mainAxisItemSpacing)
    val estimatedContentPx = (avgStride * totalItems + layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding)
        .coerceAtLeast(viewportPx)
    val thumbFraction = (viewportPx / estimatedContentPx).coerceIn(0.05f, 1f)
    val scrollFraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> {
            val maxScrollPx = (estimatedContentPx - viewportPx).coerceAtLeast(1f)
            val scrollPx = (state.firstVisibleItemIndex * avgStride + state.firstVisibleItemScrollOffset).coerceAtLeast(0f)
            (scrollPx / maxScrollPx).coerceIn(0f, 1f)
        }
    }
    return ScrollbarSnapshot(
        scrollFraction = scrollFraction,
        thumbFraction = thumbFraction,
        totalItemsCount = totalItems,
    )
}

private fun computeGridSnapshot(state: LazyGridState): ScrollbarSnapshot? {
    val layoutInfo = state.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    val totalItems = layoutInfo.totalItemsCount
    if (visibleItems.isEmpty() || totalItems <= 0) return null
    if (!state.canScrollForward && !state.canScrollBackward) return null

    val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(1f)
    val rows = visibleItems.groupBy { it.offset.y }.toList().sortedBy { it.first }
    val itemsPerRow = rows
        .map { (_, items) -> items.size }
        .maxOrNull()
        ?.coerceAtLeast(1)
        ?: 1
    val avgRowStride = if (rows.size >= 2) {
        val firstY = rows.first().first
        val lastRow = rows.last()
        val lastHeight = lastRow.second.maxOfOrNull { it.size.height } ?: 0
        val span = (lastRow.first + lastHeight - firstY).toFloat()
        if (span > 0f) (span / rows.size).coerceAtLeast(1f) else 1f
    } else {
        val rowHeight = rows.first().second.maxOfOrNull { it.size.height } ?: 1
        (rowHeight + layoutInfo.mainAxisItemSpacing).toFloat().coerceAtLeast(1f)
    }

    val totalRows = ceil(totalItems.toFloat() / itemsPerRow.toFloat()).coerceAtLeast(1f)
    val estimatedContentPx = (avgRowStride * totalRows + layoutInfo.beforeContentPadding + layoutInfo.afterContentPadding)
        .coerceAtLeast(viewportPx)
    val thumbFraction = (viewportPx / estimatedContentPx).coerceIn(0.05f, 1f)
    val scrollFraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> {
            val maxScrollPx = (estimatedContentPx - viewportPx).coerceAtLeast(1f)
            val currentRow = state.firstVisibleItemIndex.toFloat() / itemsPerRow.toFloat()
            val scrollPx = (currentRow * avgRowStride + state.firstVisibleItemScrollOffset).coerceAtLeast(0f)
            (scrollPx / maxScrollPx).coerceIn(0f, 1f)
        }
    }
    return ScrollbarSnapshot(
        scrollFraction = scrollFraction,
        thumbFraction = thumbFraction,
        totalItemsCount = totalItems,
    )
}
