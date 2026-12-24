package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.SubpageScaffold
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.creditRoleLabels
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun ArtistDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val name = state.artistDetailName?.takeIf { it.isNotBlank() }
        ?: state.artistDetail?.name?.takeIf { it.isNotBlank() }
        ?: "艺人"
    val artist = state.artistDetail
    val albums = artist?.albums.orEmpty()
    val albumCount = maxOf(artist?.albumCount ?: 0, albums.size)
    val works = state.artistCreditWorks
    val error = state.artistDetailError
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val listState = rememberLazyListState()
    val source = PlaybackSource(
        type = PlaybackSourceType.Artist,
        id = state.artistDetailId?.takeIf { it.isNotBlank() } ?: name,
        title = name,
    )

    SubpageScaffold(
        title = "艺人",
        onBack = controller::closeArtist,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val columns = if (maxWidth >= 600.dp) 4 else 2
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
                if (error != null) {
                    item(key = "error") {
                        Column {
                            val credentialError = state.artistDetailErrorIsCredential
                            MessageCard(
                                title = if (credentialError) "账号验证失败" else "加载失败",
                                body = error,
                                actionLabel = if (credentialError) "去设置" else "重试",
                                onAction = if (credentialError) {
                                    {
                                        controller.closeArtist()
                                        controller.selectTab(KaoriTab.Settings)
                                    }
                                } else {
                                    { controller.openArtist(name, state.artistDetailId) }
                                },
                                isError = true,
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
                item(key = "hero") {
                    ArtistHero(
                        name = name,
                        artworkUrl = artist?.artworkUrl,
                        albumCount = albumCount,
                        workCount = works.size,
                    )
                }
                if (albums.isNotEmpty() || state.artistDetailLoading) {
                    item(key = "albumsHeader") {
                        Box(modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)) {
                            SectionHeader(title = "专辑")
                        }
                    }
                    if (albums.isEmpty() && state.artistDetailLoading) {
                        item(key = "albumsLoading") {
                            LoadingCard("正在载入…")
                        }
                    } else {
                        itemsIndexed(
                            items = albums.chunked(columns),
                            key = { index, row -> "albums-$index-${row.joinToString("|") { it.id }}" },
                        ) { _, row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                row.forEach { album ->
                                    AlbumCard(
                                        album = album,
                                        onClick = { controller.openAlbum(album.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(columns - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                if (works.isNotEmpty()) {
                    item(key = "worksHeader") {
                        Box(modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)) {
                            SectionHeader(title = "参与作品")
                        }
                    }
                    val queueContext = works.map { it.track }
                    itemsIndexed(
                        items = works,
                        key = { index, match -> "work-${match.track.id}-$index" },
                    ) { _, match ->
                        ArtistWorkRow(
                            track = match.track,
                            roleLabels = creditRoleLabels(match.matchedRoles),
                            active = state.currentTrack?.id == match.track.id,
                            isPlaying = state.isPlaying,
                            onPlay = { controller.playTrack(match.track, queueContext, source = source) },
                            onMore = { controller.openTrackActions(match.track) },
                        )
                    }
                }
                if (albums.isEmpty() && works.isEmpty() && !state.artistDetailLoading && error == null) {
                    item(key = "emptyArtist") {
                        Box(modifier = Modifier.padding(top = 18.dp)) {
                            MessageCard(title = "暂无作品", body = "")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistHero(
    name: String,
    artworkUrl: String?,
    albumCount: Int,
    workCount: Int,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            ArtworkCover(
                artworkUrl = artworkUrl,
                contentDescription = "$name 头像",
                size = 96.dp,
                cornerRadius = 48.dp,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(AppAccents.fill, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.trim().take(1).ifEmpty { "艺" },
                    style = MaterialTheme.typography.headlineMedium.comfortableLineHeight(34.sp),
                    fontWeight = FontWeight.Bold,
                    color = AppAccents.onFill,
                )
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge.comfortableLineHeight(30.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "$albumCount 张专辑 · $workCount 首参与作品",
                style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(21.sp),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ArtistWorkRow(
    track: Track,
    roleLabels: List<String>,
    active: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val subtitleText = buildList {
        val artist = track.outerArtist.trim()
        if (artist.isNotEmpty()) add(artist)
        roleLabels.forEach { label ->
            val trimmed = label.trim()
            if (trimmed.isNotEmpty()) add(trimmed)
        }
    }.joinToString(" · ")
    TrackRow(
        track = track,
        active = active,
        isPlaying = isPlaying,
        showDivider = true,
        subtitleOverride = subtitleText,
        onClick = onPlay,
        trailing = {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMore),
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
