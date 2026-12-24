package com.kaori.shared.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.kaoriVerticalScrollbar

private enum class HomeFilter(val label: String) {
    All("全部"),
    Albums("专辑"),
    Playlists("歌单"),
}

private data class QuickAccessItem(
    val key: String,
    val title: String,
    val artworkUrl: String?,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val feed = state.homeFeed
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topBarState = scrollBehavior.state
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val isRefreshing = state.homeLoading && !feed.isEmpty
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    var activeFilter by remember { mutableStateOf(HomeFilter.All) }

    val dedupedRecentTracks = remember(state.recentPlayedTracks) {
        val seen = HashSet<String>()
        state.recentPlayedTracks.filter { it.id.isNotBlank() && seen.add(it.id) }.take(20)
    }

    val quickItems = remember(
        state.hasActiveServer,
        activeFilter,
        feed.recentlyAdded,
        state.libraryPlaylists,
    ) {
        if (!state.hasActiveServer) {
            emptyList()
        } else {
            buildQuickAccessItems(
                filter = activeFilter,
                albums = feed.recentlyAdded,
                playlists = state.libraryPlaylists,
                onAlbumClick = { controller.openAlbum(it.id) },
                onPlaylistClick = { controller.openPlaylist(it.id) },
            )
        }
    }

    val homeList: @Composable () -> Unit = {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .kaoriVerticalScrollbar(
                    state = listState,
                    topPadding = MainTopBarExpandedHeight,
                    bottomPadding = 24.dp + contentBottomPadding,
                ),
            contentPadding = PaddingValues(
                top = MainTopBarExpandedHeight,
                bottom = 24.dp + contentBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (state.hasActiveServer) {
                item(key = "filterPills") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(HomeFilter.entries, key = { it.name }) { filter ->
                            AccentChip(
                                label = filter.label,
                                selected = filter == activeFilter,
                                onClick = { activeFilter = filter },
                            )
                        }
                    }
                }
            }

            if (quickItems.isNotEmpty()) {
                item(key = "quick-access") {
                    QuickAccessGrid(
                        items = quickItems,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            if (!state.hasActiveServer) {
                item(key = "unconnected") {
                    MessageCard(
                        title = "未连接服务器",
                        body = "先添加一台 Navidrome 服务器",
                        actionLabel = "去设置",
                        onAction = { controller.selectTab(KaoriTab.Settings) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            } else if (activeFilter == HomeFilter.Playlists) {
                if (state.libraryPlaylists.isEmpty()) {
                    item(key = "playlistsEmpty") {
                        MessageCard(
                            title = "暂无歌单",
                            body = "",
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                } else {
                    item(key = "playlistsShelf") {
                        PlaylistShelfSection(
                            title = "我的歌单",
                            playlists = state.libraryPlaylists,
                            onPlaylistClick = { controller.openPlaylist(it.id) },
                        )
                    }
                }
            } else {
                if (dedupedRecentTracks.isNotEmpty()) {
                    item(key = "recentPlayed") {
                        RecentTracksShelfSection(
                            title = "最近播放",
                            tracks = dedupedRecentTracks,
                            onTrackClick = { track ->
                                controller.playTrack(
                                    track,
                                    dedupedRecentTracks,
                                    source = PlaybackSource(
                                        PlaybackSourceType.Playlist,
                                        "recent",
                                        "最近播放",
                                        isCatalogEntry = false,
                                    ),
                                )
                            },
                        )
                    }
                }

                when {
                    state.homeError != null && feed.isEmpty -> {
                        item(key = "error") {
                            HomeErrorCard(
                                state = state,
                                onSettings = { controller.selectTab(KaoriTab.Settings) },
                                onRetry = controller::refreshHome,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    state.homeLoading && feed.isEmpty -> {
                        item(key = "loading") {
                            LoadingCard(
                                "正在载入…",
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    feed.isEmpty -> {
                        item(key = "empty") {
                            MessageCard(
                                title = "暂无专辑",
                                body = "",
                                actionLabel = "刷新",
                                onAction = controller::refreshHome,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    else -> {
                        if (feed.recentlyAdded.isNotEmpty()) {
                            item(key = "recent") {
                                AlbumShelfSection(
                                    title = "最近添加",
                                    albums = feed.recentlyAdded,
                                    onAlbumClick = { controller.openAlbum(it.id) },
                                    action = {
                                        AccentChip(
                                            label = "全部",
                                            selected = false,
                                            onClick = { controller.selectTab(KaoriTab.Library) },
                                        )
                                    },
                                )
                            }
                        }
                        if (feed.frequentlyPlayed.isNotEmpty()) {
                            item(key = "frequent") {
                                AlbumShelfSection(
                                    title = "常听专辑",
                                    albums = feed.frequentlyPlayed,
                                    onAlbumClick = { controller.openAlbum(it.id) },
                                )
                            }
                        }
                        if (feed.random.isNotEmpty()) {
                            item(key = "random") {
                                AlbumShelfSection(
                                    title = "随机推荐",
                                    albums = feed.random,
                                    onAlbumClick = { controller.openAlbum(it.id) },
                                    action = {
                                        AccentChip(
                                            label = "换一批",
                                            selected = false,
                                            onClick = controller::refreshHome,
                                        )
                                    },
                                )
                            }
                        }
                        if (state.homeError != null) {
                            item(key = "partialError") {
                                HomeErrorCard(
                                    state = state,
                                    onSettings = { controller.selectTab(KaoriTab.Settings) },
                                    onRetry = controller::refreshHome,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                        if (state.homeLoading) {
                            item(key = "refreshing") {
                                LoadingCard(
                                    "正在载入…",
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.hasActiveServer) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = controller::refreshHome,
                state = pullState,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .collapsingTopBarOffset { topBarState.heightOffset },
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = MainTopBarExpandedHeight),
                        containerColor = AppSurfaces.modalContainerColor,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
            ) {
                homeList()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .collapsingTopBarOffset { topBarState.heightOffset },
            ) {
                homeList()
            }
        }
        MainCollapsingTopBar(
            title = "主页",
            state = topBarState,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart),
        )
    }
}

private fun buildQuickAccessItems(
    filter: HomeFilter,
    albums: List<Album>,
    playlists: List<Playlist>,
    onAlbumClick: (Album) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
): List<QuickAccessItem> {
    val result = mutableListOf<QuickAccessItem>()
    if (filter == HomeFilter.All || filter == HomeFilter.Playlists) {
        val plLimit = if (filter == HomeFilter.Playlists) 8 else 2
        playlists.take(plLimit).forEach { playlist ->
            result += QuickAccessItem(
                key = "pl-${playlist.id}",
                title = playlist.name,
                artworkUrl = playlist.artworkUrl,
                onClick = { onPlaylistClick(playlist) },
            )
        }
    }
    if (filter == HomeFilter.All || filter == HomeFilter.Albums) {
        albums.take((8 - result.size).coerceAtLeast(0)).forEach { album ->
            result += QuickAccessItem(
                key = "al-${album.id}",
                title = album.name,
                artworkUrl = album.artworkUrl,
                onClick = { onAlbumClick(album) },
            )
        }
    }
    return if (result.size >= 4 && result.size % 2 != 0) result.dropLast(1) else result.take(8)
}

@Composable
private fun QuickAccessGrid(
    items: List<QuickAccessItem>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { item ->
                    QuickAccessTile(
                        item = item,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    item: QuickAccessItem,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = AppSurfaces.surfaceBorderColor
    val shape = RoundedCornerShape(8.dp)
    Surface(
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = item.onClick),
        shape = shape,
        color = AppSurfaces.cardContainerColor,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                artworkUrl = item.artworkUrl,
                contentDescription = "${item.title} 封面",
                size = 56.dp,
                cornerRadius = 0.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge.comfortableLineHeight(17.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RecentTracksShelfSection(
    title: String,
    tracks: List<Track>,
    onTrackClick: (Track) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tracks, key = { it.id }) { track ->
                Column(
                    modifier = Modifier
                        .width(136.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onTrackClick(track) }
                        .padding(bottom = 4.dp),
                ) {
                    ArtworkCover(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.title} 封面",
                        size = 136.dp,
                        cornerRadius = 10.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = track.title.ifBlank { "未命名曲目" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val artist = track.outerArtist
                    if (artist.isNotBlank()) {
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistShelfSection(
    title: String,
    playlists: List<Playlist>,
    onPlaylistClick: (Playlist) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Column(
                    modifier = Modifier
                        .width(156.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onPlaylistClick(playlist) }
                        .padding(bottom = 4.dp),
                ) {
                    ArtworkCover(
                        artworkUrl = playlist.artworkUrl,
                        contentDescription = "${playlist.name} 封面",
                        size = 156.dp,
                        cornerRadius = 10.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${playlist.songCount} 首",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeErrorCard(
    state: KaoriUiState,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val credentialError = state.homeErrorIsCredential
    MessageCard(
        title = if (credentialError) "账号验证失败" else "加载失败",
        body = state.homeError.orEmpty(),
        actionLabel = if (credentialError) "去设置" else "重试",
        onAction = if (credentialError) onSettings else onRetry,
        modifier = modifier,
        isError = true,
    )
}

@Composable
private fun AlbumShelfSection(
    title: String,
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = 16.dp),
            trailing = action,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    onClick = { onAlbumClick(album) },
                    modifier = Modifier.width(156.dp),
                )
            }
        }
    }
}
