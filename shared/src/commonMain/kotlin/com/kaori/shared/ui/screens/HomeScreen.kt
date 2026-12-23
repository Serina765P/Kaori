package com.kaori.shared.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Album
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkTile
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun HomeScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val resolved = LocalKaoriResolvedTheme.current
    val scheme = MaterialTheme.colorScheme
    val current = state.currentTrack
    val feed = state.homeFeed
    val server = state.activeServer

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column {
            Text(
                text = "KAORI · ${resolved.palette.localizedName}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "晚上好",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = if (state.hasActiveServer) {
                    "正在浏览 ${server?.displayName ?: "Navidrome"} 的曲库。"
                } else {
                    "配置 Navidrome 后，这里会展示你的最近添加、常听与随机专辑。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (current != null) {
            KaoriCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtworkTile(
                        track = current,
                        size = 92.dp,
                        cornerRadius = 24.dp,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "继续聆听",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            text = current.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PrimaryButton(
                                text = if (state.isPlaying) "暂停" else "播放",
                                onClick = controller::togglePlayback,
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
                                label = if (state.queueOpen) "收起队列" else "队列 ${state.queue.size}",
                                selected = state.queueOpen,
                                onClick = controller::toggleQueue,
                            )
                        }
                    }
                }
            }
        }

        if (!state.hasActiveServer) {
            MessageCard(
                title = "连接你的 Navidrome",
                body = "在设置中添加服务器地址与凭据，支持用户名密码与 Navidrome API Key 两种认证方式。",
                actionLabel = "前往设置",
                onAction = { controller.selectTab(KaoriTab.Settings) },
            )
        } else {
            when {
                state.homeError != null && feed.isEmpty -> {
                    val credentialError = state.homeErrorIsCredential
                    MessageCard(
                        title = if (credentialError) "凭据校验失败" else "无法载入主页",
                        body = state.homeError,
                        actionLabel = if (credentialError) "前往设置" else "重试",
                        onAction = if (credentialError) {
                            { controller.selectTab(KaoriTab.Settings) }
                        } else {
                            controller::refreshHome
                        },
                        isError = true,
                    )
                }
                state.homeLoading && feed.isEmpty -> {
                    LoadingCard("正在从 ${server?.displayName ?: "Navidrome"} 载入专辑…")
                }
                feed.isEmpty -> {
                    MessageCard(
                        title = "曲库暂时为空",
                        body = "连接成功，但最近添加、常听与随机推荐没有返回专辑。",
                        actionLabel = "刷新",
                        onAction = controller::refreshHome,
                    )
                }
                else -> {
                    if (feed.recentlyAdded.isNotEmpty()) {
                        SectionHeader(
                            title = "最近添加",
                            subtitle = "来自 ${server?.displayName ?: "Navidrome"} 的新入库专辑",
                            trailing = {
                                AccentChip(
                                    label = "打开曲库",
                                    selected = false,
                                    onClick = { controller.selectTab(KaoriTab.Library) },
                                )
                            },
                        )
                        AlbumRow(
                            albums = feed.recentlyAdded,
                            onAlbumClick = { controller.openAlbum(it.id) },
                        )
                    }

                    if (feed.frequentlyPlayed.isNotEmpty()) {
                        SectionHeader(
                            title = "常听专辑",
                            subtitle = "播放次数最多的专辑",
                        )
                        AlbumRow(
                            albums = feed.frequentlyPlayed,
                            onAlbumClick = { controller.openAlbum(it.id) },
                        )
                    }

                    if (feed.random.isNotEmpty()) {
                        SectionHeader(
                            title = "随机推荐",
                            subtitle = "每次换一批，探索曲库里的其他角落",
                            trailing = {
                                AccentChip(
                                    label = "换一批",
                                    selected = false,
                                    onClick = controller::refreshHome,
                                )
                            },
                        )
                        AlbumRow(
                            albums = feed.random,
                            onAlbumClick = { controller.openAlbum(it.id) },
                        )
                    }

                    if (state.homeError != null) {
                        val credentialError = state.homeErrorIsCredential
                        MessageCard(
                            title = if (credentialError) "刷新失败 · 凭据校验失败" else "刷新失败",
                            body = state.homeError,
                            actionLabel = if (credentialError) "前往设置" else "重试",
                            onAction = if (credentialError) {
                                { controller.selectTab(KaoriTab.Settings) }
                            } else {
                                controller::refreshHome
                            },
                            isError = true,
                        )
                    }
                    if (state.homeLoading && !feed.isEmpty) {
                        LoadingCard("正在刷新专辑流…")
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AlbumRow(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        albums.forEach { album ->
            AlbumCard(
                album = album,
                onClick = { onAlbumClick(album) },
                modifier = Modifier.width(156.dp),
            )
        }
    }
}
