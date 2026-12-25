package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.state.LibraryEntry
import com.kaori.shared.state.LibraryLoadError
import com.kaori.shared.state.LibrarySection
import com.kaori.shared.state.LibrarySort
import com.kaori.shared.state.sortedLibraryEntries
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.BottomSheetOverlay
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    onOpenCached: () -> Unit = {},
) {
    val section = state.librarySection
    val entries = remember(
        section,
        state.libraryAlbums,
        state.libraryArtists,
        state.libraryPlaylists,
        state.librarySort,
        state.lastPlayedLibrarySources,
    ) { state.sortedLibraryEntries() }
    val sections = section.contentSections
    val loading = sections.any { it in state.loadingLibrarySections }
    val isRefreshing = loading && entries.isNotEmpty()
    val error = state.libraryError?.let { LibraryLoadError(it, state.libraryErrorIsCredential) }
        ?: sections.firstNotNullOfOrNull(state.libraryLoadErrors::get)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topBarState = scrollBehavior.state
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val pullState = rememberPullToRefreshState()
    val scrollState = rememberLazyGridState()
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.activeServerId) {
        if (state.hasActiveServer) {
            controller.refreshCachedTracks()
            if (state.starredTracks.isEmpty() && !state.starredLoading) {
                controller.refreshStarred()
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = when {
            !state.libraryGridView -> 1
            maxWidth >= 640.dp -> 4
            else -> 2
        }
        val contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = MainTopBarExpandedHeight,
            bottom = 24.dp + contentBottomPadding,
        )
        val contentModifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .collapsingTopBarOffset { topBarState.heightOffset }
        if (!state.hasActiveServer) {
            LazyColumn(
                modifier = contentModifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = contentPadding,
            ) {
                item(key = "unconnected") {
                    MessageCard(
                        title = "未连接服务器",
                        body = "",
                        actionLabel = "去设置",
                        onAction = { controller.selectTab(KaoriTab.Settings) },
                    )
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { controller.refreshLibrarySection(section) },
                state = pullState,
                modifier = contentModifier,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = MainTopBarExpandedHeight),
                        containerColor = AppSurfaces.modalContainerColor,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = scrollState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .kaoriVerticalScrollbar(
                            state = scrollState,
                            topPadding = MainTopBarExpandedHeight,
                            bottomPadding = 24.dp + contentBottomPadding,
                        ),
                    contentPadding = contentPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (state.libraryGridView) 12.dp else 0.dp),
                ) {
                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryHeader(
                            state = state,
                            controller = controller,
                            onOpenSort = { showSortSheet = true },
                            onCreatePlaylist = { showCreatePlaylist = true },
                        )
                    }
                    item(key = "pinned", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryPinnedEntries(
                            starredCount = state.starredTracks.size,
                            cachedCount = state.cachedTracks.size,
                            onOpenStarred = controller::openStarred,
                            onOpenCached = onOpenCached,
                        )
                    }
                    if (error != null) {
                        item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                            LibraryErrorCard(error, section, controller)
                        }
                    }
                    if (entries.isEmpty()) {
                        if (loading) {
                            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                                LoadingCard("正在载入…")
                            }
                        } else if (error == null) {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                MessageCard(title = emptyTitle(section), body = "")
                            }
                        }
                    }
                    gridItemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                        LibraryEntryContent(
                            entry = entry,
                            asGrid = state.libraryGridView,
                            showDivider = index < entries.lastIndex,
                            controller = controller,
                        )
                    }
                }
            }
        }
        MainCollapsingTopBar(
            title = "曲库",
            state = topBarState,
            modifier = Modifier.fillMaxWidth().align(Alignment.TopStart),
        )
    }

    if (showSortSheet) {
        LibrarySortBottomSheet(
            selectedSort = state.librarySort,
            onSelect = { sort ->
                controller.setLibrarySort(sort)
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showCreatePlaylist) {
        PlaylistNameDialog(
            title = "新建歌单",
            initialName = "",
            confirmLabel = "创建",
            onConfirm = { name ->
                controller.createPlaylist(name)
                showCreatePlaylist = false
            },
            onDismiss = { showCreatePlaylist = false },
        )
    }
}

@Composable
private fun LibraryHeader(
    state: KaoriUiState,
    controller: KaoriAppController,
    onOpenSort: () -> Unit,
    onCreatePlaylist: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LibrarySection.entries, key = { it.name }) { option ->
                AccentChip(
                    label = option.label,
                    selected = option == state.librarySection,
                    onClick = { controller.selectLibrarySection(option) },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onOpenSort)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = ScreenIconSwapVert,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = state.librarySort.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
            }
            Spacer(Modifier.weight(1f))
            if (state.librarySection == LibrarySection.Playlists) {
                AccentChip(label = "新建", selected = false, onClick = onCreatePlaylist)
            }
            IconToggleButton(checked = state.libraryGridView, onCheckedChange = controller::setLibraryGridView) {
                Icon(
                    imageVector = if (state.libraryGridView) KaoriIcons.FormatListBulleted else KaoriIcons.GridView,
                    contentDescription = if (state.libraryGridView) "列表" else "网格",
                )
            }
        }
    }
}

@Composable
private fun LibraryPinnedEntries(
    starredCount: Int,
    cachedCount: Int,
    onOpenStarred: () -> Unit,
    onOpenCached: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PinnedCollectionRow(
            title = "已点赞的歌曲",
            subtitle = "歌单 · $starredCount 首",
            onClick = onOpenStarred,
            showPin = true,
            tileContent = {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(scheme.primary, scheme.tertiary),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ScreenIconFavorite,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
        )
        PinnedCollectionRow(
            title = "已缓存",
            subtitle = "离线 · $cachedCount 首",
            onClick = onOpenCached,
            showPin = true,
            tileContent = {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ScreenIconOfflinePin,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
        )
    }
}

@Composable
private fun PinnedCollectionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showPin: Boolean,
    tileContent: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tileContent()
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                if (showPin) {
                    Icon(
                        imageVector = ScreenIconPushPin,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LibrarySortBottomSheet(
    selectedSort: LibrarySort,
    onSelect: (LibrarySort) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    BottomSheetOverlay(onDismiss = onDismiss) {
        Text(
            text = "排序方式",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
        Spacer(Modifier.height(4.dp))
        LibrarySort.entries.forEach { sort ->
            val selected = sort == selectedSort
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.RadioButton) { onSelect(sort) }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sort.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) scheme.primary else scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = KaoriIcons.Check,
                        contentDescription = "已选中",
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumRow(
    album: Album,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                artworkUrl = album.artworkUrl,
                contentDescription = "${album.name} 封面",
                size = 56.dp,
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = album.subtitle.ifBlank { "未知艺人" }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.28f))
        }
    }
}

@Composable
private fun LibraryErrorCard(
    error: LibraryLoadError,
    section: LibrarySection,
    controller: KaoriAppController,
) {
    MessageCard(
        title = if (error.isCredentialError) "账号验证失败" else "加载失败",
        body = error.message,
        actionLabel = if (error.isCredentialError) "去设置" else "重试",
        onAction = if (error.isCredentialError) {
            { controller.selectTab(KaoriTab.Settings) }
        } else {
            { controller.refreshLibrarySection(section) }
        },
        isError = true,
    )
}

private fun emptyTitle(section: LibrarySection): String = when (section) {
    LibrarySection.All -> "曲库为空"
    LibrarySection.Albums -> "暂无专辑"
    LibrarySection.Artists -> "暂无艺人"
    LibrarySection.Playlists -> "暂无歌单"
}

@Composable
private fun LibraryEntryContent(
    entry: LibraryEntry,
    asGrid: Boolean,
    showDivider: Boolean,
    controller: KaoriAppController,
) {
    when (entry) {
        is LibraryEntry.AlbumEntry -> {
            val album = entry.album
            val openAlbum = { controller.openAlbum(album.id) }
            if (asGrid) AlbumCard(album = album, onClick = openAlbum, modifier = Modifier.fillMaxWidth())
            else AlbumRow(album = album, showDivider = showDivider, onClick = openAlbum)
        }
        is LibraryEntry.ArtistEntry -> {
            val artist = entry.artist
            val openArtist = { controller.openArtist(artist.name, artist.id) }
            val subtitle = "艺人 · ${artist.albumCount} 张专辑"
            val artworkDescription = "${artist.name} 头像"
            if (asGrid) {
                CollectionGridCard(
                    title = artist.name,
                    description = artworkDescription,
                    subtitle = subtitle,
                    artworkUrl = artist.artworkUrl,
                    roundArtwork = true,
                    onClick = openArtist,
                )
            } else {
                PinnedCollectionRow(
                    title = artist.name,
                    subtitle = subtitle,
                    onClick = openArtist,
                    showPin = false,
                    tileContent = {
                        ArtworkCover(
                            artworkUrl = artist.artworkUrl,
                            contentDescription = artworkDescription,
                            size = 56.dp,
                            cornerRadius = 28.dp,
                        )
                    },
                )
                if (showDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
            }
        }
        is LibraryEntry.PlaylistEntry -> {
            val playlist = entry.playlist
            val openPlaylist = { controller.openPlaylist(playlist.id) }
            if (asGrid) {
                CollectionGridCard(
                    title = playlist.name,
                    description = "${playlist.name} 封面",
                    subtitle = "歌单 · ${playlist.songCount} 首",
                    artworkUrl = playlist.artworkUrl,
                    roundArtwork = false,
                    onClick = openPlaylist,
                )
            } else {
                PlaylistRow(playlist = playlist, showDivider = showDivider, onClick = openPlaylist)
            }
        }
    }
}

@Composable
private fun CollectionGridCard(
    title: String,
    description: String,
    subtitle: String,
    artworkUrl: String?,
    roundArtwork: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        contentPadding = PaddingValues(10.dp),
    ) {
        ArtworkCover(
            artworkUrl = artworkUrl,
            contentDescription = description,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            size = null,
            cornerRadius = if (roundArtwork) 1000.dp else 16.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                artworkUrl = playlist.artworkUrl,
                contentDescription = "${playlist.name} 封面",
                size = 52.dp,
                cornerRadius = 12.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (playlist.readonly) {
                        Spacer(Modifier.width(8.dp))
                        Badge(text = "只读")
                    }
                    if (playlist.isPublic) {
                        Spacer(Modifier.width(8.dp))
                        Badge(text = "公开")
                    }
                }
                val meta = listOfNotNull(
                    playlist.owner?.takeIf { it.isNotBlank() },
                    playlist.comment?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${playlist.songCount} 首 · ${playlist.durationLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
        }
    }
}
