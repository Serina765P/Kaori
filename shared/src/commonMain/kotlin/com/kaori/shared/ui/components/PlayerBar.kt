package com.kaori.shared.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.icons.KaoriIcons
import com.kyant.backdrop.Backdrop

internal val PlayerBarCompactHeight: Dp = 64.dp
internal val PlayerBarExpandedHeight: Dp = 84.dp
internal val PlayerBarDenseHeight: Dp = 112.dp

@OptIn(ExperimentalSharedTransitionApi::class)
val PlayerSharedBoundsTransform: BoundsTransform = BoundsTransform { _, _ ->
    spring(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = 0.86f,
        visibilityThreshold = Rect.VisibilityThreshold,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Suppress("DEPRECATION")
@Composable
fun PlayerBar(
    track: Track,
    isPlaying: Boolean,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    expanded: Boolean,
    queueOpen: Boolean,
    onPlayToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onQueueToggle: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    playback: PlaybackSnapshot = PlaybackSnapshot(),
    repeatMode: RepeatMode = RepeatMode.Off,
    shuffleEnabled: Boolean = false,
    onSeekTo: (Long) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onCycleRepeatMode: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onOpenNowPlaying: () -> Unit = {},
    userVolume: Float = playback.volume,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    dense: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape: Shape = if (expanded) RoundedCornerShape(22.dp) else CircleShape
    val barHeight = when {
        expanded && dense -> PlayerBarDenseHeight
        expanded -> PlayerBarExpandedHeight
        else -> PlayerBarCompactHeight
    }
    val durationMillis = playback.durationMillis.takeIf { it > 0L }
        ?: track.durationSeconds.coerceAtLeast(0).toLong() * 1000L
    val rawPositionMillis = if (playback.durationMillis > 0L || playback.status != PlaybackStatus.Idle) {
        playback.positionMillis
    } else {
        (durationMillis * progress).toLong()
    }
    val basePositionMillis = if (durationMillis > 0L) {
        rawPositionMillis.coerceIn(0L, durationMillis)
    } else {
        rawPositionMillis.coerceAtLeast(0L)
    }
    val fraction = if (durationMillis > 0L) {
        (basePositionMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
    } else {
        progress.coerceIn(0f, 1f)
    }
    val isLoading = playback.status == PlaybackStatus.Loading

    var dragPositionMillis by remember(track.id) { mutableStateOf<Long?>(null) }
    val displayPositionMillis = dragPositionMillis ?: basePositionMillis

    val containerSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_container_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillBounds,
                    alignment = Alignment.Center,
                ),
                clipInOverlayDuringTransition = OverlayClip(shape),
            )
        }
    } else {
        Modifier
    }
    val artworkSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "player_artwork_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
            )
        }
    } else {
        Modifier
    }
    val titleSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_title_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.CenterStart,
                ),
            )
        }
    } else {
        Modifier
    }
    val artistSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_artist_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.CenterStart,
                ),
            )
        }
    } else {
        Modifier
    }
    val playSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "player_play_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
            )
        }
    } else {
        Modifier
    }

    GlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = shape,
        modifier = modifier
            .then(containerSharedModifier)
            .fillMaxWidth()
            .height(barHeight),
        fallbackColor = AppSurfaces.modalContainerColor,
        shadowElevation = 12.dp,
        contentPadding = PaddingValues(
            horizontal = 14.dp,
            vertical = when {
                expanded && dense -> 8.dp
                expanded -> 6.dp
                else -> 8.dp
            },
        ),
        contentAlignment = Alignment.CenterStart,
    ) {
        val outerArtist = track.outerArtist
        if (expanded && dense) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerBarTrackInfo(
                        track = track,
                        outerArtist = outerArtist,
                        expanded = true,
                        denseLayout = true,
                        progress = fraction,
                        artworkSharedModifier = artworkSharedModifier,
                        titleSharedModifier = titleSharedModifier,
                        artistSharedModifier = artistSharedModifier,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenNowPlaying,
                    )
                    Spacer(Modifier.width(4.dp))
                    PlayerIconButton(
                        icon = KaoriIcons.SkipPrevious,
                        contentDescription = "上一首",
                        tint = scheme.onSurface,
                        onClick = onPrevious,
                        size = 34.dp,
                        iconSize = 20.dp,
                    )
                    PlayPauseButton(
                        isPlaying = isPlaying,
                        loading = isLoading,
                        onClick = onPlayToggle,
                        modifier = playSharedModifier,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.SkipNext,
                        contentDescription = "下一首",
                        tint = scheme.onSurface,
                        onClick = onNext,
                        size = 34.dp,
                        iconSize = 20.dp,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.QueueMusic,
                        contentDescription = if (queueOpen) "收起播放队列" else "展开播放队列",
                        tint = if (queueOpen) scheme.primary else scheme.onSurfaceVariant,
                        onClick = onQueueToggle,
                        size = 34.dp,
                        iconSize = 20.dp,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatPlaybackTime(displayPositionMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Slider(
                        value = if (durationMillis > 0L) {
                            (displayPositionMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        onValueChange = { value ->
                            if (durationMillis > 0L) {
                                dragPositionMillis = (value * durationMillis)
                                    .toLong()
                                    .coerceIn(0L, durationMillis)
                            }
                        },
                        onValueChangeFinished = {
                            val target = dragPositionMillis
                            dragPositionMillis = null
                            if (target != null) onSeekTo(target)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = durationMillis > 0L,
                        valueRange = 0f..1f,
                        colors = AppAccents.sliderColors(),
                    )
                    Text(
                        text = formatPlaybackTime(durationMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerBarTrackInfo(
                    track = track,
                    outerArtist = outerArtist,
                    expanded = expanded,
                    denseLayout = false,
                    progress = fraction,
                    artworkSharedModifier = artworkSharedModifier,
                    titleSharedModifier = titleSharedModifier,
                    artistSharedModifier = artistSharedModifier,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenNowPlaying,
                )

                if (expanded) {
                    Spacer(Modifier.width(12.dp))
                    Row(
                        modifier = Modifier.weight(1.25f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatPlaybackTime(displayPositionMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Slider(
                            value = if (durationMillis > 0L) {
                                (displayPositionMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            },
                            onValueChange = { value ->
                                if (durationMillis > 0L) {
                                    dragPositionMillis = (value * durationMillis)
                                        .toLong()
                                        .coerceIn(0L, durationMillis)
                                }
                            },
                            onValueChangeFinished = {
                                val target = dragPositionMillis
                                dragPositionMillis = null
                                if (target != null) onSeekTo(target)
                            },
                            modifier = Modifier.weight(1f),
                            enabled = durationMillis > 0L,
                            valueRange = 0f..1f,
                            colors = AppAccents.sliderColors(),
                        )
                        Text(
                            text = formatPlaybackTime(durationMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    PlayerIconButton(
                        icon = KaoriIcons.Shuffle,
                        contentDescription = "随机播放",
                        tint = if (shuffleEnabled) scheme.primary else scheme.onSurfaceVariant,
                        onClick = onToggleShuffle,
                        size = 34.dp,
                        iconSize = 20.dp,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.SkipPrevious,
                        contentDescription = "上一首",
                        tint = scheme.onSurface,
                        onClick = onPrevious,
                        size = 36.dp,
                    )
                    PlayPauseButton(
                        isPlaying = isPlaying,
                        loading = isLoading,
                        onClick = onPlayToggle,
                        modifier = playSharedModifier,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.SkipNext,
                        contentDescription = "下一首",
                        tint = scheme.onSurface,
                        onClick = onNext,
                        size = 36.dp,
                    )
                    RepeatButton(
                        repeatMode = repeatMode,
                        onClick = onCycleRepeatMode,
                    )
                    val muted = userVolume <= 0.001f
                    PlayerIconButton(
                        icon = if (muted) KaoriIcons.VolumeOff else KaoriIcons.VolumeUp,
                        contentDescription = if (muted) "取消静音" else "静音",
                        tint = if (muted) scheme.primary else scheme.onSurfaceVariant,
                        onClick = { onVolumeChange(if (muted) 1f else 0f) },
                        size = 34.dp,
                        iconSize = 20.dp,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.QueueMusic,
                        contentDescription = if (queueOpen) "收起播放队列" else "展开播放队列",
                        tint = if (queueOpen) scheme.primary else scheme.onSurfaceVariant,
                        onClick = onQueueToggle,
                        size = 36.dp,
                    )
                } else {
                    Spacer(Modifier.width(8.dp))
                    PlayPauseButton(
                        isPlaying = isPlaying,
                        loading = isLoading,
                        onClick = onPlayToggle,
                        modifier = playSharedModifier,
                    )
                    PlayerIconButton(
                        icon = KaoriIcons.QueueMusic,
                        contentDescription = if (queueOpen) "收起播放队列" else "展开播放队列",
                        tint = if (queueOpen) scheme.primary else scheme.onSurfaceVariant,
                        onClick = onQueueToggle,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerBarTrackInfo(
    track: Track,
    outerArtist: String,
    expanded: Boolean,
    denseLayout: Boolean,
    progress: Float,
    artworkSharedModifier: Modifier,
    titleSharedModifier: Modifier,
    artistSharedModifier: Modifier,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(if (expanded) 14.dp else 24.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkTile(
            track = track,
            modifier = artworkSharedModifier,
            size = when {
                denseLayout -> 40.dp
                expanded -> 52.dp
                else -> 44.dp
            },
            cornerRadius = when {
                denseLayout -> 12.dp
                expanded -> 14.dp
                else -> 24.dp
            },
        )
        Spacer(Modifier.width(if (denseLayout) 8.dp else 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall.comfortableLineHeight(20.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titleSharedModifier,
            )
            if (outerArtist.isNotBlank() || track.album.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (outerArtist.isNotBlank()) {
                        Text(
                            text = outerArtist,
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(16.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(artistSharedModifier),
                        )
                    }
                    if (track.album.isNotBlank()) {
                        Text(
                            text = if (outerArtist.isNotBlank()) " · ${track.album}" else track.album,
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(16.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            }
            if (!expanded) {
                Spacer(Modifier.height(4.dp))
                ProgressBar(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth(),
                    activeColor = scheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(42.dp),
        shape = CircleShape,
        color = AppAccents.fill,
        contentColor = AppAccents.onFill,
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                LoadingIndicator(
                    modifier = Modifier.size(22.dp),
                    color = AppAccents.onFill,
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    tint = AppAccents.onFill,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun RepeatButton(
    repeatMode: RepeatMode,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val active = repeatMode != RepeatMode.Off
    val tint = if (active) scheme.primary else scheme.onSurfaceVariant
    val description = when (repeatMode) {
        RepeatMode.Off -> "循环播放"
        RepeatMode.All -> "列表循环"
        RepeatMode.One -> "单曲循环"
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = KaoriIcons.Repeat,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        if (repeatMode == RepeatMode.One) {
            Text(
                text = "1",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = tint,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 3.dp, bottom = 1.dp),
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    size: Dp = 38.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun QueuePanel(
    tracks: List<Track>,
    currentTrack: Track,
    isPlaying: Boolean,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onClose: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onRemoveTrack: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val listState = rememberLazyListState()
    val showBottomFade by remember { derivedStateOf { listState.canScrollForward } }

    LaunchedEffect(tracks, currentTrack.id) {
        val activeIndex = tracks.indexOfFirst { it.id == currentTrack.id }
        if (activeIndex >= 0) {
            listState.scrollToItem(activeIndex)
        }
    }

    GlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = shape,
        modifier = modifier.fillMaxWidth(),
        fallbackColor = AppSurfaces.modalContainerColor,
        shadowElevation = 18.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "播放队列",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (tracks.isNotEmpty()) {
                        Text(
                            text = "· ${tracks.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (tracks.isNotEmpty()) {
                    TextButton(onClick = onClearQueue) {
                        Text(
                            text = "清空",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Close,
                        contentDescription = "关闭播放队列",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .then(
                        if (showBottomFade) {
                            Modifier
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0f to Color.Black,
                                            0.84f to Color.Black,
                                            1f to Color.Transparent,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                itemsIndexed(
                    items = tracks,
                    key = { index, track -> "${track.id}-$index" },
                ) { index, track ->
                    TrackRow(
                        track = track,
                        active = track.id == currentTrack.id,
                        isPlaying = isPlaying,
                        showDuration = false,
                        showDivider = index < tracks.lastIndex,
                        onClick = { onSelectTrack(index) },
                        trailing = {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onRemoveTrack(index) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = KaoriIcons.Close,
                                    contentDescription = "移除",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun formatPlaybackTime(millis: Long): String {
    val totalSeconds = millis.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}
