package com.kaori.shared.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.AlbumDiscSection
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.model.formatTotalDuration
import com.kaori.shared.core.model.qualityBadges
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.SubpageScaffold
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun AlbumDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val album = state.albumDetail
    val error = state.albumDetailError
    val contentBottomPadding = LocalKaoriContentBottomPadding.current

    SubpageScaffold(
        title = "专辑",
        onBack = controller::closeAlbum,
        actions = {
            if (album != null) {
                TextButton(
                    onClick = { controller.toggleAlbumStar(album) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (album.starred) scheme.primary else scheme.onSurfaceVariant,
                    ),
                ) {
                    Icon(
                        imageVector = if (album.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (album.starred) "已收藏" else "收藏",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
        ) {
            if (error != null) {
                item(key = "error") {
                    Column {
                        val credentialError = state.albumDetailErrorIsCredential
                        MessageCard(
                            title = if (credentialError) "账号验证失败" else "加载失败",
                            body = error,
                            actionLabel = if (credentialError) "去设置" else "重试",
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
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }

            if (album == null) {
                if (error == null) {
                    item(key = "loading") {
                        LoadingCard("正在载入…")
                    }
                }
            } else {
                item(key = "hero") {
                    AlbumHero(album = album)
                }
                item(key = "tracksHeader") {
                    Box(modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) {
                        SectionHeader(
                            title = "曲目",
                            subtitle = "${album.tracks.size} 首 · ${formatTotalDuration(album.durationSeconds)}",
                        )
                    }
                }
                when {
                    album.tracks.isEmpty() && state.albumDetailLoading -> {
                        item(key = "tracksLoading") {
                            LoadingCard("正在载入…")
                        }
                    }

                    album.tracks.isEmpty() -> {
                        item(key = "tracksEmpty") {
                            MessageCard(title = "暂无曲目", body = "")
                        }
                    }

                    else -> {
                        val source = PlaybackSource(PlaybackSourceType.Album, album.id, album.name)
                        val multiDisc = album.isMultiDisc
                        val sections = album.discSections()
                        if (multiDisc) {
                            sections.forEach { section ->
                                item(key = "disc-${section.discNumber}") {
                                    DiscHeader(
                                        section = section,
                                        onPlay = {
                                            val first = section.tracks.firstOrNull()
                                            if (first != null) {
                                                controller.playTrack(first, section.tracks, source = source)
                                            }
                                        },
                                    )
                                }
                                itemsIndexed(
                                    items = section.tracks,
                                    key = { index, track -> "d${section.discNumber}-${track.id}-$index" },
                                ) { index, track ->
                                    val number = track.trackNumber ?: (index + 1)
                                    AlbumTrackRow(
                                        track = track,
                                        indexLabel = number.toString().padStart(2, '0'),
                                        state = state,
                                        controller = controller,
                                        queueContext = album.tracks,
                                        source = source,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = album.tracks,
                                key = { index, track -> "${track.id}-$index" },
                            ) { index, track ->
                                val number = track.trackNumber ?: (index + 1)
                                AlbumTrackRow(
                                    track = track,
                                    indexLabel = number.toString().padStart(2, '0'),
                                    state = state,
                                    controller = controller,
                                    queueContext = album.tracks,
                                    source = source,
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
private fun DiscHeader(
    section: AlbumDiscSection,
    onPlay: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!section.artworkUrl.isNullOrBlank()) {
            ArtworkCover(
                artworkUrl = section.artworkUrl,
                contentDescription = "${section.title} 封面",
                size = 44.dp,
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${section.tracks.size} 首",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        AccentChip(
            label = "播放本碟",
            selected = false,
            onClick = onPlay,
        )
    }
}

@Composable
private fun AlbumTrackRow(
    track: Track,
    indexLabel: String,
    state: KaoriUiState,
    controller: KaoriAppController,
    queueContext: List<Track>,
    source: PlaybackSource,
) {
    val scheme = MaterialTheme.colorScheme
    TrackRow(
        track = track,
        active = state.currentTrack?.id == track.id,
        isPlaying = state.isPlaying,
        showArtwork = false,
        indexLabel = indexLabel,
        showDivider = true,
        onClick = { controller.playTrack(track, queueContext, source = source) },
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
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { controller.openCredits(track) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.MoreHoriz,
                    contentDescription = "查看演职员",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    )
}

@Composable
private fun AlbumHero(
    album: Album,
) {
    val scheme = MaterialTheme.colorScheme
    val badges = qualityBadges(album.tracks)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ArtworkCover(
            artworkUrl = album.artworkUrl,
            contentDescription = "${album.name} 封面",
            size = 120.dp,
            cornerRadius = 16.dp,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name.ifBlank { "未命名专辑" },
                style = MaterialTheme.typography.titleLarge.comfortableLineHeight(30.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = album.artist.ifBlank { "未知艺人" },
                style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(21.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            val meta = listOfNotNull(
                album.year?.toString(),
                album.genre?.takeIf { it.isNotBlank() },
                "${album.songCount} 首",
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (badges.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(badges) { badge ->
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
