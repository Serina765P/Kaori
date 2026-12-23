package com.kaori.shared.ui.screens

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Track
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkTile
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.icons.KaoriIcons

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
