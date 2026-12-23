package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriDemoData
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.icons.KaoriIcons

@Suppress("DEPRECATION")
@Composable
fun SearchScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val query = state.searchQuery
    val trimmed = query.trim()
    val result = state.searchResult
    val genres = when {
        state.libraryGenres.isNotEmpty() -> state.libraryGenres.map { it.name }
        state.hasActiveServer -> emptyList()
        else -> KaoriDemoData.genres
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Text(
                text = "搜索",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = "通过 search3 在 Navidrome 中检索歌曲、专辑与艺术家。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(AppSurfaces.insetContainerColor)
                .border(
                    width = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(22.dp),
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = KaoriIcons.Search,
                contentDescription = null,
                tint = if (trimmed.isEmpty()) scheme.onSurfaceVariant else scheme.primary,
                modifier = Modifier.size(21.dp),
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = { raw ->
                    controller.setSearchQuery(raw.filterNot { it == '\r' || it == '\n' })
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索歌曲、艺人或专辑",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { controller.setSearchQuery("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Close,
                        contentDescription = "清空搜索",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (genres.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                genres.forEach { genre ->
                    AccentChip(
                        label = genre,
                        selected = trimmed.equals(genre, ignoreCase = true),
                        onClick = { controller.setSearchQuery(genre) },
                    )
                }
            }
        }

        when {
            !state.hasActiveServer -> {
                MessageCard(
                    title = "连接服务器后开始搜索",
                    body = "搜索依赖 OpenSubsonic 的 search3 接口，请先在设置中配置并启用一台服务器。",
                    actionLabel = "前往设置",
                    onAction = { controller.selectTab(KaoriTab.Settings) },
                )
            }

            trimmed.isEmpty() -> {
                SectionHeader(
                    title = "不妨试试",
                    subtitle = "点击上方流派标签，或输入歌曲、专辑与艺术家名称",
                )
                MessageCard(
                    title = "全局搜索",
                    body = "输入关键词后会自动防抖检索；结果包含匹配的歌曲、专辑与艺术家。",
                )
            }

            state.searchLoading -> {
                LoadingCard("正在搜索“$trimmed”…")
            }

            state.searchError != null -> {
                val credentialError = state.searchErrorIsCredential
                MessageCard(
                    title = if (credentialError) "凭据校验失败" else "搜索失败",
                    body = state.searchError,
                    actionLabel = if (credentialError) "前往设置" else "重试",
                    onAction = if (credentialError) {
                        { controller.selectTab(KaoriTab.Settings) }
                    } else {
                        { controller.setSearchQuery(query) }
                    },
                    isError = true,
                )
            }

            result.isEmpty -> {
                MessageCard(
                    title = "没有找到“$trimmed”",
                    body = "可以换一个关键词，或点击上方流派标签再试。",
                )
            }

            else -> {
                if (result.tracks.isNotEmpty()) {
                    SectionHeader(
                        title = "歌曲",
                        subtitle = "找到 ${result.tracks.size} 首匹配曲目",
                    )
                    KaoriCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        result.tracks.forEach { track ->
                            TrackRow(
                                track = track,
                                active = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                onClick = { controller.playTrack(track, result.tracks) },
                            )
                        }
                    }
                }

                if (result.albums.isNotEmpty()) {
                    SectionHeader(
                        title = "专辑",
                        subtitle = "找到 ${result.albums.size} 张匹配专辑",
                    )
                    SearchAlbumGrid(
                        albums = result.albums,
                        onAlbumClick = { controller.openAlbum(it.id) },
                    )
                }

                if (result.artists.isNotEmpty()) {
                    SectionHeader(
                        title = "艺术家",
                        subtitle = "找到 ${result.artists.size} 位匹配艺术家",
                    )
                    SearchArtistGrid(artists = result.artists)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun SearchAlbumGrid(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 680.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            albums.chunked(columns).forEach { rowAlbums ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowAlbums.forEach { album ->
                        AlbumCard(
                            album = album,
                            onClick = { onAlbumClick(album) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowAlbums.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchArtistGrid(
    artists: List<Artist>,
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 680.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            artists.chunked(columns).forEach { rowArtists ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowArtists.forEach { artist ->
                        KaoriCard(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(12.dp),
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ArtworkCover(
                                    artworkUrl = artist.artworkUrl,
                                    contentDescription = "${artist.name} 头像",
                                    size = 48.dp,
                                    cornerRadius = 24.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${artist.albumCount} 张专辑",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - rowArtists.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
