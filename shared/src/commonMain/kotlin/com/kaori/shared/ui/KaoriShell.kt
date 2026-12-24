package com.kaori.shared.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.components.ArtistPickerSheet
import com.kaori.shared.ui.components.CreditsSheet
import com.kaori.shared.ui.components.LiquidBottomBar
import com.kaori.shared.ui.components.PlayerBar
import com.kaori.shared.ui.components.QueueOverlaySheet
import com.kaori.shared.ui.components.QueuePanel
import com.kaori.shared.ui.components.TopErrorMessageHost
import com.kaori.shared.ui.components.TrackActionsSheet
import com.kaori.shared.ui.components.mainBottomBarBottomInset
import com.kaori.shared.ui.components.shouldShowArtistPicker
import com.kaori.shared.ui.components.trackArtistCandidates
import com.kaori.shared.ui.icons.KaoriIcons
import com.kaori.shared.ui.icons.icon
import com.kaori.shared.ui.platform.KaoriBackHandler
import com.kaori.shared.ui.screens.AlbumDetailScreen
import com.kaori.shared.ui.screens.ArtistDetailScreen
import com.kaori.shared.ui.screens.HomeScreen
import com.kaori.shared.ui.screens.LibraryScreen
import com.kaori.shared.ui.screens.NowPlayingScreen
import com.kaori.shared.ui.screens.PlaylistDetailScreen
import com.kaori.shared.ui.screens.SearchScreen
import com.kaori.shared.ui.screens.SettingsScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

private val WideBreakpoint = 840.dp

val LocalKaoriContentBottomPadding = compositionLocalOf { 0.dp }

@Composable
fun KaoriShell(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val backdrop = rememberLayerBackdrop()
    val glassBottomBar = state.appearance.glassBottomBarEnabled
    val glassPanels = state.appearance.glassPanelsEnabled
    var searchFocusRequest by remember { mutableStateOf(0) }

    val hasOverlay = state.trackActionsTrack != null ||
        state.artistPickerTrack != null ||
        state.creditsTrack != null ||
        state.queueOpen ||
        state.nowPlayingLyricsOpen ||
        state.nowPlayingOpen ||
        state.playlistDetailId != null ||
        state.albumDetailId != null ||
        state.artistDetailName != null ||
        state.settingsSection != null
    KaoriBackHandler(enabled = hasOverlay) {
        controller.handleBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppSurfaces.pageContainerColor)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    controller.handleBack()
                } else {
                    false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (event.isCtrlPressed) {
                    when (event.key) {
                        Key.F -> {
                            while (controller.handleBack()) {
                            }
                            controller.selectTab(KaoriTab.Search)
                            searchFocusRequest += 1
                            true
                        }
                        Key.DirectionLeft -> {
                            if (state.currentTrack != null) {
                                controller.previousTrack()
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionRight -> {
                            if (state.currentTrack != null) {
                                controller.nextTrack()
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                } else if (event.key == Key.Spacebar && state.currentTrack != null) {
                    controller.togglePlayback()
                    true
                } else {
                    false
                }
            },
    ) {
        val wide = maxWidth >= WideBreakpoint

        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            if (wide) {
                WideScaffold(
                    state = state,
                    controller = controller,
                    searchFocusRequest = searchFocusRequest,
                )
            } else {
                NarrowScaffold(
                    state = state,
                    controller = controller,
                    searchFocusRequest = searchFocusRequest,
                )
            }
        }

        val currentTrack = state.currentTrack
        val miniQueueVisible = state.queueOpen && currentTrack != null && !state.nowPlayingOpen
        if (wide) {
            if (currentTrack != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .padding(start = 104.dp, end = 24.dp, bottom = 12.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AnimatedVisibility(
                            visible = miniQueueVisible,
                            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 4 },
                            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 4 },
                        ) {
                            QueuePanel(
                                tracks = state.queue,
                                currentTrack = currentTrack,
                                isPlaying = state.isPlaying,
                                backdrop = backdrop,
                                glassEnabled = glassPanels,
                                onClose = controller::closeQueue,
                                onSelectTrack = { index -> controller.playTrack(index) },
                                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                            )
                        }
                        PlayerBar(
                            track = currentTrack,
                            isPlaying = state.isPlaying,
                            backdrop = backdrop,
                            glassEnabled = glassPanels,
                            expanded = true,
                            queueOpen = miniQueueVisible,
                            onPlayToggle = controller::togglePlayback,
                            onPrevious = controller::previousTrack,
                            onNext = controller::nextTrack,
                            onQueueToggle = controller::toggleQueue,
                            playback = state.playback,
                            repeatMode = state.repeatMode,
                            shuffleEnabled = state.shuffleEnabled,
                            onSeekTo = controller::seekTo,
                            onVolumeChange = controller::setVolume,
                            onCycleRepeatMode = controller::cycleRepeatMode,
                            onToggleShuffle = controller::toggleShuffle,
                            onOpenNowPlaying = controller::openNowPlaying,
                            userVolume = state.userVolume,
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentTrack != null) {
                    AnimatedVisibility(
                        visible = miniQueueVisible,
                        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 4 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 4 },
                    ) {
                        QueuePanel(
                            tracks = state.queue,
                            currentTrack = currentTrack,
                            isPlaying = state.isPlaying,
                            backdrop = backdrop,
                            glassEnabled = glassPanels,
                            onClose = controller::closeQueue,
                            onSelectTrack = { index -> controller.playTrack(index) },
                        )
                    }
                    PlayerBar(
                        track = currentTrack,
                        isPlaying = state.isPlaying,
                        backdrop = backdrop,
                        glassEnabled = glassPanels,
                        expanded = false,
                        queueOpen = miniQueueVisible,
                        onPlayToggle = controller::togglePlayback,
                        onPrevious = controller::previousTrack,
                        onNext = controller::nextTrack,
                        onQueueToggle = controller::toggleQueue,
                        playback = state.playback,
                        repeatMode = state.repeatMode,
                        shuffleEnabled = state.shuffleEnabled,
                        onSeekTo = controller::seekTo,
                        onVolumeChange = controller::setVolume,
                        onCycleRepeatMode = controller::cycleRepeatMode,
                        onToggleShuffle = controller::toggleShuffle,
                        onOpenNowPlaying = controller::openNowPlaying,
                        userVolume = state.userVolume,
                    )
                }
                LiquidBottomBar(
                    selectedTab = state.selectedTab,
                    onTabSelected = controller::selectTab,
                    backdrop = backdrop,
                    glassEnabled = glassBottomBar,
                )
            }
        }

        AnimatedVisibility(
            visible = state.nowPlayingOpen && state.currentTrack != null,
            enter = slideInVertically(tween(280)) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(180)),
        ) {
            NowPlayingScreen(
                state = state,
                controller = controller,
            )
        }

        AnimatedVisibility(
            visible = state.nowPlayingOpen && state.queueOpen && state.currentTrack != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 3 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 3 },
        ) {
            val activeTrack = state.currentTrack ?: return@AnimatedVisibility
            QueueOverlaySheet(
                tracks = state.queue,
                currentTrack = activeTrack,
                currentTrackIndex = state.currentTrackIndex,
                isPlaying = state.isPlaying,
                playbackSource = state.playbackSource,
                shuffleEnabled = state.shuffleEnabled,
                repeatMode = state.repeatMode,
                onDismiss = controller::closeQueue,
                onSelectTrack = { index -> controller.playTrack(index) },
                onToggleShuffle = controller::toggleShuffle,
                onCycleRepeatMode = controller::cycleRepeatMode,
            )
        }

        AnimatedVisibility(
            visible = state.artistPickerTrack != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 3 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 3 },
        ) {
            val pickerTrack = state.artistPickerTrack ?: return@AnimatedVisibility
            ArtistPickerSheet(
                track = pickerTrack,
                onDismiss = controller::closeArtistPicker,
                onSelectArtist = { name, id -> controller.openArtist(name, id) },
                onSelectAlbum = pickerTrack.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                    { controller.jumpToAlbum(albumId) }
                },
            )
        }

        AnimatedVisibility(
            visible = state.trackActionsTrack != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 3 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 3 },
        ) {
            val actionsTrack = state.trackActionsTrack ?: return@AnimatedVisibility
            val artistCandidates = trackArtistCandidates(actionsTrack)
            val albumId = actionsTrack.albumId?.takeIf { it.isNotBlank() }
            TrackActionsSheet(
                track = actionsTrack,
                lyricsOpen = state.nowPlayingLyricsOpen,
                onDismiss = controller::closeTrackActions,
                onOpenCredits = { controller.openCredits(actionsTrack) },
                onToggleLyrics = {
                    controller.closeTrackActions()
                    controller.toggleNowPlayingLyrics()
                },
                onToggleStar = {
                    controller.closeTrackActions()
                    controller.toggleTrackStar(actionsTrack)
                },
                onOpenQueue = {
                    controller.closeTrackActions()
                    if (!state.queueOpen) controller.toggleQueue()
                },
                onGoToAlbum = albumId?.let { id -> { controller.jumpToAlbum(id) } },
                onGoToArtist = if (artistCandidates.isNotEmpty()) {
                    {
                        if (shouldShowArtistPicker(actionsTrack)) {
                            controller.openArtistPicker(actionsTrack)
                        } else {
                            val single = artistCandidates.first()
                            controller.openArtist(single.name, single.id.takeIf { it.isNotBlank() })
                        }
                    }
                } else {
                    null
                },
            )
        }

        state.creditsTrack?.let { creditsTrack ->
            CreditsSheet(
                track = creditsTrack,
                onDismiss = controller::closeCredits,
                onPersonClick = { name, id -> controller.openArtist(name, id) },
            )
        }

        TopErrorMessageHost(
            message = state.playbackError,
            onDismiss = controller::clearPlaybackError,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
        )
    }
}

@Composable
private fun NarrowScaffold(
    state: KaoriUiState,
    controller: KaoriAppController,
    searchFocusRequest: Int,
) {
    val contentBottomPadding = mainBottomBarBottomInset() +
        if (state.currentTrack != null) 72.dp else 0.dp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp),
    ) {
        CompositionLocalProvider(LocalKaoriContentBottomPadding provides contentBottomPadding) {
            ScreenContent(
                state = state,
                controller = controller,
                searchFocusRequest = searchFocusRequest,
            )
        }
    }
}

@Composable
private fun WideScaffold(
    state: KaoriUiState,
    controller: KaoriAppController,
    searchFocusRequest: Int,
) {
    val contentBottomPadding = if (state.currentTrack != null) 126.dp else 24.dp
    Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail(
            modifier = Modifier
                .fillMaxHeight()
                .width(96.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                .padding(vertical = 12.dp),
            containerColor = Color.Transparent,
            windowInsets = WindowInsets(0, 0, 0, 0),
            header = {
                BrandMark()
                Spacer(Modifier.height(14.dp))
            },
        ) {
            KaoriTab.entries.forEach { tab ->
                val selected = tab == state.selectedTab
                NavigationRailItem(
                    selected = selected,
                    onClick = { controller.selectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryFixed,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryFixedDim,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End),
                )
                .padding(start = 8.dp, end = 22.dp, top = 14.dp),
        ) {
            CompositionLocalProvider(LocalKaoriContentBottomPadding provides contentBottomPadding) {
                ScreenContent(
                    state = state,
                    controller = controller,
                    searchFocusRequest = searchFocusRequest,
                )
            }
        }
    }
}

@Composable
private fun BrandMark() {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(AppAccents.fill, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = KaoriIcons.MusicNote,
                contentDescription = "Kaori",
                tint = AppAccents.onFill,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Kaori",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun ScreenContent(
    state: KaoriUiState,
    controller: KaoriAppController,
    searchFocusRequest: Int,
) {
    if (state.artistDetailName != null) {
        ArtistDetailScreen(state = state, controller = controller)
        return
    }
    if (state.playlistDetailId != null) {
        PlaylistDetailScreen(state = state, controller = controller)
        return
    }
    if (state.albumDetailId != null) {
        AlbumDetailScreen(state = state, controller = controller)
        return
    }
    Crossfade(
        targetState = state.selectedTab,
        animationSpec = tween(220),
        label = "ScreenContent",
    ) { tab ->
        when (tab) {
            KaoriTab.Home -> HomeScreen(state = state, controller = controller)
            KaoriTab.Library -> LibraryScreen(state = state, controller = controller)
            KaoriTab.Search -> SearchScreen(
                state = state,
                controller = controller,
                focusRequest = searchFocusRequest,
            )
            KaoriTab.Settings -> SettingsScreen(state = state, controller = controller)
        }
    }
}
