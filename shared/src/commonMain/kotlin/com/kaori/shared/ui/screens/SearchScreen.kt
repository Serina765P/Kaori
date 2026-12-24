package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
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
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.icons.KaoriIcons

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    focusRequest: Int = 0,
) {
    val focusRequester = remember { FocusRequester() }
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val query = state.searchQuery
    val trimmed = query.trim()
    val result = state.searchResult
    val creditMatches = state.creditSearchMatches
    val allTracks = result.tracks + creditMatches.map { it.track }
    val hasResults = !result.isEmpty || creditMatches.isNotEmpty()
    val genres = if (state.hasActiveServer) state.libraryGenres.map { it.name } else emptyList()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topBarState = scrollBehavior.state

    LaunchedEffect(focusRequest) {
        if (focusRequest > 0) {
            runCatching { focusRequester.requestFocus() }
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
        ) {
            item(key = "searchField") {
                SearchField(
                    query = query,
                    onQueryChange = controller::setSearchQuery,
                    onClear = { controller.setSearchQuery("") },
                    focusRequester = focusRequester,
                )
            }

            if (state.hasActiveServer && trimmed.isEmpty() && genres.isNotEmpty()) {
                item(key = "genres") {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(genres) { genre ->
                            AccentChip(
                                label = genre,
                                selected = trimmed.equals(genre, ignoreCase = true),
                                onClick = { controller.setSearchQuery(genre) },
                            )
                        }
                    }
                }
            }

            when {
                !state.hasActiveServer -> {
                    item(key = "unconnected") {
                        Box(modifier = Modifier.padding(top = 16.dp)) {
                            MessageCard(
                                title = "未连接服务器",
                                body = "",
                                actionLabel = "去设置",
                                onAction = { controller.selectTab(KaoriTab.Settings) },
                            )
                        }
                    }
                }

                trimmed.isEmpty() -> Unit

                state.searchLoading -> {
                    item(key = "loading") {
                        Box(modifier = Modifier.padding(top = 16.dp)) {
                            LoadingCard("正在搜索…")
                        }
                    }
                }

                state.searchError != null -> {
                    item(key = "error") {
                        Box(modifier = Modifier.padding(top = 16.dp)) {
                            val credentialError = state.searchErrorIsCredential
                            MessageCard(
                                title = if (credentialError) "账号验证失败" else "加载失败",
                                body = state.searchError,
                                actionLabel = if (credentialError) "去设置" else "重试",
                                onAction = if (credentialError) {
                                    { controller.selectTab(KaoriTab.Settings) }
                                } else {
                                    { controller.setSearchQuery(query) }
                                },
                                isError = true,
                            )
                        }
                    }
                }

                !hasResults -> {
                    item(key = "noResult") {
                        Box(modifier = Modifier.padding(top = 16.dp)) {
                            MessageCard(title = "没有找到“$trimmed”", body = "")
                        }
                    }
                }

                else -> {
                    if (result.tracks.isNotEmpty()) {
                        item(key = "tracksHeader") {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                SectionHeader(
                                    title = "歌曲 · ${result.tracks.size}",
                                )
                            }
                        }
                        itemsIndexed(
                            items = result.tracks,
                            key = { index, track -> "song-${track.id}-$index" },
                        ) { _, track ->
                            TrackRow(
                                track = track,
                                active = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                showDivider = true,
                                onClick = {
                                    controller.playTrack(
                                        track,
                                        allTracks,
                                        source = PlaybackSource(PlaybackSourceType.Search, trimmed, trimmed),
                                    )
                                },
                                trailing = {
                                    TrackMoreButton(onClick = { controller.openCredits(track) })
                                },
                            )
                        }
                    }

                    if (creditMatches.isNotEmpty()) {
                        item(key = "creditsHeader") {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                SectionHeader(
                                    title = "演职员参与 · ${creditMatches.size}",
                                )
                            }
                        }
                        itemsIndexed(
                            items = creditMatches,
                            key = { index, match -> "credit-${match.track.id}-$index" },
                        ) { _, match ->
                            val track = match.track
                            val roleLabels = creditRoleLabels(match.matchedRoles)
                            TrackRow(
                                track = track,
                                active = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                showDivider = true,
                                onClick = {
                                    controller.playTrack(
                                        track,
                                        allTracks,
                                        source = PlaybackSource(PlaybackSourceType.Search, trimmed, trimmed),
                                    )
                                },
                                trailing = {
                                    if (roleLabels.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            roleLabels.forEach { label ->
                                                Badge(text = label)
                                            }
                                        }
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    TrackMoreButton(onClick = { controller.openCredits(track) })
                                },
                            )
                        }
                    }

                    if (result.albums.isNotEmpty()) {
                        item(key = "albumsHeader") {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                SectionHeader(
                                    title = "专辑 · ${result.albums.size}",
                                )
                            }
                        }
                        item(key = "albumsGrid") {
                            Box(modifier = Modifier.padding(top = 8.dp)) {
                                SearchAlbumGrid(
                                    albums = result.albums,
                                    onAlbumClick = { controller.openAlbum(it.id) },
                                )
                            }
                        }
                    }

                    if (result.artists.isNotEmpty()) {
                        item(key = "artistsHeader") {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                SectionHeader(
                                    title = "艺人 · ${result.artists.size}",
                                )
                            }
                        }
                        item(key = "artistsGrid") {
                            Box(modifier = Modifier.padding(top = 8.dp)) {
                                SearchArtistGrid(artists = result.artists)
                            }
                        }
                    }
                }
            }
        }

        MainCollapsingTopBar(
            title = "搜索",
            state = topBarState,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart),
        )
    }
}

@Suppress("DEPRECATION")
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(shape)
            .background(AppSurfaces.insetContainerColor)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = KaoriIcons.Search,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = { raw -> onQueryChange(raw.filterNot { it == '\r' || it == '\n' }) },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "歌曲、艺人或专辑",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(24.dp)
                    .background(scheme.outlineVariant.copy(alpha = 0.55f)),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClear),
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
}

@Composable
private fun TrackMoreButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = KaoriIcons.MoreHoriz,
            contentDescription = "查看演职员",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun creditRoleLabels(roles: Set<String>): List<String> = buildList {
    if (ContributorIndex.ROLE_COMPOSER in roles) add("作曲")
    if (ContributorIndex.ROLE_LYRICIST in roles) add("作词")
    if (ContributorIndex.ROLE_ARRANGER in roles) add("编曲")
    if (ContributorIndex.ROLE_PERFORMER in roles) add("演唱")
    if (ContributorIndex.ROLE_IDOL in roles) add("歌手")
    if (ContributorIndex.ROLE_OTHER in roles) add("其他")
}

@Composable
private fun SearchAlbumGrid(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 640.dp) 4 else 2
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
        val columns = if (maxWidth >= 640.dp) 4 else 2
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
