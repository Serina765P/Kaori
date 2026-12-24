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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.ArtworkTile
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.icons.KaoriIcons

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
    val current = state.currentTrack
    val feed = state.homeFeed
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topBarState = scrollBehavior.state
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val quickItems = remember(state.hasActiveServer, feed.recentlyAdded, state.libraryPlaylists) {
        if (!state.hasActiveServer) {
            emptyList()
        } else {
            buildQuickAccessItems(
                albums = feed.recentlyAdded,
                playlists = state.libraryPlaylists,
                onAlbumClick = { controller.openAlbum(it.id) },
                onPlaylistClick = { controller.openPlaylist(it.id) },
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .collapsingTopBarOffset { topBarState.heightOffset }
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = MainTopBarExpandedHeight,
                bottom = 24.dp + contentBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (quickItems.isNotEmpty()) {
                item(key = "quick-access") {
                    QuickAccessGrid(items = quickItems)
                }
            }

            if (current != null) {
                item(key = "continue") {
                    ContinueListeningCard(
                        state = state,
                        current = current,
                        onPlayToggle = controller::togglePlayback,
                        onQueueToggle = controller::toggleQueue,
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
                    )
                }
            } else {
                when {
                    state.homeError != null && feed.isEmpty -> {
                        item(key = "error") {
                            HomeErrorCard(
                                state = state,
                                onSettings = { controller.selectTab(KaoriTab.Settings) },
                                onRetry = controller::refreshHome,
                            )
                        }
                    }

                    state.homeLoading && feed.isEmpty -> {
                        item(key = "loading") {
                            LoadingCard("正在载入…")
                        }
                    }

                    feed.isEmpty -> {
                        item(key = "empty") {
                            MessageCard(
                                title = "暂无专辑",
                                body = "",
                                actionLabel = "刷新",
                                onAction = controller::refreshHome,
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
                                )
                            }
                        }
                        if (state.homeLoading) {
                            item(key = "refreshing") {
                                LoadingCard("正在载入…")
                            }
                        }
                    }
                }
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
    albums: List<Album>,
    playlists: List<Playlist>,
    onAlbumClick: (Album) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
): List<QuickAccessItem> {
    val result = mutableListOf<QuickAccessItem>()
    playlists.take(2).forEach { playlist ->
        result += QuickAccessItem(
            key = "pl-${playlist.id}",
            title = playlist.name,
            artworkUrl = playlist.artworkUrl,
            onClick = { onPlaylistClick(playlist) },
        )
    }
    albums.take(8 - result.size).forEach { album ->
        result += QuickAccessItem(
            key = "al-${album.id}",
            title = album.name,
            artworkUrl = album.artworkUrl,
            onClick = { onAlbumClick(album) },
        )
    }
    return if (result.size >= 4 && result.size % 2 != 0) result.dropLast(1) else result.take(8)
}

@Composable
private fun QuickAccessGrid(items: List<QuickAccessItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    val shape = RoundedCornerShape(10.dp)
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
            modifier = Modifier.fillMaxSize().padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                artworkUrl = item.artworkUrl,
                contentDescription = "${item.title} 封面",
                size = 56.dp,
                cornerRadius = 0.dp,
            )
            Spacer(Modifier.width(10.dp))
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
private fun ContinueListeningCard(
    state: KaoriUiState,
    current: Track,
    onPlayToggle: () -> Unit,
    onQueueToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkTile(
                track = current,
                size = 76.dp,
                cornerRadius = 16.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "继续聆听",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = current.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrimaryButton(
                        text = if (state.isPlaying) "暂停" else "播放",
                        onClick = onPlayToggle,
                        leadingIcon = {
                            Icon(
                                imageVector = if (state.isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                                contentDescription = null,
                                tint = AppAccents.onFill,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    AccentChip(
                        label = "队列",
                        selected = state.queueOpen,
                        onClick = onQueueToggle,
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
) {
    val credentialError = state.homeErrorIsCredential
    MessageCard(
        title = if (credentialError) "账号验证失败" else "加载失败",
        body = state.homeError.orEmpty(),
        actionLabel = if (credentialError) "去设置" else "重试",
        onAction = if (credentialError) onSettings else onRetry,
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
            trailing = action,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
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
