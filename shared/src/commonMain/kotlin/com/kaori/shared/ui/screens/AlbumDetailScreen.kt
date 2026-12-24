package com.kaori.shared.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.deriveArtworkTint
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.theme.usesPureBlackSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.hoverFeedback
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

private val AlbumContentMaxWidth = 760.dp
private val AlbumHeaderHeight = 56.dp
private val AlbumPlayButtonHeroSize = 52.dp
private val AlbumPlayButtonStickySize = 48.dp

@Composable
fun AlbumDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val pureBlack = scheme.usesPureBlackSurfaces()
    val pageColor = AppSurfaces.pageContainerColor
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val album = state.albumDetail
    val error = state.albumDetailError
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    // Dynamic artwork seed color extraction (cached by coverArtId on Dispatchers.Default)
    val paletteKey = album?.coverArtId?.takeIf { it.isNotBlank() } ?: album?.id
    val paletteUrl = album?.highResArtworkUrl?.takeIf { it.isNotBlank() }
        ?: album?.artworkUrl?.takeIf { it.isNotBlank() }
    var seedArgb by remember(paletteKey) { mutableStateOf<Int?>(null) }
    LaunchedEffect(paletteKey, paletteUrl) {
        if (paletteUrl != null) {
            seedArgb = controller.resolveArtworkSeedColor(
                coverArtId = album?.coverArtId,
                artworkUrl = paletteUrl,
            )
        } else {
            seedArgb = null
        }
    }

    val rawTint = if (seedArgb != null) {
        val base = deriveArtworkTint(seedArgb!!, darkTheme = dark)
        if (pureBlack) lerp(base, pageColor, 0.14f) else base
    } else {
        lerp(pageColor, scheme.primaryContainer, if (dark) 0.28f else 0.45f)
    }
    val tintColor by animateColorAsState(
        targetValue = rawTint,
        animationSpec = tween(380),
        label = "AlbumArtworkTint",
    )

    val artistAvatarUrl = remember(album?.artistId, album?.artist, state.libraryArtists, state.artistDetail) {
        if (album == null) {
            null
        } else {
            val detailMatch = state.artistDetail?.takeIf {
                (!album.artistId.isNullOrBlank() && it.id == album.artistId) ||
                    (album.artist.isNotBlank() && it.name.equals(album.artist, ignoreCase = true))
            }?.artworkUrl
            detailMatch ?: state.libraryArtists.firstOrNull {
                (!album.artistId.isNullOrBlank() && it.id == album.artistId) ||
                    (album.artist.isNotBlank() && it.name.equals(album.artist, ignoreCase = true))
            }?.artworkUrl
        }
    }

    val moreByArtist = remember(
        album?.id,
        album?.artistId,
        album?.artist,
        state.libraryAlbums,
        state.homeFeed.recentlyAdded,
        state.homeFeed.frequentlyPlayed,
        state.homeFeed.random,
    ) {
        if (album == null) {
            emptyList()
        } else {
            val combined = buildList {
                addAll(state.libraryAlbums)
                addAll(state.homeFeed.recentlyAdded)
                addAll(state.homeFeed.frequentlyPlayed)
                addAll(state.homeFeed.random)
            }
            val seen = HashSet<String>()
            combined.filter { candidate ->
                candidate.id != album.id &&
                    seen.add(candidate.id) &&
                    albumMatchesArtistRef(candidate, album.artist, album.artistId)
            }.take(12)
        }
    }

    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
        .asPaddingValues()
        .calculateTopPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(pageColor),
    ) {
        val isWide = maxWidth >= 600.dp
        val heroCoverSize = if (isWide) 256.dp else 236.dp
        val horizontalMargin = if (isWide) 24.dp else 16.dp
        val heroGradientHeight = topInset + heroCoverSize + 210.dp
        val collapseDistancePx = with(density) { (heroCoverSize + 64.dp).toPx() }.coerceAtLeast(1f)
        val actionScrollThresholdPx = with(density) { 42.dp.toPx() }

        val scrollOffsetPx by remember {
            derivedStateOf {
                if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    Float.MAX_VALUE
                }
            }
        }
        val collapseProgress by remember(album != null, collapseDistancePx) {
            derivedStateOf {
                if (album == null) {
                    0f
                } else {
                    (scrollOffsetPx / collapseDistancePx).coerceIn(0f, 1f)
                }
            }
        }
        val actionBarScrolledOut by remember(album != null, actionScrollThresholdPx) {
            derivedStateOf {
                if (album == null) {
                    false
                } else {
                    val idx = listState.firstVisibleItemIndex
                    val off = listState.firstVisibleItemScrollOffset
                    idx > 1 || (idx == 1 && off > actionScrollThresholdPx)
                }
            }
        }
        val fabProgress by animateFloatAsState(
            targetValue = if (actionBarScrolledOut && album != null && album.tracks.isNotEmpty()) 1f else 0f,
            animationSpec = tween(180),
            label = "AlbumStickyFabProgress",
        )

        val currentTrackId = state.currentTrack?.id
        val albumSource = album?.let { PlaybackSource(PlaybackSourceType.Album, it.id, it.name) }
        val albumIsActive = album != null &&
            state.playbackSource?.type == PlaybackSourceType.Album &&
            state.playbackSource.id == album.id &&
            currentTrackId != null &&
            album.tracks.any { it.id == currentTrackId }
        val albumIsPlaying = albumIsActive && state.isPlaying

        val onPlayToggle: () -> Unit = {
            if (album != null && albumSource != null) {
                if (albumIsActive) {
                    controller.togglePlayback()
                } else {
                    val first = album.tracks.firstOrNull()
                    if (first != null) {
                        controller.playTrack(first, album.tracks, source = albumSource)
                    }
                }
            }
        }
        val onShufflePlay: () -> Unit = {
            if (album != null && albumSource != null) {
                if (albumIsActive) {
                    controller.toggleShuffle()
                } else if (album.tracks.isNotEmpty()) {
                    if (!state.shuffleEnabled) controller.toggleShuffle()
                    controller.playTrack(album.tracks.random(), album.tracks, source = albumSource)
                }
            }
        }

        // Full-bleed scrolling artwork-color vertical gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroGradientHeight)
                .graphicsLayer {
                    val shift = if (album == null) 0f else scrollOffsetPx.coerceAtMost(size.height)
                    translationY = -shift
                }
                .background(
                    Brush.verticalGradient(
                        0.0f to tintColor,
                        0.62f to tintColor.copy(alpha = if (dark) 0.55f else 0.45f),
                        1.0f to pageColor,
                    ),
                ),
        )

        // Centered content column (full width on mobile, maxWidth 760dp on desktop)
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = AlbumContentMaxWidth)
                    .fillMaxSize()
                    .clipToBounds()
                    .kaoriVerticalScrollbar(
                        state = listState,
                        topPadding = topInset + AlbumHeaderHeight,
                        bottomPadding = 28.dp + contentBottomPadding,
                    ),
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = 28.dp + contentBottomPadding,
                ),
            ) {
                if (album == null) {
                    item(key = "topSpacer") {
                        Spacer(Modifier.height(topInset + AlbumHeaderHeight + 12.dp))
                    }
                    if (error != null) {
                        item(key = "error") {
                            Box(modifier = Modifier.padding(horizontal = horizontalMargin)) {
                                AlbumErrorCard(
                                    error = error,
                                    isCredential = state.albumDetailErrorIsCredential,
                                    albumId = state.albumDetailId,
                                    controller = controller,
                                )
                            }
                        }
                    } else {
                        item(key = "loading") {
                            Box(modifier = Modifier.padding(horizontal = horizontalMargin)) {
                                LoadingCard("正在载入…")
                            }
                        }
                    }
                } else {
                    // Item 0: Hero section (centered cover, bold title, mini artist row, metadata)
                    item(key = "hero") {
                        AlbumHeroSection(
                            album = album,
                            artistAvatarUrl = artistAvatarUrl,
                            topInset = topInset,
                            coverSize = heroCoverSize,
                            horizontalMargin = horizontalMargin,
                            onArtistClick = {
                                if (album.artist.isNotBlank()) {
                                    controller.openArtist(album.artist, album.artistId)
                                }
                            },
                        )
                    }

                    // Item 1: Action strip
                    item(key = "actions") {
                        AlbumActionStrip(
                            starred = album.starred,
                            shuffleEnabled = state.shuffleEnabled,
                            isPlaying = albumIsPlaying,
                            hasTracks = album.tracks.isNotEmpty(),
                            hasQueue = state.queue.isNotEmpty(),
                            horizontalMargin = horizontalMargin,
                            onToggleStar = { controller.toggleAlbumStar(album) },
                            onToggleQueue = controller::toggleQueue,
                            onShuffle = onShufflePlay,
                            onPlayToggle = onPlayToggle,
                        )
                    }

                    if (error != null) {
                        item(key = "error") {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = horizontalMargin)
                                    .padding(bottom = 12.dp),
                            ) {
                                AlbumErrorCard(
                                    error = error,
                                    isCredential = state.albumDetailErrorIsCredential,
                                    albumId = state.albumDetailId,
                                    controller = controller,
                                )
                            }
                        }
                    }

                    when {
                        album.tracks.isEmpty() && state.albumDetailLoading -> {
                            item(key = "tracksLoading") {
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = horizontalMargin, vertical = 8.dp),
                                ) {
                                    LoadingCard("正在载入…")
                                }
                            }
                        }

                        album.tracks.isEmpty() -> {
                            item(key = "tracksEmpty") {
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = horizontalMargin, vertical = 8.dp),
                                ) {
                                    MessageCard(title = "暂无曲目", body = "")
                                }
                            }
                        }

                        else -> {
                            val source = albumSource!!
                            val multiDisc = album.isMultiDisc
                            val sections = album.discSections()
                            if (multiDisc) {
                                sections.forEach { section ->
                                    item(key = "disc-${section.discNumber}") {
                                        DiscHeader(
                                            section = section,
                                            horizontalMargin = horizontalMargin,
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
                                        AlbumTrackItem(
                                            track = track,
                                            indexLabel = number.toString().padStart(2, '0'),
                                            active = state.currentTrack?.id == track.id,
                                            isPlaying = state.isPlaying,
                                            horizontalMargin = horizontalMargin,
                                            onPlay = { controller.playTrack(track, album.tracks, source = source) },
                                            onToggleStar = { controller.toggleTrackStar(track) },
                                            onMore = { controller.openTrackActions(track) },
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = album.tracks,
                                    key = { index, track -> "${track.id}-$index" },
                                ) { _, track ->
                                    AlbumTrackItem(
                                        track = track,
                                        indexLabel = null,
                                        active = state.currentTrack?.id == track.id,
                                        isPlaying = state.isPlaying,
                                        horizontalMargin = horizontalMargin,
                                        onPlay = { controller.playTrack(track, album.tracks, source = source) },
                                        onToggleStar = { controller.toggleTrackStar(track) },
                                        onMore = { controller.openTrackActions(track) },
                                    )
                                }
                            }

                            // Footer summary
                            item(key = "summary") {
                                Text(
                                    text = "${album.tracks.size} 首歌曲 · ${formatTotalDuration(album.durationSeconds)}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = horizontalMargin,
                                            vertical = 18.dp,
                                        ),
                                )
                            }
                        }
                    }

                    // "更多来自 <Artist> 的内容" horizontal shelf
                    if (moreByArtist.isNotEmpty() && album.artist.isNotBlank()) {
                        item(key = "moreByArtist") {
                            MoreByArtistSection(
                                artistName = album.artist,
                                albums = moreByArtist,
                                horizontalMargin = horizontalMargin,
                                onShowAll = { controller.openArtist(album.artist, album.artistId) },
                                onAlbumClick = { other -> controller.openAlbum(other.id) },
                            )
                        }
                    }
                }
            }
        }

        // Sticky Collapsing Top Bar
        val opaqueHeaderColor = lerp(pageColor, tintColor, if (dark) 0.55f else 0.72f)
        val headerBgAlpha = ((collapseProgress - 0.12f) / 0.55f).coerceIn(0f, 1f)
        val headerTitleAlpha = ((collapseProgress - 0.55f) / 0.35f).coerceIn(0f, 1f)
        val backCircleAlpha = (1f - collapseProgress).coerceIn(0f, 1f) * if (dark) 0.32f else 0.42f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .background(opaqueHeaderColor.copy(alpha = headerBgAlpha))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .height(AlbumHeaderHeight),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = AlbumContentMaxWidth)
                    .fillMaxWidth()
                    .height(AlbumHeaderHeight)
                    .align(Alignment.Center)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(pageColor.copy(alpha = backCircleAlpha), CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = controller::closeAlbum,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = album?.name?.ifBlank { "未命名专辑" } ?: "专辑",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (fabProgress > 0.05f) 60.dp else 12.dp)
                        .alpha(if (album == null) 1f else headerTitleAlpha),
                )
            }
        }

        // Floating circular Play/Pause button straddling sticky header bottom-right edge
        if (fabProgress > 0.01f && album != null) {
            Box(
                modifier = Modifier
                    .widthIn(max = AlbumContentMaxWidth)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(
                        top = topInset + AlbumHeaderHeight - AlbumPlayButtonStickySize / 2,
                        end = horizontalMargin,
                    )
                    .zIndex(2f),
                contentAlignment = Alignment.TopEnd,
            ) {
                CircularPlayButton(
                    isPlaying = albumIsPlaying,
                    size = AlbumPlayButtonStickySize,
                    iconSize = 26.dp,
                    shadowElevation = 10.dp,
                    onClick = onPlayToggle,
                    modifier = Modifier.graphicsLayer {
                        alpha = fabProgress
                        val scale = 0.78f + 0.22f * fabProgress
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
        }
    }
}

@Composable
private fun AlbumHeroSection(
    album: Album,
    artistAvatarUrl: String?,
    topInset: Dp,
    coverSize: Dp,
    horizontalMargin: Dp,
    onArtistClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val badges = remember(album.tracks) { qualityBadges(album.tracks) }
        .filter { badge ->
            badge.contains("FLAC", ignoreCase = true) ||
                badge.contains("DSD", ignoreCase = true) ||
                badge.contains("WAV", ignoreCase = true) ||
                badge.contains("ALAC", ignoreCase = true) ||
                badge.contains("24-bit", ignoreCase = true) ||
                badge.contains("32-bit", ignoreCase = true)
        }
    val highResUrl = album.highResArtworkUrl?.takeIf { it.isNotBlank() } ?: album.artworkUrl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topInset + 20.dp)
            .padding(horizontal = horizontalMargin),
    ) {
        // Centered large square cover with soft drop shadow (no card box wrapper)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Transparent,
                tonalElevation = 0.dp,
                shadowElevation = 18.dp,
            ) {
                ArtworkCover(
                    artworkUrl = highResUrl,
                    contentDescription = "${album.name} 封面",
                    size = coverSize,
                    cornerRadius = 10.dp,
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        // Left-aligned bold album title
        Text(
            text = album.name.ifBlank { "未命名专辑" },
            style = MaterialTheme.typography.headlineSmall.comfortableLineHeight(32.sp),
            fontWeight = FontWeight.ExtraBold,
            color = scheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(10.dp))

        // Mini circular artist avatar + bold clickable name
        val artistName = album.artist.ifBlank { "未知艺人" }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(
                    enabled = album.artist.isNotBlank(),
                    role = Role.Button,
                    onClick = onArtistClick,
                )
                .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!artistAvatarUrl.isNullOrBlank()) {
                ArtworkCover(
                    artworkUrl = artistAvatarUrl,
                    contentDescription = "$artistName 头像",
                    size = 26.dp,
                    cornerRadius = 13.dp,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(AppSurfaces.insetActiveContainerColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = artistName.trim().take(1).ifEmpty { "艺" },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = artistName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(6.dp))

        // Quiet metadata row + subtle quality badges when present
        val songCount = if (album.tracks.isNotEmpty()) album.tracks.size else album.songCount
        val meta = listOfNotNull(
            "专辑",
            album.year?.toString(),
            "$songCount 首",
        ).joinToString(" · ")
        Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = "tnum",
            ),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (badges.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(badges) { badge ->
                    Badge(
                        text = badge,
                        containerColor = AppSurfaces.insetActiveContainerColor,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumActionStrip(
    starred: Boolean,
    shuffleEnabled: Boolean,
    isPlaying: Boolean,
    hasTracks: Boolean,
    hasQueue: Boolean,
    horizontalMargin: Dp,
    onToggleStar: () -> Unit,
    onToggleQueue: () -> Unit,
    onShuffle: () -> Unit,
    onPlayToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left actions: Favorite + Queue
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onToggleStar),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                contentDescription = if (starred) "取消收藏专辑" else "收藏专辑",
                tint = if (starred) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        if (hasQueue) {
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleQueue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.QueueMusic,
                    contentDescription = "播放队列",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Right actions: Shuffle + large circular Play/Pause
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = hasTracks,
                    role = Role.Button,
                    onClick = onShuffle,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = KaoriIcons.Shuffle,
                    contentDescription = "随机播放",
                    tint = when {
                        !hasTracks -> scheme.onSurfaceVariant.copy(alpha = 0.4f)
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

        Spacer(Modifier.width(10.dp))

        CircularPlayButton(
            isPlaying = isPlaying,
            size = AlbumPlayButtonHeroSize,
            iconSize = 28.dp,
            shadowElevation = 4.dp,
            enabled = hasTracks,
            onClick = onPlayToggle,
        )
    }
}

@Composable
private fun CircularPlayButton(
    isPlaying: Boolean,
    size: Dp,
    iconSize: Dp,
    shadowElevation: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
        shape = CircleShape,
        color = if (enabled) AppAccents.fill else AppAccents.fill.copy(alpha = 0.4f),
        contentColor = AppAccents.onFill,
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = AppAccents.onFill,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun DiscHeader(
    section: AlbumDiscSection,
    horizontalMargin: Dp,
    onPlay: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin)
            .padding(top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!section.artworkUrl.isNullOrBlank()) {
            ArtworkCover(
                artworkUrl = section.artworkUrl,
                contentDescription = "${section.title} 封面",
                size = 44.dp,
                cornerRadius = 8.dp,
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
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                ),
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
private fun AlbumTrackItem(
    track: Track,
    indexLabel: String?,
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
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (indexLabel != null) {
            Text(
                text = indexLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = if (active) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp),
            )
        }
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
            val artist = track.outerArtist
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                    fontWeight = FontWeight.Normal,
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
private fun MoreByArtistSection(
    artistName: String,
    albums: List<Album>,
    horizontalMargin: Dp,
    onShowAll: () -> Unit,
    onAlbumClick: (Album) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "更多来自 $artistName 的内容",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "显示全部",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onShowAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(albums, key = { it.id }) { other ->
                Column(
                    modifier = Modifier
                        .width(148.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onAlbumClick(other) }
                        .padding(bottom = 4.dp),
                ) {
                    ArtworkCover(
                        artworkUrl = other.artworkUrl,
                        contentDescription = "${other.name} 封面",
                        size = 148.dp,
                        cornerRadius = 10.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = other.name.ifBlank { "未命名专辑" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(
                        other.year?.toString(),
                        "专辑",
                    ).joinToString(" · ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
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

@Composable
private fun AlbumErrorCard(
    error: String,
    isCredential: Boolean,
    albumId: String?,
    controller: KaoriAppController,
) {
    MessageCard(
        title = if (isCredential) "账号验证失败" else "加载失败",
        body = error,
        actionLabel = if (isCredential) "去设置" else "重试",
        onAction = if (isCredential) {
            {
                controller.closeAlbum()
                controller.selectTab(KaoriTab.Settings)
            }
        } else {
            {
                if (albumId != null) controller.openAlbum(albumId)
            }
        },
        isError = true,
    )
}

private fun albumMatchesArtistRef(
    candidate: Album,
    artistName: String,
    artistId: String?,
): Boolean {
    val trimmedId = artistId?.trim()?.takeIf { it.isNotBlank() }
    val trimmedName = artistName.trim()
    if (trimmedId != null) {
        if (candidate.artistId == trimmedId) return true
        if (candidate.artists.any { it.id == trimmedId }) return true
    }
    if (trimmedName.isNotEmpty()) {
        if (candidate.artist.trim().equals(trimmedName, ignoreCase = true)) return true
        if (candidate.displayArtist?.trim()?.equals(trimmedName, ignoreCase = true) == true) return true
        if (candidate.artists.any { it.name.trim().equals(trimmedName, ignoreCase = true) }) return true
    }
    return false
}
