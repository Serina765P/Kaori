package com.kaori.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.lyrics.LyricWord
import com.kaori.shared.core.lyrics.RichLyricLine
import com.kaori.shared.core.lyrics.RichLyrics
import com.kaori.shared.core.lyrics.RubySegment
import com.kaori.shared.core.lyrics.annotateJapaneseFurigana
import com.kaori.shared.core.lyrics.containsKanji
import com.kaori.shared.core.lyrics.resolveJapaneseFuriganaLines
import com.kaori.shared.core.settings.LyricsAlignment
import com.kaori.shared.core.settings.LyricsFontScale
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.theme.usesPureBlackSurfaces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val LyricFollowMaxFlipIndexSpan = 3
private const val LyricFollowLagPerLineMillis = 30L
private const val LyricFollowMaxLagMillis = 120L
private const val LyricActiveScale = 1f
private const val LyricInactiveScale = 0.95f
internal val LyricLineScaleSpringSpec = spring<Float>(
    dampingRatio = 1f,
    stiffness = 180f,
    visibilityThreshold = 0.0001f,
)
private val LyricFollowSpringSpec = spring<Float>(
    dampingRatio = 1f,
    stiffness = 180f,
)
private val LyricFollowTrailingSpringSpec = spring<Float>(
    dampingRatio = 0.92f,
    stiffness = 160f,
)

private val WordFadeWidth = 18.dp
private const val KaraokeRestAlpha = 0.38f
private const val LyricsManualScrollResumeDelayMillis = 3_000L
private val LyricsTopContentPadding = 20.dp
private val LyricsBottomContentPadding = 72.dp

fun resolveActiveRichLyricIndex(
    lines: List<RichLyricLine>,
    synced: Boolean,
    positionMillis: Long,
    offsetMillis: Long = 0L,
): Int {
    if (!synced || lines.isEmpty()) return -1
    val effective = positionMillis + offsetMillis
    var active = -1
    for (index in lines.indices) {
        val start = lines[index].startMillis ?: continue
        if (start <= effective) {
            active = index
        } else if (active >= 0) {
            break
        }
    }
    return active
}

fun hasJapaneseKana(text: String): Boolean = text.any { ch ->
    ch.code in 0x3041..0x3096 || ch.code in 0x30A1..0x30F6
}

private class FuriganaSnapshot(
    val segmentsByText: Map<String, List<RubySegment>>,
)

private fun NestedScrollSource.isManualScrollSource(): Boolean =
    this == NestedScrollSource.UserInput

internal fun centeredLyricScrollDelta(
    itemOffset: Int,
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
): Float =
    itemOffset + itemSize / 2f - (viewportStartOffset + viewportEndOffset) / 2f

internal fun shouldSnapLyricLineFollow(
    targetIndex: Int,
    previousTargetIndex: Int?,
    targetVisible: Boolean,
    centeredDeltaPx: Float,
    viewportExtentPx: Float,
    existingResidualPx: Float = 0f,
): Boolean =
    !targetVisible ||
        previousTargetIndex == null ||
        abs(targetIndex - previousTargetIndex) > LyricFollowMaxFlipIndexSpan ||
        abs(centeredDeltaPx) + abs(existingResidualPx) >= viewportExtentPx

internal fun lyricLineFollowLagMillis(
    index: Int,
    targetIndex: Int,
): Long =
    if (index <= targetIndex) {
        0L
    } else {
        ((index - targetIndex) * LyricFollowLagPerLineMillis)
            .coerceAtMost(LyricFollowMaxLagMillis)
    }

internal class LyricLineFlipAccumulator {
    var pendingDisplacement: Float = 0f
        private set
    private val residuals = mutableMapOf<Int, Float>()

    fun issueScroll(delta: Float) {
        if (delta != 0f) {
            pendingDisplacement += delta
        }
    }

    fun visualOffset(index: Int): Float =
        (residuals[index] ?: 0f) + pendingDisplacement

    fun residual(index: Int): Float = residuals[index] ?: 0f

    fun setResidual(index: Int, value: Float) {
        if (value == 0f) {
            residuals.remove(index)
        } else {
            residuals[index] = value
        }
    }

    fun fold(visibleIndices: Set<Int>): Float {
        val pending = pendingDisplacement
        residuals.keys.retainAll(visibleIndices)
        if (pending != 0f) {
            for (index in visibleIndices) {
                val next = (residuals[index] ?: 0f) + pending
                if (next == 0f) residuals.remove(index) else residuals[index] = next
            }
            pendingDisplacement = 0f
        }
        return pending
    }

    fun reset() {
        pendingDisplacement = 0f
        residuals.clear()
    }
}

private suspend fun awaitLyricLayoutReady(listState: LazyListState) {
    while (true) {
        val layoutInfo = listState.layoutInfo
        if (layoutInfo.viewportEndOffset > layoutInfo.viewportStartOffset &&
            layoutInfo.visibleItemsInfo.isNotEmpty()
        ) {
            return
        }
        withFrameNanos { }
    }
}

private suspend fun motionDurationScale(): Float =
    currentCoroutineContext()[MotionDurationScale.Key]?.scaleFactor ?: 1f

private class LyricLineFollowController(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
) {
    private val accumulator = LyricLineFlipAccumulator()
    private val residualState = mutableStateMapOf<Int, Float>()
    private var pendingState by mutableFloatStateOf(0f)
    private val jobs = mutableMapOf<Int, Job>()
    private val velocities = mutableMapOf<Int, Float>()
    private val mutex = Mutex()
    private var generation = 0
    private var lastTargetIndex: Int? = null
    private var disposed = false

    fun visualOffset(index: Int): Float =
        (residualState[index] ?: 0f) + pendingState

    private fun syncPending() {
        pendingState = accumulator.pendingDisplacement
    }

    private fun clearDisplacement() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        velocities.clear()
        accumulator.reset()
        syncPending()
        residualState.clear()
    }

    private fun resetDisplacement() {
        generation++
        clearDisplacement()
    }

    fun settleDisplacement() {
        if (disposed) return
        generation++
        val inheritedVelocities = velocities.toMap()
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        velocities.clear()
        val visible = listState.layoutInfo.visibleItemsInfo.mapTo(mutableSetOf<Int>()) { it.index }
        if (visible.isEmpty()) {
            accumulator.reset()
            syncPending()
            residualState.clear()
            return
        }
        if (accumulator.pendingDisplacement != 0f) {
            accumulator.fold(visible)
            syncPending()
            val stale = residualState.keys.filter { it !in visible }
            for (index in stale) {
                residualState.remove(index)
            }
            for (index in visible) {
                val value = accumulator.residual(index)
                if (value == 0f) residualState.remove(index) else residualState[index] = value
            }
        } else {
            val stale = residualState.keys.filter { it !in visible }
            for (index in stale) {
                accumulator.setResidual(index, 0f)
                residualState.remove(index)
            }
        }
        val starts = residualState.toMap()
        for ((index, start) in starts) {
            if (abs(start) <= 0.01f) {
                accumulator.setResidual(index, 0f)
                residualState.remove(index)
                continue
            }
            val job = scope.launch {
                if (motionDurationScale() <= 0f) {
                    accumulator.setResidual(index, 0f)
                    residualState.remove(index)
                    velocities.remove(index)
                    jobs.remove(index)
                    return@launch
                }
                animate(
                    initialValue = start,
                    targetValue = 0f,
                    initialVelocity = inheritedVelocities[index] ?: 0f,
                    animationSpec = LyricFollowSpringSpec,
                ) { value, velocity ->
                    accumulator.setResidual(index, value)
                    residualState[index] = value
                    velocities[index] = velocity
                }
                accumulator.setResidual(index, 0f)
                residualState.remove(index)
                velocities.remove(index)
                jobs.remove(index)
            }
            jobs[index] = job
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        generation++
        clearDisplacement()
    }

    private suspend fun snapToCenterLocked(targetIndex: Int) {
        if (targetIndex < 0) return
        var layoutInfo = listState.layoutInfo
        if (layoutInfo.viewportEndOffset <= layoutInfo.viewportStartOffset) return
        var item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
        if (item == null) {
            listState.scrollToItem(targetIndex, 0)
            layoutInfo = listState.layoutInfo
            item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (item == null) {
                withFrameNanos { }
                layoutInfo = listState.layoutInfo
                item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex } ?: return
            }
        }
        val delta = centeredLyricScrollDelta(
            item.offset,
            item.size,
            layoutInfo.viewportStartOffset,
            layoutInfo.viewportEndOffset,
        )
        if (abs(delta) > 0.5f) {
            listState.scrollBy(delta)
        }
    }

    private fun foldPendingAndAnimateLocked(targetIndex: Int) {
        val visible = listState.layoutInfo.visibleItemsInfo.mapTo(mutableSetOf<Int>()) { it.index }
        if (visible.isEmpty()) {
            clearDisplacement()
            return
        }
        val stale = residualState.keys.filter { it !in visible }
        for (index in stale) {
            jobs.remove(index)?.cancel()
            velocities.remove(index)
            accumulator.setResidual(index, 0f)
            residualState.remove(index)
        }
        accumulator.fold(visible)
        syncPending()
        for (index in visible) {
            val residual = accumulator.residual(index)
            if (residual == 0f) {
                residualState.remove(index)
            } else {
                residualState[index] = residual
            }
        }
        for (index in visible) {
            val start = accumulator.residual(index)
            jobs.remove(index)?.cancel()
            if (abs(start) <= 0.01f) {
                velocities.remove(index)
                continue
            }
            val lag = lyricLineFollowLagMillis(index, targetIndex)
            val inheritedVelocity = velocities[index] ?: 0f
            val job = scope.launch {
                val scale = motionDurationScale()
                if (scale <= 0f) {
                    accumulator.setResidual(index, 0f)
                    residualState.remove(index)
                    velocities.remove(index)
                    jobs.remove(index)
                    return@launch
                }
                val scaledLag = if (lag > 0L) (lag * scale).toLong() else 0L
                if (scaledLag > 0L) {
                    delay(scaledLag)
                }
                animate(
                    initialValue = start,
                    targetValue = 0f,
                    initialVelocity = if (scaledLag == 0L) inheritedVelocity else 0f,
                    animationSpec = if (index <= targetIndex) {
                        LyricFollowSpringSpec
                    } else {
                        LyricFollowTrailingSpringSpec
                    },
                ) { value, velocity ->
                    accumulator.setResidual(index, value)
                    residualState[index] = value
                    velocities[index] = velocity
                }
                accumulator.setResidual(index, 0f)
                residualState.remove(index)
                velocities.remove(index)
                jobs.remove(index)
            }
            jobs[index] = job
        }
    }

    suspend fun followTo(targetIndex: Int, maxFlipDeltaPx: Float) {
        if (targetIndex < 0) return
        mutex.lock()
        try {
            if (disposed) return
            val layoutInfo = listState.layoutInfo
            if (layoutInfo.viewportEndOffset <= layoutInfo.viewportStartOffset) return
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (targetItem == null) {
                lastTargetIndex = targetIndex
                resetDisplacement()
                snapToCenterLocked(targetIndex)
                return
            }
            val delta = centeredLyricScrollDelta(
                targetItem.offset,
                targetItem.size,
                layoutInfo.viewportStartOffset,
                layoutInfo.viewportEndOffset,
            )
            if (abs(delta) <= 0.5f) {
                lastTargetIndex = targetIndex
                return
            }
            val viewportExtent = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                .coerceAtLeast(1)
                .toFloat()
            val flipLimit = if (maxFlipDeltaPx > 0f) maxFlipDeltaPx else viewportExtent
            val existingResidualPx = (residualState.values.maxOfOrNull { abs(it) } ?: 0f) +
                abs(accumulator.pendingDisplacement)
            val previousTargetIndex = lastTargetIndex
            lastTargetIndex = targetIndex
            if (motionDurationScale() <= 0f ||
                shouldSnapLyricLineFollow(
                    targetIndex = targetIndex,
                    previousTargetIndex = previousTargetIndex,
                    targetVisible = true,
                    centeredDeltaPx = delta,
                    viewportExtentPx = flipLimit,
                    existingResidualPx = existingResidualPx,
                )
            ) {
                resetDisplacement()
                snapToCenterLocked(targetIndex)
                return
            }
            val startGeneration = generation
            try {
                listState.scroll(MutatePriority.Default) {
                    if (generation != startGeneration) return@scroll
                    val consumed = scrollBy(delta)
                    if (generation != startGeneration) return@scroll
                    if (abs(consumed) > 0.5f) {
                        accumulator.issueScroll(consumed)
                        syncPending()
                        foldPendingAndAnimateLocked(targetIndex)
                    }
                }
            } catch (error: CancellationException) {
                if (generation == startGeneration) {
                    resetDisplacement()
                }
                throw error
            }
        } finally {
            mutex.unlock()
        }
    }

    suspend fun correctCenter(targetIndex: Int) {
        if (targetIndex < 0) return
        mutex.lock()
        try {
            if (disposed) return
            resetDisplacement()
            val layoutInfo = listState.layoutInfo
            if (layoutInfo.viewportEndOffset <= layoutInfo.viewportStartOffset) return
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (targetItem == null) {
                snapToCenterLocked(targetIndex)
                return
            }
            val delta = centeredLyricScrollDelta(
                targetItem.offset,
                targetItem.size,
                layoutInfo.viewportStartOffset,
                layoutInfo.viewportEndOffset,
            )
            if (abs(delta) > 0.5f) {
                listState.scrollBy(delta)
            }
        } finally {
            mutex.unlock()
        }
    }
}

@Composable
fun DynamicMeshBackground(
    artworkSeedArgb: Int?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val pureBlack = scheme.usesPureBlackSurfaces()
    val pageBase = AppSurfaces.pageContainerColor

    if (!enabled || pureBlack) {
        Box(modifier = modifier.background(pageBase))
        return
    }

    val targets = remember(artworkSeedArgb, dark, scheme.primary, scheme.secondary, scheme.tertiary, scheme.primaryContainer) {
        deriveMeshColors(
            seedArgb = artworkSeedArgb,
            darkTheme = dark,
            fallbackPrimary = scheme.primary,
            fallbackSecondary = scheme.secondary,
            fallbackTertiary = scheme.tertiary,
            fallbackContainer = scheme.primaryContainer,
        )
    }

    val color0 by animateColorAsState(targets[0], animationSpec = tween(750), label = "MeshBlob0")
    val color1 by animateColorAsState(targets[1], animationSpec = tween(750), label = "MeshBlob1")
    val color2 by animateColorAsState(targets[2], animationSpec = tween(750), label = "MeshBlob2")
    val color3 by animateColorAsState(targets[3], animationSpec = tween(750), label = "MeshBlob3")

    val infiniteTransition = rememberInfiniteTransition(label = "DynamicMesh")
    val phaseA by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "MeshPhaseA",
    )
    val phaseB by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 31_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "MeshPhaseB",
    )

    val baseAlpha = (if (dark) 0.34f else 0.28f) * intensity.coerceIn(0f, 1f)

    Canvas(modifier = modifier.background(pageBase)) {
        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)
        if (minDim <= 1f) return@Canvas

        val blobs = arrayOf(
            MeshBlob(
                color = color0.copy(alpha = baseAlpha),
                center = Offset(
                    x = w * (0.22f + 0.14f * cos(phaseA)),
                    y = h * (0.20f + 0.12f * sin(phaseA * 0.9f)),
                ),
                radius = minDim * (0.78f + 0.08f * sin(phaseB)),
            ),
            MeshBlob(
                color = color1.copy(alpha = baseAlpha * 0.92f),
                center = Offset(
                    x = w * (0.80f + 0.12f * sin(phaseB + 1.1f)),
                    y = h * (0.28f + 0.14f * cos(phaseA + 0.7f)),
                ),
                radius = minDim * (0.72f + 0.10f * cos(phaseA)),
            ),
            MeshBlob(
                color = color2.copy(alpha = baseAlpha * 0.88f),
                center = Offset(
                    x = w * (0.30f + 0.16f * cos(phaseB + 2.4f)),
                    y = h * (0.78f + 0.10f * sin(phaseA + 2.0f)),
                ),
                radius = minDim * (0.82f + 0.09f * sin(phaseA + 1.4f)),
            ),
            MeshBlob(
                color = color3.copy(alpha = baseAlpha * 0.84f),
                center = Offset(
                    x = w * (0.78f + 0.13f * sin(phaseA + 3.6f)),
                    y = h * (0.76f + 0.13f * cos(phaseB + 1.9f)),
                ),
                radius = minDim * (0.76f + 0.10f * cos(phaseB + 0.8f)),
            ),
        )

        for (blob in blobs) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(blob.color, Color.Transparent),
                    center = blob.center,
                    radius = blob.radius,
                ),
                radius = blob.radius,
                center = blob.center,
            )
        }
    }
}

private data class MeshBlob(
    val color: Color,
    val center: Offset,
    val radius: Float,
)

private fun deriveMeshColors(
    seedArgb: Int?,
    darkTheme: Boolean,
    fallbackPrimary: Color,
    fallbackSecondary: Color,
    fallbackTertiary: Color,
    fallbackContainer: Color,
): List<Color> {
    if (seedArgb == null) {
        return listOf(fallbackPrimary, fallbackTertiary, fallbackSecondary, fallbackContainer)
    }
    val r = (seedArgb ushr 16) and 0xFF
    val g = (seedArgb ushr 8) and 0xFF
    val b = seedArgb and 0xFF
    val (h, s, v) = rgbToHsvValues(r, g, b)
    val baseSat = if (darkTheme) {
        (s * 0.85f).coerceIn(0.32f, 0.72f)
    } else {
        (s * 0.65f).coerceIn(0.24f, 0.56f)
    }
    val baseVal = if (darkTheme) {
        (v * 0.72f).coerceIn(0.34f, 0.62f)
    } else {
        0.92f
    }
    return listOf(
        hsvToColor(h, baseSat, baseVal),
        hsvToColor(h + 32f, (baseSat * 0.92f).coerceIn(0.2f, 0.72f), (baseVal * 1.05f).coerceIn(0.25f, 0.96f)),
        hsvToColor(h - 38f, (baseSat * 0.86f).coerceIn(0.2f, 0.68f), (baseVal * 0.90f).coerceIn(0.22f, 0.92f)),
        hsvToColor(h + 150f, (baseSat * 0.62f).coerceIn(0.16f, 0.52f), (baseVal * 0.82f).coerceIn(0.22f, 0.90f)),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DynamicLyricsView(
    richLyrics: RichLyrics?,
    loading: Boolean,
    isPlaying: Boolean,
    positionMillisProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
    japaneseFuriganaEnabled: Boolean,
    repeatJapaneseFurigana: Boolean,
    showTranslation: Boolean,
    fontScale: LyricsFontScale,
    alignment: LyricsAlignment,
    manualOffsetMillis: Long,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val lines = richLyrics?.lines.orEmpty()
    val synced = richLyrics?.synced == true
    val effectiveOffsetMillis = (richLyrics?.offsetMillis ?: 0L) + manualOffsetMillis

    var activeIndex by remember(richLyrics, effectiveOffsetMillis) {
        mutableIntStateOf(
            if (synced) {
                resolveActiveRichLyricIndex(lines, true, positionMillisProvider(), effectiveOffsetMillis)
            } else {
                -1
            },
        )
    }

    val listState = remember(richLyrics) {
        LazyListState(activeIndex.coerceAtLeast(0))
    }
    val scope = rememberCoroutineScope()
    val followState = remember(listState) {
        LyricLineFollowController(listState, scope)
    }
    DisposableEffect(followState) {
        onDispose { followState.dispose() }
    }
    var userScrollActive by remember(richLyrics) { mutableStateOf(false) }
    var dragInteractionActive by remember(richLyrics) { mutableStateOf(false) }
    var followPaused by remember(richLyrics) { mutableStateOf(false) }
    var manualFollowSettled by remember(richLyrics) { mutableStateOf(false) }
    val scrollInProgress = listState.isScrollInProgress
    val isManualScrolling = userScrollActive && scrollInProgress

    LaunchedEffect(lines, synced, effectiveOffsetMillis) {
        if (!synced || lines.isEmpty()) {
            activeIndex = -1
            return@LaunchedEffect
        }
        snapshotFlow {
            resolveActiveRichLyricIndex(lines, true, positionMillisProvider(), effectiveOffsetMillis)
        }
            .distinctUntilChanged()
            .collect { next -> activeIndex = next }
    }

    LaunchedEffect(listState, richLyrics) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    dragInteractionActive = true
                    userScrollActive = true
                    followPaused = true
                    if (!manualFollowSettled) {
                        manualFollowSettled = true
                        followState.settleDisplacement()
                    }
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    dragInteractionActive = false
                }
            }
        }
    }

    LaunchedEffect(userScrollActive, dragInteractionActive, scrollInProgress, richLyrics) {
        if (userScrollActive && !dragInteractionActive && !scrollInProgress) {
            withFrameNanos { }
            if (!dragInteractionActive && !listState.isScrollInProgress) {
                userScrollActive = false
            }
        }
    }

    LaunchedEffect(isManualScrolling, followPaused, richLyrics) {
        if (isManualScrolling) {
            if (!followPaused) followPaused = true
        } else if (followPaused) {
            delay(LyricsManualScrollResumeDelayMillis)
            followPaused = false
            manualFollowSettled = false
        }
    }

    val manualScrollConnection = remember(listState, richLyrics, followState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source.isManualScrollSource() && (available.x != 0f || available.y != 0f)) {
                    userScrollActive = true
                    followPaused = true
                    if (!manualFollowSettled) {
                        manualFollowSettled = true
                        followState.settleDisplacement()
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source.isManualScrollSource() && (consumed.x != 0f || consumed.y != 0f)) {
                    userScrollActive = true
                    followPaused = true
                    if (!manualFollowSettled) {
                        manualFollowSettled = true
                        followState.settleDisplacement()
                    }
                }
                return Offset.Zero
            }
        }
    }

    val songHasJapanese = remember(richLyrics) {
        val language = richLyrics?.language?.trim()
        richLyrics != null && (
            language?.startsWith("ja", ignoreCase = true) == true ||
                language?.startsWith("jp", ignoreCase = true) == true ||
                richLyrics.lines.any { hasJapaneseKana(it.text) }
            )
    }
    val furiganaCache = remember(richLyrics) { mutableMapOf<String, List<RubySegment>>() }
    var furiganaCacheSnapshot by remember(richLyrics) {
        mutableStateOf<FuriganaSnapshot?>(null)
    }

    LaunchedEffect(richLyrics, japaneseFuriganaEnabled, songHasJapanese) {
        if (!japaneseFuriganaEnabled || !songHasJapanese || lines.isEmpty()) {
            furiganaCacheSnapshot = null
            return@LaunchedEffect
        }
        val pivot = activeIndex.coerceAtLeast(0)
        val orderedTexts = lines.indices
            .sortedBy { abs(it - pivot) }
            .map { lines[it].text }
            .distinct()
            .filter { it.isNotBlank() && containsKanji(it) && !furiganaCache.containsKey(it) }
        if (orderedTexts.isNotEmpty()) {
            val computed = withContext(Dispatchers.Default) {
                orderedTexts.map { text ->
                    ensureActive()
                    text to annotateJapaneseFurigana(text)
                }
            }
            for ((text, segments) in computed) {
                furiganaCache[text] = segments
            }
        }
        furiganaCacheSnapshot = FuriganaSnapshot(furiganaCache.toMap())
    }

    val resolvedFuriganaLines = remember(
        lines,
        furiganaCacheSnapshot,
        japaneseFuriganaEnabled,
        songHasJapanese,
        repeatJapaneseFurigana,
    ) {
        resolveJapaneseFuriganaLines(
            lineTexts = lines.map { it.text },
            segmentsByText = furiganaCacheSnapshot?.segmentsByText.orEmpty(),
            enabled = japaneseFuriganaEnabled && songHasJapanese,
            repeat = repeatJapaneseFurigana,
        )
    }

    val activeLineHasWords = synced && activeIndex in lines.indices && lines[activeIndex].words.isNotEmpty()
    val interpolatedPosState = rememberInterpolatedPositionMillis(
        positionMillisProvider = positionMillisProvider,
        isPlaying = isPlaying,
        active = activeLineHasWords,
    )

    Column(modifier = modifier) {

        when {
            loading && lines.isEmpty() -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(modifier = Modifier.size(20.dp), color = scheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "正在载入…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            lines.isEmpty() -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无歌词",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    )
                }
            }
            else -> {
                val scale = fontScale.fontScale
                val textAlign = when (alignment) {
                    LyricsAlignment.Start -> TextAlign.Start
                    LyricsAlignment.Center -> TextAlign.Center
                }
                val horizontalAlignment = when (alignment) {
                    LyricsAlignment.Start -> Alignment.Start
                    LyricsAlignment.Center -> Alignment.CenterHorizontally
                }
                val transformOrigin = when (alignment) {
                    LyricsAlignment.Start -> TransformOrigin(0f, 0.5f)
                    LyricsAlignment.Center -> TransformOrigin(0.5f, 0.5f)
                }
                val density = LocalDensity.current
                val wordFadeWidthPx = with(density) { WordFadeWidth.toPx() }

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .nestedScroll(manualScrollConnection),
                ) {
                    val hasBoundedViewport = constraints.hasBoundedHeight
                    val viewportHeightPx = if (hasBoundedViewport) constraints.maxHeight else 0
                    val viewportWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
                    val useOverscanViewport = hasBoundedViewport && synced
                    // Keep one extra viewport on each side while rows animate over their final layout.
                    val halfViewport = if (hasBoundedViewport) maxHeight / 2 else 0.dp
                    val overscan = if (useOverscanViewport) maxHeight else 0.dp
                    val contentPadding = if (useOverscanViewport) {
                        PaddingValues(
                            top = halfViewport + overscan,
                            bottom = halfViewport + overscan,
                        )
                    } else {
                        PaddingValues(
                            top = LyricsTopContentPadding,
                            bottom = LyricsBottomContentPadding,
                        )
                    }
                    val followFlipLimitState = rememberUpdatedState(
                        if (useOverscanViewport) viewportHeightPx.toFloat() else 0f,
                    )

                    LaunchedEffect(listState, followState, lines, synced, followPaused, effectiveOffsetMillis) {
                        if (!synced || lines.isEmpty() || followPaused) {
                            return@LaunchedEffect
                        }
                        snapshotFlow { activeIndex }
                            .distinctUntilChanged()
                            .collect { target ->
                                if (target !in lines.indices) return@collect
                                awaitLyricLayoutReady(listState)
                                followState.followTo(target, followFlipLimitState.value)
                            }
                    }

                    LaunchedEffect(
                        listState,
                        followState,
                        richLyrics,
                        synced,
                        effectiveOffsetMillis,
                        viewportHeightPx,
                        viewportWidthPx,
                        scale,
                        showTranslation,
                        alignment,
                        japaneseFuriganaEnabled,
                        repeatJapaneseFurigana,
                        furiganaCacheSnapshot,
                    ) {
                        if (!synced || lines.isEmpty() || viewportHeightPx <= 0 || followPaused) {
                            return@LaunchedEffect
                        }
                        withFrameNanos { }
                        awaitLyricLayoutReady(listState)
                        if (!followPaused) {
                            followState.correctCenter(activeIndex)
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = if (useOverscanViewport) {
                            Modifier
                                .fillMaxWidth()
                                .layout { measurable, constraints ->
                                    val innerHeightPx = viewportHeightPx * 3
                                    val placeable = measurable.measure(
                                        constraints.copy(
                                            minHeight = innerHeightPx,
                                            maxHeight = innerHeightPx,
                                        ),
                                    )
                                    layout(placeable.width, viewportHeightPx) {
                                        placeable.place(0, -viewportHeightPx)
                                    }
                                }
                        } else {
                            Modifier.fillMaxSize()
                        },
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(if (synced) 18.dp else 10.dp),
                    ) {
                        itemsIndexed(
                            items = lines,
                            key = { index, line -> "$index-${line.startMillis ?: -1L}-${line.text.hashCode()}" },
                        ) { index, line ->
                            if (synced) {
                                DynamicSyncedLyricRow(
                                    index = index,
                                    activeIndex = activeIndex,
                                    followState = followState,
                                    line = line,
                                    effectiveOffsetMillis = effectiveOffsetMillis,
                                    isManualScrolling = isManualScrolling,
                                    positionState = interpolatedPosState,
                                    rubySegments = resolvedFuriganaLines.getOrNull(index),
                                    showTranslation = showTranslation,
                                    fontScale = scale,
                                    textAlign = textAlign,
                                    horizontalAlignment = horizontalAlignment,
                                    transformOrigin = transformOrigin,
                                    wordFadeWidthPx = wordFadeWidthPx,
                                    onSeek = {
                                        val start = line.startMillis ?: return@DynamicSyncedLyricRow
                                        onSeekTo((start - effectiveOffsetMillis).coerceAtLeast(0L))
                                    },
                                )
                            } else {
                                val plainSegments = resolvedFuriganaLines.getOrNull(index)
                                val plainStyle = MaterialTheme.typography.bodyLarge
                                    .scaledAmllStyle(scale)
                                    .comfortableLineHeight()
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    if (plainSegments != null && plainSegments.any { !it.furigana.isNullOrEmpty() }) {
                                        RubyText(
                                            segments = plainSegments,
                                            color = scheme.onSurface,
                                            style = plainStyle,
                                            horizontalAlignment = horizontalAlignment,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        Text(
                                            text = line.text,
                                            style = plainStyle,
                                            color = scheme.onSurface,
                                            textAlign = textAlign,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DynamicSyncedLyricRow(
    index: Int,
    activeIndex: Int,
    followState: LyricLineFollowController,
    line: RichLyricLine,
    effectiveOffsetMillis: Long,
    isManualScrolling: Boolean,
    positionState: State<Long>,
    rubySegments: List<RubySegment>?,
    showTranslation: Boolean,
    fontScale: Float,
    textAlign: TextAlign,
    horizontalAlignment: Alignment.Horizontal,
    transformOrigin: TransformOrigin,
    wordFadeWidthPx: Float,
    onSeek: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = index == activeIndex
    val rawDistance = if (activeIndex >= 0) index - activeIndex else index
    val absDistance = abs(rawDistance)

    val targetScale = if (isActive) LyricActiveScale else LyricInactiveScale
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = LyricLineScaleSpringSpec,
        label = "AmllLineScale",
    )

    val targetBlur: Dp = if (isActive || isManualScrolling || activeIndex < 0) {
        0.dp
    } else {
        when (absDistance) {
            1 -> 1.4.dp
            2 -> 2.6.dp
            else -> 4.5.dp
        }.coerceAtMost(5.dp)
    }
    val animatedBlur by animateDpAsState(
        targetValue = targetBlur,
        animationSpec = tween(durationMillis = 260),
        label = "AmllLineBlur",
    )

    val targetAlpha = when {
        isActive || activeIndex < 0 -> 1.0f
        isManualScrolling -> 0.85f
        absDistance == 1 -> 0.50f
        absDistance == 2 -> 0.34f
        else -> 0.24f
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 260),
        label = "AmllLineAlpha",
    )

    val lineStyle = MaterialTheme.typography.headlineSmall
        .scaledAmllStyle(fontScale)
        .comfortableLineHeight()
        .copy(fontWeight = FontWeight.Bold)

    val translationStyle = MaterialTheme.typography.titleMedium
        .scaledAmllStyle(fontScale)
        .comfortableLineHeight()
        .copy(fontWeight = FontWeight.Medium)

    val hasRuby = !rubySegments.isNullOrEmpty() && rubySegments.any { !it.furigana.isNullOrEmpty() }
    val isWordSyncedActive = isActive && line.words.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
                translationY = followState.visualOffset(index)
                alpha = animatedAlpha
                this.transformOrigin = transformOrigin
            }
            .then(
                if (animatedBlur > 0.1.dp) {
                    Modifier.blur(radius = animatedBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                },
            )
            .clip(RoundedCornerShape(12.dp))
            .then(if (line.startMillis != null) Modifier.clickable(onClick = onSeek) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        when {
            isWordSyncedActive && hasRuby -> {
                KaraokeRubyLine(
                    segments = rubySegments,
                    words = line.words,
                    effectiveOffsetMillis = effectiveOffsetMillis,
                    positionState = positionState,
                    activeColor = scheme.onSurface,
                    restColor = scheme.onSurface.copy(alpha = KaraokeRestAlpha),
                    style = lineStyle,
                    horizontalAlignment = horizontalAlignment,
                    wordFadeWidthPx = wordFadeWidthPx,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            isWordSyncedActive -> {
                KaraokeWordLine(
                    text = line.text.ifBlank { " " },
                    words = line.words,
                    effectiveOffsetMillis = effectiveOffsetMillis,
                    positionState = positionState,
                    activeColor = scheme.onSurface,
                    restColor = scheme.onSurface.copy(alpha = KaraokeRestAlpha),
                    style = lineStyle,
                    textAlign = textAlign,
                    wordFadeWidthPx = wordFadeWidthPx,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            hasRuby -> {
                RubyText(
                    segments = rubySegments,
                    color = scheme.onSurface,
                    style = lineStyle,
                    horizontalAlignment = horizontalAlignment,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> {
                Text(
                    text = line.text.ifBlank { " " },
                    style = lineStyle,
                    color = scheme.onSurface,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (showTranslation && !line.translation.isNullOrBlank()) {
            Text(
                text = line.translation,
                style = translationStyle,
                color = scheme.primary,
                textAlign = textAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun KaraokeWordLine(
    text: String,
    words: List<LyricWord>,
    effectiveOffsetMillis: Long,
    positionState: State<Long>,
    activeColor: Color,
    restColor: Color,
    style: TextStyle,
    textAlign: TextAlign,
    wordFadeWidthPx: Float,
    modifier: Modifier = Modifier,
) {
    val wordRanges = remember(text, words) { mapWordCharRanges(text, words) }
    var textLayout by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }

    Box(modifier = modifier) {
        Text(
            text = text,
            style = style,
            color = restColor,
            textAlign = textAlign,
            onTextLayout = { textLayout = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = text,
            style = style,
            color = activeColor,
            textAlign = textAlign,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    val layout = textLayout ?: return@drawWithContent
                    val effectivePos = positionState.value + effectiveOffsetMillis
                    val lineCount = layout.lineCount
                    if (lineCount <= 0 || size.width <= 1f || wordRanges.isEmpty()) return@drawWithContent

                    drawContent()

                    for (lineIdx in 0 until lineCount) {
                        val lineStartChar = layout.getLineStart(lineIdx)
                        val lineEndChar = layout.getLineEnd(lineIdx, visibleEnd = true)
                        val lineTop = layout.getLineTop(lineIdx)
                        val lineBottom = layout.getLineBottom(lineIdx)
                        if (lineBottom <= lineTop) continue

                        val stops = computeVisualLineSweepStops(
                            layout = layout,
                            lineIdx = lineIdx,
                            lineStartChar = lineStartChar,
                            lineEndChar = lineEndChar,
                            widthPx = size.width,
                            wordRanges = wordRanges,
                            effectivePositionMillis = effectivePos,
                            fadeWidthPx = wordFadeWidthPx,
                        )
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = stops,
                                startX = 0f,
                                endX = size.width,
                            ),
                            topLeft = Offset(0f, lineTop),
                            size = Size(size.width, lineBottom - lineTop),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                },
        )
    }
}

@Composable
private fun KaraokeRubyLine(
    segments: List<RubySegment>,
    words: List<LyricWord>,
    effectiveOffsetMillis: Long,
    positionState: State<Long>,
    activeColor: Color,
    restColor: Color,
    style: TextStyle,
    horizontalAlignment: Alignment.Horizontal,
    wordFadeWidthPx: Float,
    modifier: Modifier = Modifier,
) {
    val totalChars = remember(words) { words.sumOf { it.text.length.coerceAtLeast(1) }.coerceAtLeast(1) }
    var lineBounds by remember(segments, style, horizontalAlignment) {
        mutableStateOf<List<RubyLineBound>>(emptyList())
    }

    Box(modifier = modifier) {
        RubyText(
            segments = segments,
            color = restColor,
            style = style,
            horizontalAlignment = horizontalAlignment,
            onLineBoundsChanged = { updated ->
                if (updated != lineBounds) {
                    lineBounds = updated
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        RubyText(
            segments = segments,
            color = activeColor,
            style = style,
            horizontalAlignment = horizontalAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    if (size.width <= 1f || size.height <= 1f || lineBounds.isEmpty()) return@drawWithContent
                    val effectivePos = positionState.value + effectiveOffsetMillis
                    val fraction = computeWeightedLineProgress(words, totalChars, effectivePos)
                    if (fraction <= 0f) return@drawWithContent

                    drawContent()

                    if (fraction < 1f) {
                        val totalRowWidth = lineBounds
                            .sumOf { (it.right - it.left).coerceAtLeast(0f).toDouble() }
                            .toFloat()
                        if (totalRowWidth <= 1f) return@drawWithContent

                        val targetWidth = fraction * totalRowWidth
                        var cumulativeWidth = 0f
                        lineBounds.forEachIndexed { rowIdx, bound ->
                            val rowWidth = (bound.right - bound.left).coerceAtLeast(0f)
                            val rowStart = cumulativeWidth
                            val rowEnd = cumulativeWidth + rowWidth
                            cumulativeWidth = rowEnd

                            val bandTop = if (rowIdx == 0) {
                                0f
                            } else {
                                (lineBounds[rowIdx - 1].bottom + bound.top) * 0.5f
                            }
                            val bandBottom = if (rowIdx == lineBounds.lastIndex) {
                                size.height
                            } else {
                                (bound.bottom + lineBounds[rowIdx + 1].top) * 0.5f
                            }
                            if (bandBottom <= bandTop || rowWidth <= 0f) return@forEachIndexed

                            val bandSize = Size(size.width, bandBottom - bandTop)
                            when {
                                targetWidth >= rowEnd -> {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(0f, bandTop),
                                        size = bandSize,
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                targetWidth <= rowStart -> {
                                    drawRect(
                                        color = Color.Transparent,
                                        topLeft = Offset(0f, bandTop),
                                        size = bandSize,
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                else -> {
                                    val rowFraction = ((targetWidth - rowStart) / rowWidth).coerceIn(0f, 1f)
                                    val sweepEdgeX = bound.left + rowWidth * rowFraction
                                    val solidStop = ((sweepEdgeX - wordFadeWidthPx * 0.3f - bound.left) / rowWidth)
                                        .coerceIn(0f, 1f)
                                    val fadeStop = ((sweepEdgeX + wordFadeWidthPx * 0.7f - bound.left) / rowWidth)
                                        .coerceIn(solidStop, 1f)
                                    val stops = arrayOf(
                                        0f to Color.Black,
                                        solidStop to Color.Black,
                                        fadeStop to Color.Transparent,
                                        1f to Color.Transparent,
                                    )
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colorStops = stops,
                                            startX = bound.left,
                                            endX = bound.right,
                                        ),
                                        topLeft = Offset(0f, bandTop),
                                        size = bandSize,
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                        }
                    }
                },
        )
    }
}

private data class MappedWordRange(
    val word: LyricWord,
    val startChar: Int,
    val endChar: Int,
)

private fun mapWordCharRanges(text: String, words: List<LyricWord>): List<MappedWordRange> {
    val result = ArrayList<MappedWordRange>(words.size)
    var cursor = 0
    for (word in words) {
        if (word.text.isEmpty()) continue
        val idx = text.indexOf(word.text, startIndex = cursor)
        if (idx >= 0) {
            result += MappedWordRange(word, idx, idx + word.text.length)
            cursor = idx + word.text.length
        } else {
            val fallbackEnd = (cursor + word.text.length).coerceAtMost(text.length)
            if (fallbackEnd > cursor) {
                result += MappedWordRange(word, cursor, fallbackEnd)
                cursor = fallbackEnd
            }
        }
    }
    return result
}

private fun computeVisualLineSweepStops(
    layout: TextLayoutResult,
    lineIdx: Int,
    lineStartChar: Int,
    lineEndChar: Int,
    widthPx: Float,
    wordRanges: List<MappedWordRange>,
    effectivePositionMillis: Long,
    fadeWidthPx: Float,
): Array<Pair<Float, Color>> {
    val lineWords = wordRanges.filter { it.endChar > lineStartChar && it.startChar < lineEndChar }
    if (lineWords.isEmpty()) {
        val lastWordEnd = wordRanges.lastOrNull()?.word?.endMillis ?: 0L
        val allDone = effectivePositionMillis >= lastWordEnd
        val c = if (allDone) Color.Black else Color.Transparent
        return arrayOf(0f to c, 1f to c)
    }

    val firstWord = lineWords.first().word
    val lastWord = lineWords.last().word
    if (effectivePositionMillis >= lastWord.endMillis) {
        return arrayOf(0f to Color.Black, 1f to Color.Black)
    }
    if (effectivePositionMillis <= firstWord.startMillis) {
        return arrayOf(0f to Color.Transparent, 1f to Color.Transparent)
    }

    var sweepEdgeX = layout.getLineLeft(lineIdx)
    for (mapped in lineWords) {
        val word = mapped.word
        val clippedStart = max(mapped.startChar, lineStartChar)
        val clippedEnd = minOf(mapped.endChar, lineEndChar)
        if (clippedEnd <= clippedStart) continue
        val leftX = layout.getBoundingBox(clippedStart).left
        val rightX = layout.getBoundingBox((clippedEnd - 1).coerceAtLeast(clippedStart)).right

        if (effectivePositionMillis >= word.endMillis) {
            sweepEdgeX = max(sweepEdgeX, rightX)
        } else if (effectivePositionMillis > word.startMillis) {
            val wordLen = (mapped.endChar - mapped.startChar).coerceAtLeast(1)
            val startFrac = (clippedStart - mapped.startChar).toFloat() / wordLen
            val endFrac = (clippedEnd - mapped.startChar).toFloat() / wordLen
            val wordDuration = (word.endMillis - word.startMillis).coerceAtLeast(1L)
            val overallProgress = ((effectivePositionMillis - word.startMillis).toFloat() / wordDuration).coerceIn(0f, 1f)
            val localProgress = when {
                overallProgress <= startFrac -> 0f
                overallProgress >= endFrac -> 1f
                else -> (overallProgress - startFrac) / (endFrac - startFrac).coerceAtLeast(0.001f)
            }
            sweepEdgeX = leftX + (rightX - leftX) * localProgress
            break
        } else {
            break
        }
    }

    val safeWidth = widthPx.coerceAtLeast(1f)
    val solidStop = ((sweepEdgeX - fadeWidthPx * 0.3f) / safeWidth).coerceIn(0f, 1f)
    val fadeStop = ((sweepEdgeX + fadeWidthPx * 0.7f) / safeWidth).coerceIn(solidStop, 1f)
    return arrayOf(
        0f to Color.Black,
        solidStop to Color.Black,
        fadeStop to Color.Transparent,
        1f to Color.Transparent,
    )
}

private fun computeWeightedLineProgress(
    words: List<LyricWord>,
    totalChars: Int,
    effectivePositionMillis: Long,
): Float {
    var doneChars = 0f
    for (word in words) {
        val weight = word.text.length.coerceAtLeast(1).toFloat()
        if (effectivePositionMillis >= word.endMillis) {
            doneChars += weight
        } else if (effectivePositionMillis > word.startMillis) {
            val dur = (word.endMillis - word.startMillis).coerceAtLeast(1L)
            val p = ((effectivePositionMillis - word.startMillis).toFloat() / dur).coerceIn(0f, 1f)
            doneChars += weight * p
            break
        } else {
            break
        }
    }
    return (doneChars / totalChars.toFloat()).coerceIn(0f, 1f)
}

@Composable
private fun rememberInterpolatedPositionMillis(
    positionMillisProvider: () -> Long,
    isPlaying: Boolean,
    active: Boolean,
): State<Long> {
    val state = remember { mutableLongStateOf(positionMillisProvider()) }

    LaunchedEffect(isPlaying, active) {
        if (!isPlaying || !active) {
            snapshotFlow(positionMillisProvider)
                .distinctUntilChanged()
                .collect { state.longValue = it }
            return@LaunchedEffect
        }
        var anchorPos = positionMillisProvider()
        var anchorFrameNanos = -1L
        state.longValue = anchorPos
        while (true) {
            withFrameNanos { frameNanos ->
                val reported = positionMillisProvider()
                if (anchorFrameNanos < 0L) {
                    anchorPos = reported
                    anchorFrameNanos = frameNanos
                    state.longValue = reported
                    return@withFrameNanos
                }
                val predicted = anchorPos + (frameNanos - anchorFrameNanos) / 1_000_000L
                val drift = reported - predicted
                if (abs(drift) > 350L || reported < anchorPos) {
                    anchorPos = reported
                    anchorFrameNanos = frameNanos
                    state.longValue = reported
                } else if (reported > anchorPos) {
                    anchorPos = reported
                    anchorFrameNanos = frameNanos
                    state.longValue = max(predicted, reported - 25L)
                } else {
                    state.longValue = predicted
                }
            }
        }
    }

    return state
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun TextStyle.scaledAmllStyle(scale: Float): TextStyle {
    if (scale == 1f) return this
    return copy(
        fontSize = (fontSize.value * scale).sp,
        lineHeight = (lineHeight.value * scale).sp,
    )
}

private fun rgbToHsvValues(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val max = maxOf(rf, gf, bf)
    val min = minOf(rf, gf, bf)
    val delta = max - min
    var hue = 0f
    if (delta > 1e-6f) {
        hue = when (max) {
            rf -> 60f * (((gf - bf) / delta) % 6f)
            gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }
        if (hue < 0f) hue += 360f
    }
    val saturation = if (max <= 1e-6f) 0f else delta / max
    return Triple(hue, saturation, max)
}

private fun hsvToColor(hue: Float, saturation: Float, value: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val c = value * saturation
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = value - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255) / 255f,
        green = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255) / 255f,
        blue = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255) / 255f,
        alpha = 1f,
    )
}
