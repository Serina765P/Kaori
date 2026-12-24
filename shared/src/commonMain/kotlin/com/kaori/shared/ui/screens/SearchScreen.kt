package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.db.SearchHistoryEntry
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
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
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.creditRoleLabels
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

private enum class SearchCategoryFilter(val label: String) {
    All("全部"),
    Tracks("歌曲"),
    Albums("专辑"),
    Artists("艺人"),
    Playlists("歌单"),
    Credits("演职员"),
}

private data class SearchSuggestion(
    val text: String,
    val fromHistory: Boolean,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    focusRequest: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val query = state.searchQuery
    val trimmed = query.trim()
    val result = state.searchResult
    val creditMatches = state.creditSearchMatches
    val matchedPlaylists = remember(state.libraryPlaylists, trimmed) {
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            state.libraryPlaylists.filter {
                it.name.contains(trimmed, ignoreCase = true) ||
                    it.owner?.contains(trimmed, ignoreCase = true) == true
            }
        }
    }
    val allPlayableTracks = remember(result.tracks, creditMatches) {
        result.tracks + creditMatches.map { it.track }
    }
    val hasResults = !result.isEmpty || creditMatches.isNotEmpty() || matchedPlaylists.isNotEmpty()
    val genres = if (state.hasActiveServer) state.libraryGenres.map { it.name } else emptyList()

    var submitted by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(SearchCategoryFilter.All) }

    LaunchedEffect(trimmed) {
        if (trimmed.isEmpty()) {
            submitted = false
            activeFilter = SearchCategoryFilter.All
        }
    }
    LaunchedEffect(focusRequest) {
        if (focusRequest > 0) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val coverUrlLookup = remember(
        state.libraryAlbums,
        state.libraryArtists,
        state.libraryPlaylists,
        state.recentPlayedTracks,
        state.starredTracks,
        state.cachedTracks,
        state.homeFeed,
        result,
    ) {
        buildCoverUrlLookup(state)
    }

    val suggestions = remember(
        trimmed,
        state.searchHistory,
        state.libraryArtists,
        state.libraryAlbums,
        result.tracks,
    ) {
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            buildSearchSuggestions(
                query = trimmed,
                history = state.searchHistory,
                artists = state.libraryArtists,
                albums = state.libraryAlbums,
                tracks = result.tracks,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppSurfaces.pageContainerColor),
    ) {
        // Crisp pinned top search bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 8.dp),
        ) {
            SearchPillField(
                query = query,
                onQueryChange = { next ->
                    submitted = false
                    controller.setSearchQuery(next)
                },
                onSubmit = {
                    val value = query.trim()
                    if (value.isNotEmpty()) {
                        submitted = true
                        controller.recordSearch(value)
                    }
                },
                onClear = {
                    submitted = false
                    controller.setSearchQuery("")
                },
                focusRequester = focusRequester,
            )
        }

        if (!state.hasActiveServer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                MessageCard(
                    title = "未连接服务器",
                    body = "",
                    actionLabel = "去设置",
                    onAction = { controller.selectTab(KaoriTab.Settings) },
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .kaoriVerticalScrollbar(
                        state = listState,
                        topPadding = 4.dp,
                        bottomPadding = 24.dp + contentBottomPadding,
                    ),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = 24.dp + contentBottomPadding,
                ),
            ) {
                when {
                    // STATE 1: Empty query -> Recent searches + optional genres
                    trimmed.isEmpty() -> {
                        if (state.searchHistory.isNotEmpty()) {
                            item(key = "historyHeader") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "最近搜索",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = controller::clearSearchHistory) {
                                        Text(
                                            text = "清空历史",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            itemsIndexed(
                                items = state.searchHistory,
                                key = { index, entry ->
                                    "hist-${entry.itemType}-${entry.itemId}-${entry.query}-$index"
                                },
                            ) { _, entry ->
                                SearchHistoryRow(
                                    entry = entry,
                                    artworkUrl = coverUrlLookup.resolve(entry),
                                    onClick = {
                                        controller.recordSearch(
                                            query = entry.query,
                                            itemType = entry.itemType,
                                            itemId = entry.itemId,
                                            subtitle = entry.subtitle,
                                            coverArtId = entry.coverArtId,
                                        )
                                        when (entry.itemType) {
                                            SearchHistoryEntry.TYPE_ARTIST,
                                            SearchHistoryEntry.TYPE_PERSON,
                                            -> controller.openArtist(
                                                entry.query,
                                                entry.itemId.takeIf { it.isNotBlank() },
                                            )
                                            SearchHistoryEntry.TYPE_ALBUM -> {
                                                if (entry.itemId.isNotBlank()) {
                                                    controller.openAlbum(entry.itemId)
                                                } else {
                                                    submitted = true
                                                    controller.setSearchQuery(entry.query)
                                                }
                                            }
                                            else -> {
                                                submitted = true
                                                controller.setSearchQuery(entry.query)
                                            }
                                        }
                                    },
                                    onDelete = { controller.deleteSearchHistory(entry) },
                                )
                            }
                        }

                        if (genres.isNotEmpty()) {
                            item(key = "genres") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (state.searchHistory.isEmpty()) 8.dp else 18.dp),
                                ) {
                                    Text(
                                        text = "流派",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(genres, key = { it }) { genre ->
                                            AccentChip(
                                                label = genre,
                                                selected = false,
                                                onClick = {
                                                    submitted = true
                                                    controller.recordSearch(genre)
                                                    controller.setSearchQuery(genre)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.searchHistory.isEmpty() && genres.isEmpty()) {
                            item(key = "emptyHint") {
                                Text(
                                    text = "输入歌曲、艺人、专辑或演职员开始搜索",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                                )
                            }
                        }
                    }

                    // STATE 2: Typing / live suggestions + instant matching songs
                    !submitted -> {
                        itemsIndexed(
                            items = suggestions,
                            key = { index, s -> "sug-${s.fromHistory}-${s.text}-$index" },
                        ) { _, suggestion ->
                            SearchSuggestionRow(
                                suggestion = suggestion,
                                onSelect = {
                                    submitted = true
                                    controller.recordSearch(suggestion.text)
                                    controller.setSearchQuery(suggestion.text)
                                },
                                onFill = {
                                    submitted = false
                                    controller.setSearchQuery(suggestion.text)
                                },
                            )
                        }

                        val instantTracks = (result.tracks + creditMatches.map { it.track }).take(6)
                        if (instantTracks.isNotEmpty()) {
                            item(key = "instantSpacer") { Spacer(Modifier.height(6.dp)) }
                            itemsIndexed(
                                items = instantTracks,
                                key = { index, track -> "inst-${track.id}-$index" },
                            ) { _, track ->
                                SearchFlatTrackRow(
                                    track = track,
                                    subtitle = buildTrackSearchSubtitle("歌曲", track.outerArtist),
                                    active = state.currentTrack?.id == track.id,
                                    isPlaying = state.isPlaying,
                                    onClick = {
                                        controller.recordSearch(
                                            query = track.title,
                                            itemType = SearchHistoryEntry.TYPE_TRACK,
                                            itemId = track.id,
                                            subtitle = track.outerArtist,
                                            coverArtId = track.coverArtId,
                                        )
                                        controller.playTrack(
                                            track,
                                            allPlayableTracks,
                                            source = PlaybackSource(PlaybackSourceType.Search, trimmed, trimmed),
                                        )
                                    },
                                    onToggleStar = { controller.toggleTrackStar(track) },
                                    onMore = { controller.openTrackActions(track) },
                                )
                            }
                        } else if (state.searchLoading) {
                            item(key = "typingLoading") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LoadingIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = scheme.primary,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "正在搜索…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        item(key = "viewAll") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        submitted = true
                                        controller.recordSearch(trimmed)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = KaoriIcons.Search,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "查看“$trimmed”的全部结果",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // STATE 3: Submitted results with category filter pills & flat rows
                    else -> {
                        item(key = "categoryChips") {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(SearchCategoryFilter.entries, key = { it.name }) { category ->
                                    AccentChip(
                                        label = category.label,
                                        selected = category == activeFilter,
                                        onClick = { activeFilter = category },
                                    )
                                }
                            }
                        }

                        when {
                            state.searchLoading -> {
                                item(key = "loading") {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        LoadingCard("正在搜索…")
                                    }
                                }
                            }

                            state.searchError != null -> {
                                item(key = "error") {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        MessageCard(title = "没有找到“$trimmed”", body = "")
                                    }
                                }
                            }

                            else -> {
                                val showTracks = activeFilter == SearchCategoryFilter.All || activeFilter == SearchCategoryFilter.Tracks
                                val showAlbums = activeFilter == SearchCategoryFilter.All || activeFilter == SearchCategoryFilter.Albums
                                val showArtists = activeFilter == SearchCategoryFilter.All || activeFilter == SearchCategoryFilter.Artists
                                val showPlaylists = activeFilter == SearchCategoryFilter.All || activeFilter == SearchCategoryFilter.Playlists
                                val showCredits = activeFilter == SearchCategoryFilter.All || activeFilter == SearchCategoryFilter.Credits

                                var renderedAny = false

                                if (showTracks && result.tracks.isNotEmpty()) {
                                    renderedAny = true
                                    itemsIndexed(
                                        items = result.tracks,
                                        key = { index, track -> "res-track-${track.id}-$index" },
                                    ) { _, track ->
                                        SearchFlatTrackRow(
                                            track = track,
                                            subtitle = buildTrackSearchSubtitle("歌曲", track.outerArtist),
                                            active = state.currentTrack?.id == track.id,
                                            isPlaying = state.isPlaying,
                                            onClick = {
                                                controller.recordSearch(
                                                    query = track.title,
                                                    itemType = SearchHistoryEntry.TYPE_TRACK,
                                                    itemId = track.id,
                                                    subtitle = track.outerArtist,
                                                    coverArtId = track.coverArtId,
                                                )
                                                controller.playTrack(
                                                    track,
                                                    allPlayableTracks,
                                                    source = PlaybackSource(PlaybackSourceType.Search, trimmed, trimmed),
                                                )
                                            },
                                            onToggleStar = { controller.toggleTrackStar(track) },
                                            onMore = { controller.openTrackActions(track) },
                                        )
                                    }
                                }

                                if (showArtists && result.artists.isNotEmpty()) {
                                    renderedAny = true
                                    itemsIndexed(
                                        items = result.artists,
                                        key = { index, artist -> "res-artist-${artist.id}-$index" },
                                    ) { _, artist ->
                                        SearchFlatArtistRow(
                                            artist = artist,
                                            onClick = {
                                                controller.recordSearch(
                                                    query = artist.name,
                                                    itemType = SearchHistoryEntry.TYPE_ARTIST,
                                                    itemId = artist.id,
                                                    subtitle = "",
                                                    coverArtId = artist.coverArtId,
                                                )
                                                controller.openArtist(artist.name, artist.id)
                                            },
                                        )
                                    }
                                }

                                if (showAlbums && result.albums.isNotEmpty()) {
                                    renderedAny = true
                                    itemsIndexed(
                                        items = result.albums,
                                        key = { index, album -> "res-album-${album.id}-$index" },
                                    ) { _, album ->
                                        SearchFlatAlbumRow(
                                            album = album,
                                            onClick = {
                                                controller.recordSearch(
                                                    query = album.name,
                                                    itemType = SearchHistoryEntry.TYPE_ALBUM,
                                                    itemId = album.id,
                                                    subtitle = album.artist,
                                                    coverArtId = album.coverArtId,
                                                )
                                                controller.openAlbum(album.id)
                                            },
                                        )
                                    }
                                }

                                if (showPlaylists && matchedPlaylists.isNotEmpty()) {
                                    renderedAny = true
                                    itemsIndexed(
                                        items = matchedPlaylists,
                                        key = { index, pl -> "res-pl-${pl.id}-$index" },
                                    ) { _, playlist ->
                                        SearchFlatPlaylistRow(
                                            playlist = playlist,
                                            onClick = {
                                                controller.recordSearch(playlist.name)
                                                controller.openPlaylist(playlist.id)
                                            },
                                        )
                                    }
                                }

                                if (showCredits && creditMatches.isNotEmpty()) {
                                    renderedAny = true
                                    itemsIndexed(
                                        items = creditMatches,
                                        key = { index, match -> "res-credit-${match.track.id}-$index" },
                                    ) { _, match ->
                                        val track = match.track
                                        val roles = creditRoleLabels(match.matchedRoles)
                                        val detail = buildList {
                                            add("演职员")
                                            track.outerArtist.trim().takeIf { it.isNotEmpty() }?.let(::add)
                                            if (roles.isNotEmpty()) add(roles.joinToString("/"))
                                        }.joinToString(" · ")
                                        SearchFlatTrackRow(
                                            track = track,
                                            subtitle = detail,
                                            active = state.currentTrack?.id == track.id,
                                            isPlaying = state.isPlaying,
                                            onClick = {
                                                controller.recordSearch(
                                                    query = track.title,
                                                    itemType = SearchHistoryEntry.TYPE_TRACK,
                                                    itemId = track.id,
                                                    subtitle = track.outerArtist,
                                                    coverArtId = track.coverArtId,
                                                )
                                                controller.playTrack(
                                                    track,
                                                    allPlayableTracks,
                                                    source = PlaybackSource(PlaybackSourceType.Search, trimmed, trimmed),
                                                )
                                            },
                                            onToggleStar = { controller.toggleTrackStar(track) },
                                            onMore = { controller.openTrackActions(track) },
                                        )
                                    }
                                }

                                if (!renderedAny) {
                                    item(key = "filteredEmpty") {
                                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                            MessageCard(title = "暂无${activeFilter.label}结果", body = "")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPillField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(AppSurfaces.insetContainerColor, shape)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = KaoriIcons.Search,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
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
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "想听什么？",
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
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClear),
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
private fun SearchHistoryRow(
    entry: SearchHistoryEntry,
    artworkUrl: String?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isCircle = entry.itemType == SearchHistoryEntry.TYPE_ARTIST ||
        entry.itemType == SearchHistoryEntry.TYPE_PERSON ||
        entry.itemType == SearchHistoryEntry.TYPE_QUERY
    val typeLabel = when (entry.itemType) {
        SearchHistoryEntry.TYPE_ARTIST -> "艺人"
        SearchHistoryEntry.TYPE_ALBUM -> "专辑"
        SearchHistoryEntry.TYPE_TRACK -> "歌曲"
        SearchHistoryEntry.TYPE_PERSON -> "演职员"
        else -> ""
    }
    val rawSubtitle = entry.subtitle.trim()
    val subtitle = when {
        rawSubtitle.isEmpty() || rawSubtitle.equals(typeLabel, ignoreCase = true) -> typeLabel
        typeLabel.isEmpty() -> rawSubtitle
        else -> "$typeLabel · $rawSubtitle"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            ArtworkCover(
                artworkUrl = artworkUrl,
                contentDescription = entry.query,
                size = 48.dp,
                cornerRadius = if (isCircle) 24.dp else 6.dp,
            )
        } else {
            val iconShape = if (isCircle) CircleShape else RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .background(AppSurfaces.insetActiveContainerColor, iconShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (entry.itemType) {
                        SearchHistoryEntry.TYPE_ARTIST, SearchHistoryEntry.TYPE_PERSON -> KaoriIcons.Artist
                        SearchHistoryEntry.TYPE_ALBUM -> KaoriIcons.Album
                        SearchHistoryEntry.TYPE_TRACK -> KaoriIcons.MusicNote
                        else -> KaoriIcons.History
                    },
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.query,
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = KaoriIcons.Close,
                contentDescription = "删除历史记录",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SearchSuggestionRow(
    suggestion: SearchSuggestion,
    onSelect: () -> Unit,
    onFill: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (suggestion.fromHistory) KaoriIcons.History else KaoriIcons.Search,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = suggestion.text,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onFill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ScreenIconNorthWest,
                contentDescription = "填入搜索框",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SearchFlatTrackRow(
    track: Track,
    subtitle: String,
    active: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            artworkUrl = track.artworkUrl,
            contentDescription = "${track.title} 封面",
            size = 48.dp,
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    Icon(
                        imageVector = if (isPlaying) KaoriIcons.GraphicEq else KaoriIcons.MusicNote,
                        contentDescription = if (isPlaying) "正在播放" else null,
                        tint = scheme.primary,
                        modifier = Modifier
                            .size(16.dp)
                            .padding(end = 4.dp),
                    )
                }
                Text(
                    text = track.title.ifBlank { "未命名曲目" },
                    style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) scheme.primary else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onToggleStar),
            contentAlignment = Alignment.Center,
        ) {
            if (track.starred) {
                Icon(
                    imageVector = ScreenIconCheckCircle,
                    contentDescription = "已收藏",
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .border(1.5.dp, scheme.onSurfaceVariant.copy(alpha = 0.72f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Add,
                        contentDescription = "收藏歌曲",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = KaoriIcons.MoreHoriz,
                contentDescription = "更多操作",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SearchFlatAlbumRow(
    album: Album,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val subtitle = listOfNotNull("专辑", album.artist.takeIf { it.isNotBlank() }).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            artworkUrl = album.artworkUrl,
            contentDescription = "${album.name} 封面",
            size = 48.dp,
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name.ifBlank { "未命名专辑" },
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

@Composable
private fun SearchFlatArtistRow(
    artist: Artist,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            artworkUrl = artist.artworkUrl,
            contentDescription = "${artist.name} 头像",
            size = 48.dp,
            cornerRadius = 24.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "艺人 · ${artist.albumCount} 张专辑",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

@Composable
private fun SearchFlatPlaylistRow(
    playlist: Playlist,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            artworkUrl = playlist.artworkUrl,
            contentDescription = "${playlist.name} 封面",
            size = 48.dp,
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "歌单 · ${playlist.songCount} 首",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

private fun buildTrackSearchSubtitle(typeLabel: String, artist: String): String =
    listOf(typeLabel, artist.trim()).filter { it.isNotEmpty() }.joinToString(" · ")

private class CoverUrlLookup(
    private val byCoverId: Map<String, String>,
    private val byArtistId: Map<String, String>,
    private val byArtistName: Map<String, String>,
    private val byAlbumId: Map<String, String>,
    private val byTrackId: Map<String, String>,
) {
    fun resolve(entry: SearchHistoryEntry): String? {
        entry.coverArtId?.takeIf { it.isNotBlank() }?.let { byCoverId[it] }?.let { return it }
        return when (entry.itemType) {
            SearchHistoryEntry.TYPE_ARTIST,
            SearchHistoryEntry.TYPE_PERSON,
            -> entry.itemId.takeIf { it.isNotBlank() }?.let { byArtistId[it] }
                ?: byArtistName[entry.query.trim().lowercase()]
            SearchHistoryEntry.TYPE_ALBUM -> entry.itemId.takeIf { it.isNotBlank() }?.let { byAlbumId[it] }
            SearchHistoryEntry.TYPE_TRACK -> entry.itemId.takeIf { it.isNotBlank() }?.let { byTrackId[it] }
            else -> null
        }
    }
}

private fun buildCoverUrlLookup(state: KaoriUiState): CoverUrlLookup {
    val byCoverId = HashMap<String, String>()
    val byArtistId = HashMap<String, String>()
    val byArtistName = HashMap<String, String>()
    val byAlbumId = HashMap<String, String>()
    val byTrackId = HashMap<String, String>()

    fun recordAlbum(album: Album) {
        val url = album.artworkUrl?.takeIf { it.isNotBlank() } ?: return
        byAlbumId[album.id] = url
        album.coverArtId?.takeIf { it.isNotBlank() }?.let { byCoverId[it] = url }
    }
    fun recordArtist(artist: Artist) {
        val url = artist.artworkUrl?.takeIf { it.isNotBlank() } ?: return
        byArtistId[artist.id] = url
        byArtistName[artist.name.trim().lowercase()] = url
        artist.coverArtId?.takeIf { it.isNotBlank() }?.let { byCoverId[it] = url }
    }
    fun recordTrack(track: Track) {
        val url = track.artworkUrl?.takeIf { it.isNotBlank() } ?: return
        byTrackId[track.id] = url
        track.coverArtId?.takeIf { it.isNotBlank() }?.let { byCoverId[it] = url }
    }

    state.libraryAlbums.forEach(::recordAlbum)
    state.homeFeed.recentlyAdded.forEach(::recordAlbum)
    state.homeFeed.frequentlyPlayed.forEach(::recordAlbum)
    state.homeFeed.random.forEach(::recordAlbum)
    state.searchResult.albums.forEach(::recordAlbum)
    state.libraryArtists.forEach(::recordArtist)
    state.searchResult.artists.forEach(::recordArtist)
    state.recentPlayedTracks.forEach(::recordTrack)
    state.starredTracks.forEach(::recordTrack)
    state.cachedTracks.forEach(::recordTrack)
    state.searchResult.tracks.forEach(::recordTrack)
    state.libraryPlaylists.forEach { pl ->
        val url = pl.artworkUrl?.takeIf { it.isNotBlank() } ?: return@forEach
        pl.coverArtId?.takeIf { it.isNotBlank() }?.let { byCoverId[it] = url }
    }

    return CoverUrlLookup(
        byCoverId = byCoverId,
        byArtistId = byArtistId,
        byArtistName = byArtistName,
        byAlbumId = byAlbumId,
        byTrackId = byTrackId,
    )
}

private fun buildSearchSuggestions(
    query: String,
    history: List<SearchHistoryEntry>,
    artists: List<Artist>,
    albums: List<Album>,
    tracks: List<Track>,
): List<SearchSuggestion> {
    val seen = HashSet<String>()
    val result = ArrayList<SearchSuggestion>(6)

    fun add(raw: String, fromHistory: Boolean) {
        val text = raw.trim()
        if (text.isEmpty() || result.size >= 6) return
        if (seen.add(text.lowercase())) {
            result += SearchSuggestion(text = text, fromHistory = fromHistory)
        }
    }

    history.forEach { entry ->
        if (entry.query.contains(query, ignoreCase = true)) {
            add(entry.query, fromHistory = true)
        }
    }
    artists.forEach { artist ->
        if (artist.name.contains(query, ignoreCase = true)) {
            add(artist.name, fromHistory = false)
        }
    }
    albums.forEach { album ->
        if (album.name.contains(query, ignoreCase = true)) {
            add(album.name, fromHistory = false)
        }
    }
    tracks.forEach { track ->
        if (track.title.contains(query, ignoreCase = true)) {
            add(track.title, fromHistory = false)
        }
    }
    return result
}
