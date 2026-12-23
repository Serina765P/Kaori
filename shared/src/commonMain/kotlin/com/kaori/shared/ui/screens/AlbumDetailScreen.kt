package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.formatTotalDuration
import com.kaori.shared.core.model.qualityBadges
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun AlbumDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val album = state.albumDetail
    val error = state.albumDetailError

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(AppSurfaces.insetContainerColor)
                    .clickable(onClick = controller::closeAlbum),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = scheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "专辑详情",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = album?.name ?: "正在载入…",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (album != null) {
                AccentChip(
                    label = if (album.starred) "已收藏" else "收藏",
                    selected = album.starred,
                    onClick = { controller.toggleAlbumStar(album) },
                )
            }
        }

        if (error != null) {
            val credentialError = state.albumDetailErrorIsCredential
            MessageCard(
                title = when {
                    credentialError -> "凭据校验失败"
                    album == null -> "无法打开专辑"
                    else -> "操作失败"
                },
                body = error,
                actionLabel = when {
                    credentialError -> "前往设置"
                    album == null -> "重试"
                    else -> "重新载入"
                },
                onAction = if (credentialError) {
                    {
                        controller.closeAlbum()
                        controller.selectTab(KaoriTab.Settings)
                    }
                } else {
                    {
                        val albumId = state.albumDetailId
                        if (albumId != null) controller.openAlbum(albumId)
                    }
                },
                isError = true,
            )
        }

        if (album == null) {
            if (state.albumDetailLoading) {
                LoadingCard("正在加载专辑详情…")
            }
        } else {
            AlbumHero(album = album)

            SectionHeader(
                title = "曲目",
                subtitle = "${album.tracks.size} 首 · ${formatTotalDuration(album.durationSeconds)}",
            )

            when {
                album.tracks.isEmpty() && state.albumDetailLoading -> {
                    LoadingCard("正在载入曲目列表…")
                }
                album.tracks.isEmpty() -> {
                    MessageCard(
                        title = "暂无曲目",
                        body = "服务器返回的专辑中没有歌曲条目。",
                    )
                }
                else -> {
                    val multiDisc = album.tracks.any { (it.discNumber ?: 1) > 1 }
                    KaoriCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        album.tracks.forEachIndexed { index, track ->
                            val disc = track.discNumber ?: 1
                            val number = track.trackNumber ?: (index + 1)
                            val indexLabel = if (multiDisc) "$disc-$number" else number.toString()
                            TrackRow(
                                track = track,
                                active = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                showArtwork = false,
                                indexLabel = indexLabel,
                                onClick = { controller.playTrack(track, album.tracks) },
                                trailing = {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable { controller.toggleTrackStar(track) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (track.starred) {
                                                KaoriIcons.Star
                                            } else {
                                                KaoriIcons.StarOutline
                                            },
                                            contentDescription = if (track.starred) "取消收藏" else "收藏歌曲",
                                            tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AlbumHero(album: Album) {
    val scheme = MaterialTheme.colorScheme
    val badges = qualityBadges(album.tracks)
    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkCover(
                artworkUrl = album.artworkUrl,
                contentDescription = "${album.name} 封面",
                size = 124.dp,
                cornerRadius = 24.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name.ifBlank { "未命名专辑" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artist.ifBlank { "未知艺术家" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val meta = listOfNotNull(
                    album.year?.toString(),
                    album.genre,
                    "${album.songCount} 首",
                ).joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (badges.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        badges.forEach { badge ->
                            Badge(
                                text = badge,
                                containerColor = scheme.secondaryContainer,
                                color = scheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
