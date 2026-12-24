package com.kaori.shared.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.model.activeGroupIndexAt
import com.kaori.shared.core.model.qualityBadges
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.deriveArtworkTint
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.theme.usesPureBlackSurfaces
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.icons.KaoriIcons

private val NowPlayingWideBreakpoint = 840.dp

private enum class NowPlayingTab(val label: String) {
    Cover("封面"),
    Lyrics("歌词"),
}

internal fun resolveActiveLyricIndex(lyrics: Lyrics, positionMillis: Long): Int {
    if (!lyrics.synced || lyrics.lines.isEmpty()) return -1
    val effective = positionMillis + lyrics.offsetMillis
    var active = -1
    for (index in lyrics.lines.indices) {
        val start = lyrics.lines[index].startMillis ?: continue
        if (start <= effective) {
            active = index
        } else if (active >= 0) {
            break
        }
    }
    return active
}

@Composable
fun NowPlayingScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val pureBlack = scheme.usesPureBlackSurfaces()
    val pageBase = AppSurfaces.pageContainerColor
    val rawWashColor = if (state.playbackPreferences.artworkDynamicColorEnabled && state.artworkSeedArgb != null) {
        val tint = deriveArtworkTint(state.artworkSeedArgb, darkTheme = dark)
        val alpha = when {
            pureBlack -> 0.14f
            dark -> 0.22f
            else -> 0.28f
        }
        tint.copy(alpha = alpha)
    } else {
        Color.Transparent
    }
    val washColor by animateColorAsState(
        targetValue = rawWashColor,
        animationSpec = tween(420),
        label = "NowPlayingAmbientWash",
    )

    var selectedTab by remember(track.id) { mutableStateOf(NowPlayingTab.Cover) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(pageBase)
            .background(
                Brush.verticalGradient(
                    colors = listOf(washColor, Color.Transparent),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val wide = maxWidth >= NowPlayingWideBreakpoint
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (wide) 28.dp else 20.dp, vertical = 10.dp),
        ) {
            NowPlayingTopBar(
                wide = wide,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                onClose = controller::closeNowPlaying,
                onOpenCredits = { controller.openCredits(track) },
            )
            Spacer(Modifier.height(if (wide) 18.dp else 10.dp))

            if (wide) {
                WideNowPlayingBody(
                    state = state,
                    track = track,
                    controller = controller,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                CompactNowPlayingBody(
                    state = state,
                    track = track,
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    controller = controller,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun NowPlayingTopBar(
    wide: Boolean,
    selectedTab: NowPlayingTab,
    onSelectTab: (NowPlayingTab) -> Unit,
    onClose: () -> Unit,
    onOpenCredits: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconAction(
            icon = KaoriIcons.ExpandMore,
            contentDescription = "收起",
            tint = scheme.onSurface,
            onClick = onClose,
            size = 42.dp,
            iconSize = 26.dp,
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (!wide) {
                CoverLyricsPill(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                )
            }
        }
        RoundIconAction(
            icon = KaoriIcons.MoreHoriz,
            contentDescription = "演职员",
            tint = scheme.onSurface,
            onClick = onOpenCredits,
            size = 42.dp,
            iconSize = 24.dp,
        )
    }
}

@Composable
private fun CoverLyricsPill(
    selectedTab: NowPlayingTab,
    onSelectTab: (NowPlayingTab) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = AppSurfaces.insetContainerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NowPlayingTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val bg by animateColorAsState(
                    targetValue = if (selected) AppAccents.fill else Color.Transparent,
                    label = "NowPlayingPillBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) AppAccents.onFill else scheme.onSurfaceVariant,
                    label = "NowPlayingPillFg",
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg, CircleShape)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
                    )
                }
            }
        }
    }
}

@Composable
private fun WideNowPlayingBody(
    state: KaoriUiState,
    track: Track,
    controller: KaoriAppController,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(0.46f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CoverArtDisplay(
                    track = track,
                    modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                )
                Spacer(Modifier.height(22.dp))
                TrackMetadataHeader(
                    track = track,
                    onArtistClick = { controller.openCredits(track) },
                    onStarToggle = controller::toggleCurrentTrackStar,
                )
                Spacer(Modifier.height(14.dp))
                SeekProgressBlock(
                    track = track,
                    positionMillis = state.playback.positionMillis,
                    durationMillis = state.playback.durationMillis,
                    onSeekTo = controller::seekTo,
                )
                Spacer(Modifier.height(10.dp))
                TransportControls(
                    isPlaying = state.isPlaying,
                    isLoading = state.playback.status == PlaybackStatus.Loading,
                    shuffleEnabled = state.shuffleEnabled,
                    repeatMode = state.repeatMode,
                    onToggleShuffle = controller::toggleShuffle,
                    onPrevious = controller::previousTrack,
                    onPlayToggle = controller::togglePlayback,
                    onNext = controller::nextTrack,
                    onCycleRepeatMode = controller::cycleRepeatMode,
                )
                Spacer(Modifier.height(12.dp))
                WideBottomActions(
                    userVolume = state.userVolume,
                    onVolumeChange = controller::setVolume,
                    onOpenQueue = {
                        controller.closeNowPlaying()
                        if (!state.queueOpen) controller.toggleQueue()
                    },
                )
            }

            SyncedLyricsPanel(
                lyrics = state.currentLyrics,
                loading = state.lyricsLoading,
                positionMillis = state.playback.positionMillis,
                onSeekTo = controller::seekTo,
                modifier = Modifier.weight(0.54f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun CompactNowPlayingBody(
    state: KaoriUiState,
    track: Track,
    selectedTab: NowPlayingTab,
    onSelectTab: (NowPlayingTab) -> Unit,
    controller: KaoriAppController,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Crossfade(
            targetState = selectedTab,
            animationSpec = tween(220),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "NowPlayingCompactContent",
        ) { tab ->
            when (tab) {
                NowPlayingTab.Cover -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CoverArtDisplay(
                            track = track,
                            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                        )
                        Spacer(Modifier.height(26.dp))
                        TrackMetadataHeader(
                            track = track,
                            onArtistClick = { controller.openCredits(track) },
                            onStarToggle = controller::toggleCurrentTrackStar,
                        )
                    }
                }

                NowPlayingTab.Lyrics -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtworkCover(
                                artworkUrl = track.artworkUrl,
                                contentDescription = "${track.title} 封面",
                                size = 44.dp,
                                cornerRadius = 10.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall.comfortableLineHeight(20.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = track.outerArtist.ifBlank { "未知艺人" },
                                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { controller.openCredits(track) },
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        SyncedLyricsPanel(
                            lyrics = state.currentLyrics,
                            loading = state.lyricsLoading,
                            positionMillis = state.playback.positionMillis,
                            onSeekTo = controller::seekTo,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SeekProgressBlock(
            track = track,
            positionMillis = state.playback.positionMillis,
            durationMillis = state.playback.durationMillis,
            onSeekTo = controller::seekTo,
        )
        Spacer(Modifier.height(8.dp))
        TransportControls(
            isPlaying = state.isPlaying,
            isLoading = state.playback.status == PlaybackStatus.Loading,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            onToggleShuffle = controller::toggleShuffle,
            onPrevious = controller::previousTrack,
            onPlayToggle = controller::togglePlayback,
            onNext = controller::nextTrack,
            onCycleRepeatMode = controller::cycleRepeatMode,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconAction(
                icon = KaoriIcons.Lyrics,
                contentDescription = if (selectedTab == NowPlayingTab.Lyrics) "封面" else "歌词",
                tint = if (selectedTab == NowPlayingTab.Lyrics) scheme.primary else scheme.onSurfaceVariant,
                onClick = {
                    onSelectTab(
                        if (selectedTab == NowPlayingTab.Lyrics) NowPlayingTab.Cover else NowPlayingTab.Lyrics,
                    )
                },
            )
            RoundIconAction(
                icon = KaoriIcons.QueueMusic,
                contentDescription = "队列",
                tint = scheme.onSurfaceVariant,
                onClick = {
                    controller.closeNowPlaying()
                    if (!state.queueOpen) controller.toggleQueue()
                },
            )
        }
    }
}

@Composable
private fun CoverArtDisplay(
    track: Track,
    modifier: Modifier = Modifier,
) {
    val borderColor = AppSurfaces.surfaceBorderColor
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.aspectRatio(1f),
        shape = shape,
        color = AppSurfaces.insetActiveContainerColor,
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        ArtworkCover(
            artworkUrl = track.highResArtworkUrl?.takeIf { it.isNotBlank() } ?: track.artworkUrl,
            contentDescription = "${track.title} 封面",
            modifier = Modifier.fillMaxSize(),
            size = null,
            cornerRadius = 20.dp,
        )
    }
}

@Composable
private fun TrackMetadataHeader(
    track: Track,
    onArtistClick: () -> Unit,
    onStarToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val badges = remember(track.id, track.suffix, track.bitDepth, track.sampleRate, track.bitRate) {
        qualityBadges(listOf(track))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title.ifBlank { "未命名曲目" },
                style = MaterialTheme.typography.headlineSmall.comfortableLineHeight(32.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = track.outerArtist.ifBlank { "未知艺人" },
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(24.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onArtistClick),
            )
            if (track.album.isNotBlank() || badges.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (track.album.isNotBlank()) {
                        Text(
                            text = track.album,
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    badges.firstOrNull()?.let { badge ->
                        Badge(
                            text = badge,
                            containerColor = AppSurfaces.insetContainerColor,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        RoundIconAction(
            icon = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
            contentDescription = if (track.starred) "取消收藏" else "收藏",
            tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant,
            onClick = onStarToggle,
            size = 44.dp,
            iconSize = 24.dp,
        )
    }
}

@Composable
private fun SeekProgressBlock(
    track: Track,
    positionMillis: Long,
    durationMillis: Long,
    onSeekTo: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val totalMillis = durationMillis.takeIf { it > 0L }
        ?: (track.durationSeconds.coerceAtLeast(0).toLong() * 1000L)
    var dragPositionMillis by remember(track.id) { mutableStateOf<Long?>(null) }
    val displayPositionMillis = (dragPositionMillis ?: positionMillis)
        .let { if (totalMillis > 0L) it.coerceIn(0L, totalMillis) else it.coerceAtLeast(0L) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = if (totalMillis > 0L) {
                (displayPositionMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            },
            onValueChange = { fraction ->
                if (totalMillis > 0L) {
                    dragPositionMillis = (fraction * totalMillis).toLong().coerceIn(0L, totalMillis)
                }
            },
            onValueChangeFinished = {
                val target = dragPositionMillis
                dragPositionMillis = null
                if (target != null) onSeekTo(target)
            },
            enabled = totalMillis > 0L,
            valueRange = 0f..1f,
            colors = AppAccents.sliderColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatNowPlayingTime(displayPositionMillis),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = formatNowPlayingTime(totalMillis),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransportControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayToggle: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconAction(
            icon = KaoriIcons.Shuffle,
            contentDescription = "随机播放",
            tint = if (shuffleEnabled) scheme.primary else scheme.onSurfaceVariant,
            onClick = onToggleShuffle,
            size = 44.dp,
            iconSize = 22.dp,
        )
        RoundIconAction(
            icon = KaoriIcons.SkipPrevious,
            contentDescription = "上一首",
            tint = scheme.onSurface,
            onClick = onPrevious,
            size = 50.dp,
            iconSize = 30.dp,
        )
        Surface(
            onClick = onPlayToggle,
            modifier = Modifier.size(64.dp),
            shape = CircleShape,
            color = AppAccents.fill,
            contentColor = AppAccents.onFill,
            tonalElevation = 0.dp,
            shadowElevation = 2.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    LoadingIndicator(
                        modifier = Modifier.size(28.dp),
                        color = AppAccents.onFill,
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = AppAccents.onFill,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        RoundIconAction(
            icon = KaoriIcons.SkipNext,
            contentDescription = "下一首",
            tint = scheme.onSurface,
            onClick = onNext,
            size = 50.dp,
            iconSize = 30.dp,
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onCycleRepeatMode),
            contentAlignment = Alignment.Center,
        ) {
            val active = repeatMode != RepeatMode.Off
            val tint = if (active) scheme.primary else scheme.onSurfaceVariant
            val desc = when (repeatMode) {
                RepeatMode.Off -> "循环播放"
                RepeatMode.All -> "列表循环"
                RepeatMode.One -> "单曲循环"
            }
            Icon(
                imageVector = KaoriIcons.Repeat,
                contentDescription = desc,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            if (repeatMode == RepeatMode.One) {
                Text(
                    text = "1",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun WideBottomActions(
    userVolume: Float,
    onVolumeChange: (Float) -> Unit,
    onOpenQueue: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val muted = userVolume <= 0.001f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconAction(
            icon = if (muted) KaoriIcons.VolumeOff else KaoriIcons.VolumeUp,
            contentDescription = if (muted) "取消静音" else "静音",
            tint = if (muted) scheme.primary else scheme.onSurfaceVariant,
            onClick = { onVolumeChange(if (muted) 1f else 0f) },
            size = 38.dp,
            iconSize = 20.dp,
        )
        Slider(
            value = userVolume.coerceIn(0f, 1f),
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            colors = AppAccents.sliderColors(),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        Spacer(Modifier.width(8.dp))
        RoundIconAction(
            icon = KaoriIcons.QueueMusic,
            contentDescription = "队列",
            tint = scheme.onSurfaceVariant,
            onClick = onOpenQueue,
            size = 38.dp,
            iconSize = 22.dp,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncedLyricsPanel(
    lyrics: Lyrics?,
    loading: Boolean,
    positionMillis: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    if (loading) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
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
        return
    }
    if (lyrics == null || lyrics.lines.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "暂无歌词",
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
        return
    }

    val groups = remember(lyrics) { lyrics.displayGroups() }
    val listState = rememberLazyListState()
    val activeIndex = groups.activeGroupIndexAt(positionMillis, lyrics.offsetMillis)

    LaunchedEffect(activeIndex, lyrics) {
        if (lyrics.synced && activeIndex >= 0) {
            val target = (activeIndex - 2).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (lyrics.synced) 14.dp else 10.dp),
    ) {
        itemsIndexed(
            items = groups,
            key = { index, group -> "$index-${group.startMillis ?: -1L}-${group.primaryText.hashCode()}" },
        ) { index, group ->
            if (lyrics.synced) {
                val active = index == activeIndex
                val primaryColor by animateColorAsState(
                    targetValue = if (active) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.62f),
                    animationSpec = tween(180),
                    label = "LyricLineColor",
                )
                val secondaryColor by animateColorAsState(
                    targetValue = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.55f),
                    animationSpec = tween(180),
                    label = "LyricTranslationColor",
                )
                val startMillis = group.startMillis
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (startMillis != null) {
                                Modifier.clickable { onSeekTo(startMillis) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = group.primaryText.ifBlank { " " },
                        style = (if (active) {
                            MaterialTheme.typography.titleLarge
                        } else {
                            MaterialTheme.typography.titleMedium
                        }).comfortableLineHeight(),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = primaryColor,
                    )
                    group.secondaryText?.let { secondary ->
                        Text(
                            text = secondary,
                            style = (if (active) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.bodyMedium
                            }).comfortableLineHeight(),
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = secondaryColor,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            } else {
                Text(
                    text = group.primaryText,
                    style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(),
                    color = scheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun RoundIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    size: Dp = 42.dp,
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

private fun formatNowPlayingTime(millis: Long): String {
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
