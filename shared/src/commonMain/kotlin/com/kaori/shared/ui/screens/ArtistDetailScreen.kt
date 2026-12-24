package com.kaori.shared.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kaori.shared.core.index.CreditMatch
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.BottomSheetOverlay
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.creditRoleLabels
import com.kaori.shared.ui.components.hoverFeedback
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

private val ArtistHeroHeight = 280.dp
private val ArtistStickyHeaderHeight = 56.dp
private val ArtistContentMaxWidth = 760.dp

private enum class ArtistSubTab(val label: String) {
    Music("音乐"),
    Albums("专辑"),
    Works("参与作品"),
}

private enum class ReleaseFilter(val label: String) {
    All("全部"),
    Album("专辑"),
    Single("单曲"),
    EP("EP"),
}

private data class RelatedArtistItem(
    val id: String?,
    val name: String,
    val artworkUrl: String?,
    val count: Int,
)

private data class FeaturedAlbumItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val artworkUrl: String?,
)

private fun Album.releaseType(): ReleaseFilter = when (songCount) {
    in 1..3 -> ReleaseFilter.Single
    in 4..6 -> ReleaseFilter.EP
    else -> ReleaseFilter.Album
}

@Composable
fun ArtistDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val pageColor = AppSurfaces.pageContainerColor
    val density = LocalDensity.current
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val listState = rememberLazyListState()

    val name = state.artistDetailName?.takeIf { it.isNotBlank() }
        ?: state.artistDetail?.name?.takeIf { it.isNotBlank() }
        ?: "艺人"
    val artist = state.artistDetail
    val albums = artist?.albums.orEmpty()
    val albumCount = maxOf(artist?.albumCount ?: 0, albums.size)
    val works = state.artistCreditWorks
    val error = state.artistDetailError
    val source = PlaybackSource(
        type = PlaybackSourceType.Artist,
        id = state.artistDetailId?.takeIf { it.isNotBlank() } ?: name,
        title = name,
    )

    val availableTabs = remember(albums.isNotEmpty(), state.artistDetailLoading, works.isNotEmpty()) {
        buildList {
            add(ArtistSubTab.Music)
            if (albums.isNotEmpty() || state.artistDetailLoading) {
                add(ArtistSubTab.Albums)
            }
            if (works.isNotEmpty() || albums.isEmpty()) {
                add(ArtistSubTab.Works)
            }
        }
    }
    var selectedTab by remember(name, state.artistDetailId) { mutableStateOf(ArtistSubTab.Music) }
    LaunchedEffect(availableTabs) {
        if (selectedTab !in availableTabs) {
            selectedTab = availableTabs.firstOrNull() ?: ArtistSubTab.Music
        }
    }
    var showAllTopTracks by remember(name, state.artistDetailId) { mutableStateOf(false) }
    var releaseFilter by remember(name, state.artistDetailId) { mutableStateOf(ReleaseFilter.All) }
    var menuOpen by remember(name, state.artistDetailId) { mutableStateOf(false) }

    val topTrackEntries = remember(works, albums) {
        val seen = HashSet<String>()
        val result = ArrayList<Pair<Track, List<String>>>()
        works.forEach { match ->
            if (seen.add(match.track.id)) {
                result += match.track to creditRoleLabels(match.matchedRoles)
            }
        }
        albums.forEach { album ->
            album.tracks.forEach { track ->
                if (seen.add(track.id)) {
                    result += track to emptyList()
                }
            }
        }
        result
    }
    val playableTracks = remember(topTrackEntries) { topTrackEntries.map { it.first } }
    val relatedArtists = remember(works, name, state.artistDetailId, state.libraryArtists) {
        buildRelatedArtists(
            works = works,
            currentArtistName = name,
            currentArtistId = state.artistDetailId,
            libraryArtists = state.libraryArtists,
        )
    }
    val featuredAlbums = remember(works, albums) {
        buildFeaturedAlbums(works = works, ownAlbums = albums)
    }
    val filteredReleases = remember(albums, releaseFilter) {
        if (releaseFilter == ReleaseFilter.All) {
            albums
        } else {
            albums.filter { it.releaseType() == releaseFilter }
        }
    }

    val currentTrackId = state.currentTrack?.id
    val artistActive = currentTrackId != null &&
        state.playbackSource?.type == PlaybackSourceType.Artist &&
        state.playbackSource.id == source.id &&
        playableTracks.any { it.id == currentTrackId }
    val artistPlaying = artistActive && state.isPlaying

    val onPlayAll: () -> Unit = {
        when {
            artistActive -> controller.togglePlayback()
            playableTracks.isNotEmpty() -> controller.playTrack(playableTracks.first(), playableTracks, source = source)
            albums.isNotEmpty() -> controller.openAlbum(albums.first().id)
        }
    }
    val onShuffleAll: () -> Unit = {
        when {
            artistActive -> controller.toggleShuffle()
            playableTracks.isNotEmpty() -> {
                if (!state.shuffleEnabled) controller.toggleShuffle()
                controller.playTrack(playableTracks.random(), playableTracks, source = source)
            }
            albums.isNotEmpty() -> controller.openAlbum(albums.first().id)
        }
    }

    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
        .asPaddingValues()
        .calculateTopPadding()
    val collapseThresholdPx = with(density) { (ArtistHeroHeight - ArtistStickyHeaderHeight).toPx() }.coerceAtLeast(1f)
    val collapseProgress by remember(collapseThresholdPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / collapseThresholdPx).coerceIn(0f, 1f)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(pageColor),
    ) {
        val isWide = maxWidth >= 600.dp
        val horizontalMargin = if (isWide) 24.dp else 16.dp
        val albumColumns = if (isWide) 4 else 2

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = ArtistContentMaxWidth)
                    .fillMaxSize()
                    .clipToBounds()
                    .kaoriVerticalScrollbar(
                        state = listState,
                        topPadding = topInset + ArtistStickyHeaderHeight,
                        bottomPadding = 24.dp + contentBottomPadding,
                    ),
                contentPadding = PaddingValues(bottom = 24.dp + contentBottomPadding),
            ) {
                // Full-bleed edge-to-edge hero
                item(key = "hero") {
                    ArtistFullBleedHero(
                        name = name,
                        artworkUrl = artist?.artworkUrl,
                        albumCount = albumCount,
                        workCount = works.size,
                        pageColor = pageColor,
                        dark = dark,
                        horizontalMargin = horizontalMargin,
                    )
                }

                // Action row
                item(key = "actions") {
                    ArtistActionRow(
                        shuffleEnabled = state.shuffleEnabled,
                        isPlaying = artistPlaying,
                        canPlay = playableTracks.isNotEmpty() || albums.isNotEmpty(),
                        horizontalMargin = horizontalMargin,
                        onShuffle = onShuffleAll,
                        onPlayToggle = onPlayAll,
                    )
                }

                if (error != null) {
                    item(key = "error") {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = horizontalMargin)
                                .padding(bottom = 12.dp),
                        ) {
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
                        }
                    }
                }

                // Clean underline sub-tabs
                item(key = "tabs") {
                    ArtistUnderlineTabs(
                        tabs = availableTabs,
                        selectedTab = selectedTab,
                        horizontalMargin = horizontalMargin,
                        onSelect = { selectedTab = it },
                    )
                }

                when (selectedTab) {
                    ArtistSubTab.Music -> {
                        if (topTrackEntries.isNotEmpty()) {
                            val visibleCount = if (showAllTopTracks) topTrackEntries.size else minOf(5, topTrackEntries.size)
                            val visibleTracks = topTrackEntries.take(visibleCount)
                            item(key = "topHeader") {
                                Text(
                                    text = "热门",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(
                                        start = horizontalMargin,
                                        end = horizontalMargin,
                                        top = 18.dp,
                                        bottom = 6.dp,
                                    ),
                                )
                            }
                            itemsIndexed(
                                items = visibleTracks,
                                key = { index, pair -> "top-${pair.first.id}-$index" },
                            ) { index, (track, roleLabels) ->
                                ArtistNumberedTrackRow(
                                    index = index + 1,
                                    track = track,
                                    roleLabels = roleLabels,
                                    active = state.currentTrack?.id == track.id,
                                    isPlaying = state.isPlaying,
                                    horizontalMargin = horizontalMargin,
                                    onPlay = { controller.playTrack(track, playableTracks, source = source) },
                                    onToggleStar = { controller.toggleTrackStar(track) },
                                    onMore = { controller.openTrackActions(track) },
                                )
                            }
                            if (topTrackEntries.size > 5) {
                                item(key = "topExpand") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Surface(
                                            onClick = { showAllTopTracks = !showAllTopTracks },
                                            shape = CircleShape,
                                            color = Color.Transparent,
                                            contentColor = scheme.onSurface,
                                            tonalElevation = 0.dp,
                                            shadowElevation = 0.dp,
                                            border = BorderStroke(1.dp, scheme.outlineVariant),
                                        ) {
                                            Text(
                                                text = if (showAllTopTracks) "收起" else "查看更多",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (state.artistDetailLoading && albums.isEmpty()) {
                            item(key = "musicLoading") {
                                Box(modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 16.dp)) {
                                    LoadingCard("正在载入…")
                                }
                            }
                        }

                        if (albums.isNotEmpty()) {
                            item(key = "releasesHeader") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 22.dp, bottom = 8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalMargin),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "热门新歌",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "显示全部",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { selectedTab = ArtistSubTab.Albums }
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = horizontalMargin),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(ReleaseFilter.entries, key = { it.name }) { filter ->
                                            AccentChip(
                                                label = filter.label,
                                                selected = filter == releaseFilter,
                                                onClick = { releaseFilter = filter },
                                            )
                                        }
                                    }
                                }
                            }
                            if (filteredReleases.isEmpty()) {
                                item(key = "releasesEmpty") {
                                    Text(
                                        text = "暂无该类型发行",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 14.dp),
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = filteredReleases.take(8),
                                    key = { index, album -> "rel-${album.id}-$index" },
                                ) { _, album ->
                                    ArtistReleaseRow(
                                        album = album,
                                        horizontalMargin = horizontalMargin,
                                        onClick = { controller.openAlbum(album.id) },
                                    )
                                }
                            }
                        }

                        if (relatedArtists.isNotEmpty()) {
                            item(key = "relatedArtists") {
                                RelatedArtistsSection(
                                    items = relatedArtists,
                                    horizontalMargin = horizontalMargin,
                                    onArtistClick = { item -> controller.openArtist(item.name, item.id) },
                                )
                            }
                        }

                        if (featuredAlbums.isNotEmpty()) {
                            item(key = "featuredAlbums") {
                                FeaturedAlbumsSection(
                                    items = featuredAlbums,
                                    horizontalMargin = horizontalMargin,
                                    onAlbumClick = { albumId -> controller.openAlbum(albumId) },
                                )
                            }
                        }

                        if (
                            topTrackEntries.isEmpty() &&
                            albums.isEmpty() &&
                            relatedArtists.isEmpty() &&
                            featuredAlbums.isEmpty() &&
                            !state.artistDetailLoading &&
                            error == null
                        ) {
                            item(key = "emptyArtist") {
                                Box(modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 18.dp)) {
                                    MessageCard(title = "暂无作品", body = "")
                                }
                            }
                        }
                    }

                    ArtistSubTab.Albums -> {
                        if (albums.isEmpty() && state.artistDetailLoading) {
                            item(key = "albumsLoading") {
                                Box(modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 16.dp)) {
                                    LoadingCard("正在载入…")
                                }
                            }
                        } else if (albums.isEmpty()) {
                            item(key = "albumsEmpty") {
                                Box(modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 16.dp)) {
                                    MessageCard(title = "暂无专辑", body = "")
                                }
                            }
                        } else {
                            item(key = "albumsSpacer") { Spacer(Modifier.height(14.dp)) }
                            itemsIndexed(
                                items = albums.chunked(albumColumns),
                                key = { index, row -> "albums-grid-$index-${row.joinToString("|") { it.id }}" },
                            ) { _, row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalMargin, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    row.forEach { album ->
                                        AlbumCard(
                                            album = album,
                                            onClick = { controller.openAlbum(album.id) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(albumColumns - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    ArtistSubTab.Works -> {
                        if (works.isEmpty()) {
                            item(key = "worksEmpty") {
                                Box(modifier = Modifier.padding(horizontal = horizontalMargin, vertical = 16.dp)) {
                                    MessageCard(title = "暂无参与作品", body = "")
                                }
                            }
                        } else {
                            val queueContext = works.map { it.track }
                            item(key = "worksSpacer") { Spacer(Modifier.height(10.dp)) }
                            itemsIndexed(
                                items = works,
                                key = { index, match -> "work-${match.track.id}-$index" },
                            ) { index, match ->
                                ArtistNumberedTrackRow(
                                    index = index + 1,
                                    track = match.track,
                                    roleLabels = creditRoleLabels(match.matchedRoles),
                                    active = state.currentTrack?.id == match.track.id,
                                    isPlaying = state.isPlaying,
                                    horizontalMargin = horizontalMargin,
                                    onPlay = { controller.playTrack(match.track, queueContext, source = source) },
                                    onToggleStar = { controller.toggleTrackStar(match.track) },
                                    onMore = { controller.openTrackActions(match.track) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Translucent overlay top bar -> opaque sticky bar on scroll
        val headerBgAlpha = ((collapseProgress - 0.15f) / 0.55f).coerceIn(0f, 1f)
        val headerTitleAlpha = ((collapseProgress - 0.55f) / 0.35f).coerceIn(0f, 1f)
        val buttonBgColor = lerp(
            start = Color.Black.copy(alpha = 0.38f),
            stop = Color.Transparent,
            fraction = headerBgAlpha,
        )
        val buttonIconTint = lerp(
            start = Color.White,
            stop = scheme.onSurface,
            fraction = headerBgAlpha,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .background(pageColor.copy(alpha = headerBgAlpha))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .height(ArtistStickyHeaderHeight),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = ArtistContentMaxWidth)
                    .fillMaxWidth()
                    .height(ArtistStickyHeaderHeight)
                    .align(Alignment.Center)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(buttonBgColor, CircleShape)
                        .clickable(role = Role.Button, onClick = controller::closeArtist),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = buttonIconTint,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .alpha(headerTitleAlpha),
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(buttonBgColor, CircleShape)
                        .clickable(role = Role.Button) { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.MoreHoriz,
                        contentDescription = "更多操作",
                        tint = buttonIconTint,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }
    }

    if (menuOpen) {
        BottomSheetOverlay(onDismiss = { menuOpen = false }) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
            if (playableTracks.isNotEmpty() || albums.isNotEmpty()) {
                ArtistSheetActionRow(
                    icon = KaoriIcons.Play,
                    label = if (artistPlaying) "暂停" else "播放",
                    onClick = {
                        menuOpen = false
                        onPlayAll()
                    },
                )
                ArtistSheetActionRow(
                    icon = KaoriIcons.Shuffle,
                    label = "随机播放",
                    onClick = {
                        menuOpen = false
                        onShuffleAll()
                    },
                )
            }
            if (albums.isNotEmpty()) {
                ArtistSheetActionRow(
                    icon = KaoriIcons.Album,
                    label = "查看全部专辑 ($albumCount)",
                    onClick = {
                        menuOpen = false
                        selectedTab = ArtistSubTab.Albums
                    },
                )
            }
            if (works.isNotEmpty()) {
                ArtistSheetActionRow(
                    icon = KaoriIcons.MusicNote,
                    label = "查看参与作品 (${works.size})",
                    onClick = {
                        menuOpen = false
                        selectedTab = ArtistSubTab.Works
                    },
                )
            }
        }
    }
}

@Composable
private fun ArtistSheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = scheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun ArtistFullBleedHero(
    name: String,
    artworkUrl: String?,
    albumCount: Int,
    workCount: Int,
    pageColor: Color,
    dark: Boolean,
    horizontalMargin: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ArtistHeroHeight),
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            ArtworkCover(
                artworkUrl = artworkUrl,
                contentDescription = "$name 封面",
                modifier = Modifier.fillMaxSize(),
                size = null,
                cornerRadius = 0.dp,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to lerp(pageColor, scheme.primaryContainer, if (dark) 0.45f else 0.72f),
                            1.0f to pageColor,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.trim().take(1).ifEmpty { "艺" },
                    fontSize = 112.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.22f),
                )
            }
        }

        // Top subtle scrim for overlay buttons + smooth bottom scrim to pageColor
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = if (!artworkUrl.isNullOrBlank()) 0.30f else 0.10f),
                        0.34f to Color.Transparent,
                        0.66f to pageColor.copy(alpha = 0.56f),
                        0.88f to pageColor.copy(alpha = 0.92f),
                        1.0f to pageColor,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin)
                .padding(bottom = 10.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                ).comfortableLineHeight(42.sp),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "$albumCount 张专辑 · $workCount 首参与作品",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistActionRow(
    shuffleEnabled: Boolean,
    isPlaying: Boolean,
    canPlay: Boolean,
    horizontalMargin: Dp,
    onShuffle: () -> Unit,
    onPlayToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .clickable(enabled = canPlay, role = Role.Button, onClick = onShuffle),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = KaoriIcons.Shuffle,
                    contentDescription = "随机播放",
                    tint = when {
                        !canPlay -> scheme.onSurfaceVariant.copy(alpha = 0.4f)
                        shuffleEnabled -> scheme.primary
                        else -> scheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(24.dp),
                )
                if (shuffleEnabled) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(scheme.primary, CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        ScreenCircularPlayButton(
            isPlaying = isPlaying,
            enabled = canPlay,
            onClick = onPlayToggle,
        )
    }
}

@Composable
private fun ArtistUnderlineTabs(
    tabs: List<ArtistSubTab>,
    selectedTab: ArtistSubTab,
    horizontalMargin: Dp,
    onSelect: (ArtistSubTab) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEach { tab ->
                val selected = tab == selectedTab
                Column(
                    modifier = Modifier
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(if (tab.label.length > 2) 48.dp else 32.dp)
                            .height(2.dp)
                            .background(if (selected) scheme.primary else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
    }
}

@Composable
private fun ArtistNumberedTrackRow(
    index: Int,
    track: Track,
    roleLabels: List<String>,
    active: Boolean,
    isPlaying: Boolean,
    horizontalMargin: Dp,
    onPlay: () -> Unit,
    onToggleStar: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val rowShape = RoundedCornerShape(10.dp)
    val subtitleText = remember(track.album, track.outerArtist, roleLabels) {
        buildList {
            track.album.trim().takeIf { it.isNotEmpty() }?.let(::add)
            if (roleLabels.isNotEmpty()) {
                add(roleLabels.joinToString("/"))
            } else {
                track.outerArtist.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }.joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = (horizontalMargin - 6.dp).coerceAtLeast(4.dp))
            .clip(rowShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onPlay,
            )
            .hoverFeedback(interactionSource = interactionSource, shape = rowShape)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = index.toString(),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = if (active) scheme.primary else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(24.dp),
        )
        Spacer(Modifier.width(10.dp))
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
                        contentDescription = if (isPlaying) "正在播放" else "当前曲目",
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
            if (subtitleText.isNotBlank()) {
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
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
            Icon(
                imageVector = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                contentDescription = if (track.starred) "取消收藏" else "收藏歌曲",
                tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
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
private fun ArtistReleaseRow(
    album: Album,
    horizontalMargin: Dp,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val typeLabel = album.releaseType().label
    val meta = listOfNotNull(typeLabel, album.year?.toString()).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalMargin, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            artworkUrl = album.artworkUrl,
            contentDescription = "${album.name} 封面",
            size = 64.dp,
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name.ifBlank { "未命名专辑" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun RelatedArtistsSection(
    items: List<RelatedArtistItem>,
    horizontalMargin: Dp,
    onArtistClick: (RelatedArtistItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
    ) {
        Text(
            text = "相关艺人",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            modifier = Modifier.padding(horizontal = horizontalMargin),
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { "${it.id.orEmpty()}-${it.name}" }) { item ->
                Column(
                    modifier = Modifier
                        .width(108.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onArtistClick(item) }
                        .padding(bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!item.artworkUrl.isNullOrBlank()) {
                        ArtworkCover(
                            artworkUrl = item.artworkUrl,
                            contentDescription = "${item.name} 头像",
                            size = 104.dp,
                            cornerRadius = 52.dp,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clip(CircleShape)
                                .background(AppSurfaces.insetActiveContainerColor, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = item.name.trim().take(1).ifEmpty { "艺" },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedAlbumsSection(
    items: List<FeaturedAlbumItem>,
    horizontalMargin: Dp,
    onAlbumClick: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
    ) {
        Text(
            text = "参与的专辑",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            modifier = Modifier.padding(horizontal = horizontalMargin),
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .width(140.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onAlbumClick(item.id) }
                        .padding(bottom = 4.dp),
                ) {
                    ArtworkCover(
                        artworkUrl = item.artworkUrl,
                        contentDescription = "${item.name} 封面",
                        size = 140.dp,
                        cornerRadius = 8.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun buildRelatedArtists(
    works: List<CreditMatch>,
    currentArtistName: String,
    currentArtistId: String?,
    libraryArtists: List<com.kaori.shared.core.model.Artist>,
): List<RelatedArtistItem> {
    val currentLower = currentArtistName.trim().lowercase()
    val libraryById = libraryArtists.associateBy { it.id }
    val libraryByName = libraryArtists.associateBy { it.name.trim().lowercase() }
    val counts = LinkedHashMap<String, RelatedArtistItem>()

    fun record(rawName: String, rawId: String?) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return
        val key = trimmed.lowercase()
        if (key == currentLower) return
        if (!currentArtistId.isNullOrBlank() && rawId == currentArtistId) return
        val libMatch = rawId?.takeIf { it.isNotBlank() }?.let { libraryById[it] } ?: libraryByName[key]
        val existing = counts[key]
        if (existing != null) {
            counts[key] = existing.copy(
                id = existing.id ?: libMatch?.id ?: rawId?.takeIf { it.isNotBlank() },
                artworkUrl = existing.artworkUrl ?: libMatch?.artworkUrl,
                count = existing.count + 1,
            )
        } else {
            counts[key] = RelatedArtistItem(
                id = libMatch?.id ?: rawId?.takeIf { it.isNotBlank() },
                name = libMatch?.name ?: trimmed,
                artworkUrl = libMatch?.artworkUrl,
                count = 1,
            )
        }
    }

    works.forEach { match ->
        val track = match.track
        track.artists.forEach { ref -> record(ref.name, ref.id) }
        track.contributors.forEach { contributor -> record(contributor.name, contributor.artistId) }
    }
    return counts.values.sortedByDescending { it.count }.take(12)
}

private fun buildFeaturedAlbums(
    works: List<CreditMatch>,
    ownAlbums: List<Album>,
): List<FeaturedAlbumItem> {
    val ownIds = ownAlbums.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
    val ownNames = ownAlbums.map { it.name.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    val seenIds = HashSet<String>()
    val result = ArrayList<FeaturedAlbumItem>()

    works.forEach { match ->
        val track = match.track
        val albumId = track.albumId?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
        val albumName = track.album.trim().ifEmpty { return@forEach }
        if (albumId in ownIds || albumName.lowercase() in ownNames) return@forEach
        if (!seenIds.add(albumId)) return@forEach
        result += FeaturedAlbumItem(
            id = albumId,
            name = albumName,
            subtitle = track.outerArtist.ifBlank { track.year?.toString().orEmpty() },
            artworkUrl = track.artworkUrl,
        )
    }
    return result.take(16)
}
