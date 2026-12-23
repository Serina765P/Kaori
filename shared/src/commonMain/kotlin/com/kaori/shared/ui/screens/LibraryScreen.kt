package com.kaori.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.state.LibrarySection
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.KaoriSegmentedControl
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader

@Composable
fun LibraryScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val section = state.librarySection

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "曲库",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Badge(text = if (state.hasActiveServer) "已连接" else "未连接")
            }
            Text(
                text = if (state.hasActiveServer) {
                    "通过 ID3 标签浏览 ${state.activeServer?.displayName ?: "Navidrome"} 的专辑、艺人、歌单与流派。"
                } else {
                    "连接 Navidrome 后，这里会按专辑、艺人、歌单与流派展示你的曲库。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (!state.hasActiveServer) {
            MessageCard(
                title = "尚未配置服务器",
                body = "先添加一台 Navidrome 服务器，曲库会通过 getAlbumList2、getArtists 等 ID3 接口加载。",
                actionLabel = "前往设置",
                onAction = { controller.selectTab(KaoriTab.Settings) },
            )
            Spacer(Modifier.height(4.dp))
            return@Column
        }

        KaoriSegmentedControl(
            options = LibrarySection.entries,
            selected = section,
            label = { it.label },
            onSelect = controller::selectLibrarySection,
        )

        SectionHeader(
            title = section.label,
            subtitle = sectionSubtitle(state, section),
            trailing = {
                AccentChip(
                    label = "刷新",
                    selected = false,
                    onClick = { controller.refreshLibrarySection(section) },
                )
            },
        )

        val loading = section in state.loadingLibrarySections
        val error = state.libraryError

        if (error != null) {
            val credentialError = state.libraryErrorIsCredential
            MessageCard(
                title = if (credentialError) "凭据校验失败" else "加载${section.label}失败",
                body = error,
                actionLabel = if (credentialError) "前往设置" else "重试",
                onAction = if (credentialError) {
                    { controller.selectTab(KaoriTab.Settings) }
                } else {
                    { controller.refreshLibrarySection(section) }
                },
                isError = true,
            )
        }

        when (section) {
            LibrarySection.Albums -> {
                if (loading && state.libraryAlbums.isEmpty()) {
                    LoadingCard("正在加载专辑列表…")
                } else if (state.libraryAlbums.isEmpty()) {
                    MessageCard("暂无专辑", "服务器没有返回任何专辑。")
                } else {
                    AlbumGrid(
                        albums = state.libraryAlbums,
                        onAlbumClick = { controller.openAlbum(it.id) },
                    )
                }
            }
            LibrarySection.Artists -> {
                if (loading && state.libraryArtists.isEmpty()) {
                    LoadingCard("正在加载艺术家列表…")
                } else if (state.libraryArtists.isEmpty()) {
                    MessageCard("暂无艺术家", "服务器没有返回任何 ID3 艺术家。")
                } else {
                    ArtistGrid(artists = state.libraryArtists)
                }
            }
            LibrarySection.Playlists -> {
                if (loading && state.libraryPlaylists.isEmpty()) {
                    LoadingCard("正在加载歌单列表…")
                } else if (state.libraryPlaylists.isEmpty()) {
                    MessageCard("暂无歌单", "当前账号下还没有可用歌单。")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.libraryPlaylists.forEach { playlist ->
                            PlaylistCard(playlist = playlist)
                        }
                    }
                }
            }
            LibrarySection.Genres -> {
                if (loading && state.libraryGenres.isEmpty()) {
                    LoadingCard("正在加载流派列表…")
                } else if (state.libraryGenres.isEmpty()) {
                    MessageCard("暂无流派", "服务器没有返回任何流派信息。")
                } else {
                    GenreGrid(genres = state.libraryGenres)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun sectionSubtitle(state: KaoriUiState, section: LibrarySection): String = when (section) {
    LibrarySection.Albums -> "共 ${state.libraryAlbums.size} 张专辑 · getAlbumList2(alphabeticalByName)"
    LibrarySection.Artists -> "共 ${state.libraryArtists.size} 位艺术家 · getArtists"
    LibrarySection.Playlists -> "共 ${state.libraryPlaylists.size} 个歌单 · getPlaylists"
    LibrarySection.Genres -> "共 ${state.libraryGenres.size} 个流派 · getGenres"
}

@Composable
private fun AlbumGrid(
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
private fun ArtistGrid(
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
                            contentPadding = PaddingValues(14.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ArtworkCover(
                                    artworkUrl = artist.artworkUrl,
                                    contentDescription = "${artist.name} 头像",
                                    size = 76.dp,
                                    cornerRadius = 38.dp,
                                )
                                Spacer(Modifier.height(10.dp))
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
                                    modifier = Modifier.padding(top = 2.dp),
                                )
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

@Composable
private fun PlaylistCard(
    playlist: Playlist,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkCover(
                artworkUrl = playlist.artworkUrl,
                contentDescription = "${playlist.name} 封面",
                size = 64.dp,
                cornerRadius = 18.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (playlist.isPublic) {
                        Spacer(Modifier.width(8.dp))
                        Badge(text = "公开")
                    }
                }
                val meta = listOfNotNull(
                    playlist.owner,
                    playlist.comment,
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = "${playlist.songCount} 首 · ${playlist.durationLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun GenreGrid(
    genres: List<Genre>,
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 680.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            genres.chunked(columns).forEach { rowGenres ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowGenres.forEach { genre ->
                        KaoriCard(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(14.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                        ) {
                            Text(
                                text = genre.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${genre.songCount} 首 · ${genre.albumCount} 张专辑",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    repeat(columns - rowGenres.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
