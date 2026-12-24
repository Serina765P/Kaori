package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.model.formatTotalDuration
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SubpageScaffold
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

// Shared 24x24 Material icons kept local to screens to avoid touching KaoriIcons.kt
internal val ScreenIconFavorite: ImageVector by lazy {
    screenIcon24(
        "Favorite",
        "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z",
    )
}

internal val ScreenIconSwapVert: ImageVector by lazy {
    screenIcon24(
        "SwapVert",
        "M16,17.01V10h-2v7.01h-3L15,21l4,-3.99h-3zM9,3L5,6.99h3V14h2V6.99h3L9,3z",
    )
}

internal val ScreenIconNorthWest: ImageVector by lazy {
    screenIcon24(
        "NorthWest",
        "M5,15h2V8.41L18.59,20 20,18.59 8.41,7H15V5H5v10z",
    )
}

internal val ScreenIconPushPin: ImageVector by lazy {
    screenIcon24(
        "PushPin",
        "M16,9V4h1c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H7C6.45,2 6,2.45 6,3s0.45,1 1,1h1v5c0,1.66 -1.34,3 -3,3v2h5.97v7l1,1l1,-1v-7H19v-2C17.34,12 16,10.66 16,9z",
    )
}

internal val ScreenIconOfflinePin: ImageVector by lazy {
    screenIcon24(
        "OfflinePin",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM17,18H7v-2h10v2zM10.3,14L7,10.7l1.4,-1.4 1.9,1.9 5.3,-5.3L17,7.3 10.3,14z",
    )
}

internal val ScreenIconCheckCircle: ImageVector by lazy {
    screenIcon24(
        "CheckCircle",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5 1.41,-1.41L10,14.17l7.59,-7.59L19,8l-9,9z",
    )
}

private fun screenIcon24(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = "KaoriScreen.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black),
    ).build()

@Composable
internal fun ScreenCircularPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    iconSize: Dp = 28.dp,
    shadowElevation: Dp = 4.dp,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
        shape = CircleShape,
        color = if (enabled) AppAccents.fill else AppAccents.fill.copy(alpha = 0.4f),
        contentColor = AppAccents.onFill,
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = AppAccents.onFill,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarredTracksScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    onBack: () -> Unit = controller::closeStarred,
) {
    val tracks = state.starredTracks
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val isRefreshing = state.starredLoading && tracks.isNotEmpty()
    val source = PlaybackSource(PlaybackSourceType.Playlist, "starred", "已点赞的歌曲", isCatalogEntry = false)

    LaunchedEffect(state.activeServerId) {
        if (state.hasActiveServer && state.starredTracks.isEmpty() && !state.starredLoading) {
            controller.refreshStarred()
        }
    }

    SubpageScaffold(
        title = "已点赞的歌曲",
        onBack = onBack,
    ) { innerPadding ->
        if (!state.hasActiveServer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                MessageCard(
                    title = "未连接服务器",
                    body = "",
                    actionLabel = "去设置",
                    onAction = {
                        onBack()
                        controller.selectTab(KaoriTab.Settings)
                    },
                )
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = controller::refreshStarred,
                state = pullState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .clipToBounds(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                        containerColor = AppSurfaces.modalContainerColor,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .kaoriVerticalScrollbar(
                            state = listState,
                            topPadding = 8.dp,
                            bottomPadding = 24.dp + contentBottomPadding,
                        ),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 24.dp + contentBottomPadding,
                    ),
                ) {
                    when {
                        state.starredLoading && tracks.isEmpty() -> {
                            item(key = "loading") {
                                LoadingCard("正在载入…")
                            }
                        }

                        tracks.isEmpty() -> {
                            item(key = "empty") {
                                MessageCard(
                                    title = "暂无已点赞歌曲",
                                    body = "点击歌曲旁的星标即可收藏到这里",
                                    actionLabel = "刷新",
                                    onAction = controller::refreshStarred,
                                )
                            }
                        }

                        else -> {
                            item(key = "actions") {
                                CollectionActionRow(
                                    tracks = tracks,
                                    currentTrackId = state.currentTrack?.id,
                                    isPlaying = state.isPlaying,
                                    shuffleEnabled = state.shuffleEnabled,
                                    source = source,
                                    controller = controller,
                                )
                            }
                            itemsIndexed(
                                items = tracks,
                                key = { index, track -> "starred-${track.id}-$index" },
                            ) { index, track ->
                                CollectionTrackRow(
                                    track = track,
                                    active = state.currentTrack?.id == track.id,
                                    isPlaying = state.isPlaying,
                                    showDivider = index < tracks.lastIndex,
                                    onPlay = { controller.playTrack(track, tracks, source = source) },
                                    onToggleStar = { controller.toggleTrackStar(track) },
                                    onMore = { controller.openTrackActions(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CachedTracksScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    onBack: () -> Unit,
) {
    val tracks = state.cachedTracks
    val listState = rememberLazyListState()
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val source = PlaybackSource(PlaybackSourceType.Playlist, "cached", "已缓存", isCatalogEntry = false)

    LaunchedEffect(state.activeServerId) {
        controller.refreshCachedTracks()
    }

    SubpageScaffold(
        title = "已缓存",
        onBack = onBack,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clipToBounds()
                .kaoriVerticalScrollbar(
                    state = listState,
                    topPadding = 8.dp,
                    bottomPadding = 24.dp + contentBottomPadding,
                ),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
        ) {
            if (tracks.isEmpty()) {
                item(key = "empty") {
                    MessageCard(
                        title = "暂无已缓存歌曲",
                        body = "播放过的歌曲会自动缓存到本地",
                        actionLabel = "刷新",
                        onAction = controller::refreshCachedTracks,
                    )
                }
            } else {
                item(key = "actions") {
                    CollectionActionRow(
                        tracks = tracks,
                        currentTrackId = state.currentTrack?.id,
                        isPlaying = state.isPlaying,
                        shuffleEnabled = state.shuffleEnabled,
                        source = source,
                        controller = controller,
                    )
                }
                itemsIndexed(
                    items = tracks,
                    key = { index, track -> "cached-${track.id}-$index" },
                ) { index, track ->
                    CollectionTrackRow(
                        track = track,
                        active = state.currentTrack?.id == track.id,
                        isPlaying = state.isPlaying,
                        showDivider = index < tracks.lastIndex,
                        onPlay = { controller.playTrack(track, tracks, source = source) },
                        onToggleStar = { controller.toggleTrackStar(track) },
                        onMore = { controller.openTrackActions(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionActionRow(
    tracks: List<Track>,
    currentTrackId: String?,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    source: PlaybackSource,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = currentTrackId != null && tracks.any { it.id == currentTrackId }
    val playingHere = isActive && isPlaying
    val totalDuration = tracks.sumOf { it.durationSeconds }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "共 ${tracks.size} 首",
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            if (totalDuration > 0) {
                Text(
                    text = formatTotalDuration(totalDuration),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = tracks.isNotEmpty(),
                    role = Role.Button,
                    onClick = {
                        if (isActive) {
                            controller.toggleShuffle()
                        } else if (tracks.isNotEmpty()) {
                            if (!shuffleEnabled) controller.toggleShuffle()
                            controller.playTrack(tracks.random(), tracks, source = source)
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = KaoriIcons.Shuffle,
                    contentDescription = "随机播放",
                    tint = if (shuffleEnabled) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                if (shuffleEnabled) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(scheme.primary, CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        ScreenCircularPlayButton(
            isPlaying = playingHere,
            enabled = tracks.isNotEmpty(),
            onClick = {
                if (isActive) {
                    controller.togglePlayback()
                } else {
                    val first = tracks.firstOrNull() ?: return@ScreenCircularPlayButton
                    controller.playTrack(first, tracks, source = source)
                }
            },
        )
    }
}

@Composable
private fun CollectionTrackRow(
    track: Track,
    active: Boolean,
    isPlaying: Boolean,
    showDivider: Boolean,
    onPlay: () -> Unit,
    onToggleStar: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    TrackRow(
        track = track,
        active = active,
        isPlaying = isPlaying,
        showArtwork = true,
        showDuration = false,
        showDivider = showDivider,
        onClick = onPlay,
        trailing = {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleStar),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                    contentDescription = if (track.starred) "取消收藏" else "收藏歌曲",
                    tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.MoreHoriz,
                    contentDescription = "更多操作",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    )
}
