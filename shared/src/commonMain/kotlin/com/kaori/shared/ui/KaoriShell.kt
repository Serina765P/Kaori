package com.kaori.shared.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.index.CreditMatch
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.state.LibrarySection
import com.kaori.shared.state.SettingsSection
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.components.AddToPlaylistSheet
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
import com.kaori.shared.ui.platform.KaoriPredictiveBackHandler
import com.kaori.shared.ui.screens.AlbumDetailScreen
import com.kaori.shared.ui.screens.ArtistDetailScreen
import com.kaori.shared.ui.screens.HomeScreen
import com.kaori.shared.ui.screens.LibraryScreen
import com.kaori.shared.ui.screens.NowPlayingScreen
import com.kaori.shared.ui.screens.PlaylistDetailScreen
import com.kaori.shared.ui.screens.SearchScreen
import com.kaori.shared.ui.screens.SettingsScreen
import com.kaori.shared.ui.screens.SettingsSubpageScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val WideBreakpoint = 840.dp
private val SecondaryEdgeSwipeWidth = 24.dp
private val SecondaryRoundedEdge = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
private val CompactBottomBarClearance = 72.dp
private const val SecondaryParallaxFraction = 0.24f
private const val SecondaryPopThreshold = 0.70f
private const val SecondaryFlingVelocityPx = 1200f
private val SecondaryEnterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SecondaryExitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private val SecondaryEnterFloatSpec = tween<Float>(durationMillis = 380, easing = SecondaryEnterEasing)
private val SecondaryExitFloatSpec = tween<Float>(durationMillis = 260, easing = SecondaryExitEasing)
private val SecondaryEnterOffsetSpec = tween<IntOffset>(durationMillis = 380, easing = SecondaryEnterEasing)
private val SecondaryExitOffsetSpec = tween<IntOffset>(durationMillis = 260, easing = SecondaryExitEasing)

val LocalKaoriContentBottomPadding = compositionLocalOf { 0.dp }
val LocalSharedTransitionActive = compositionLocalOf { false }

private sealed interface SecondaryPage {
    val isSettingsSubpage: Boolean get() = false

    data class Settings(val section: SettingsSection) : SecondaryPage {
        override val isSettingsSubpage: Boolean = true
    }

    data class Album(val albumId: String) : SecondaryPage
    data class Playlist(val playlistId: String) : SecondaryPage
    data class Artist(val name: String, val id: String?) : SecondaryPage
}

private fun resolveSecondaryPage(state: KaoriUiState): SecondaryPage? = when {
    state.artistDetailName != null -> SecondaryPage.Artist(state.artistDetailName, state.artistDetailId)
    state.playlistDetailId != null -> SecondaryPage.Playlist(state.playlistDetailId)
    state.albumDetailId != null -> SecondaryPage.Album(state.albumDetailId)
    state.settingsSection != null -> SecondaryPage.Settings(state.settingsSection)
    else -> null
}

private fun popSecondaryPage(page: SecondaryPage, controller: KaoriAppController) {
    when (page) {
        is SecondaryPage.Artist -> controller.closeArtist()
        is SecondaryPage.Playlist -> controller.closePlaylist()
        is SecondaryPage.Album -> controller.closeAlbum()
        is SecondaryPage.Settings -> controller.closeSettingsSection()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun KaoriShell(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val primaryBackdrop = rememberLayerBackdrop()
    val playerBackdrop = rememberLayerBackdrop()
    val motionScheme = MaterialTheme.motionScheme
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.usesDarkSurfaces()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val glassBottomBar = state.appearance.glassBottomBarEnabled
    val glassPanels = state.appearance.glassPanelsEnabled
    var searchFocusRequest by remember { mutableStateOf(0) }

    val activeSecondary = resolveSecondaryPage(state)
    var displayedSecondary by remember { mutableStateOf<SecondaryPage?>(activeSecondary) }
    val slideProgress = remember { Animatable(if (activeSecondary != null) 1f else 0f) }
    val nowPlayingBackProgress = remember { Animatable(0f) }
    val currentActiveSecondary by rememberUpdatedState(activeSecondary)

    var cachedAlbumDetail by remember { mutableStateOf<Album?>(null) }
    var cachedAlbumDetailId by remember { mutableStateOf<String?>(null) }
    if (state.albumDetail != null) {
        cachedAlbumDetail = state.albumDetail
        cachedAlbumDetailId = state.albumDetailId ?: state.albumDetail.id
    }
    var cachedArtistDetail by remember { mutableStateOf<Artist?>(null) }
    var cachedArtistDetailName by remember { mutableStateOf<String?>(null) }
    var cachedArtistDetailId by remember { mutableStateOf<String?>(null) }
    var cachedArtistCreditWorks by remember { mutableStateOf<List<CreditMatch>>(emptyList()) }
    if (state.artistDetailName != null) {
        cachedArtistDetailName = state.artistDetailName
        cachedArtistDetailId = state.artistDetailId
        cachedArtistCreditWorks = state.artistCreditWorks
        if (state.artistDetail != null) {
            cachedArtistDetail = state.artistDetail
        }
    }
    var cachedPlaylistDetail by remember { mutableStateOf<Playlist?>(null) }
    var cachedPlaylistDetailId by remember { mutableStateOf<String?>(null) }
    if (state.playlistDetail != null) {
        cachedPlaylistDetail = state.playlistDetail
        cachedPlaylistDetailId = state.playlistDetailId ?: state.playlistDetail.id
    }

    LaunchedEffect(activeSecondary) {
        if (activeSecondary != null) {
            displayedSecondary = activeSecondary
            slideProgress.animateTo(1f, animationSpec = SecondaryEnterFloatSpec)
        } else if (displayedSecondary != null) {
            slideProgress.animateTo(0f, animationSpec = SecondaryExitFloatSpec)
            if (currentActiveSecondary == null) {
                displayedSecondary = null
                cachedAlbumDetail = null
                cachedAlbumDetailId = null
                cachedArtistDetail = null
                cachedArtistDetailName = null
                cachedArtistDetailId = null
                cachedArtistCreditWorks = emptyList()
                cachedPlaylistDetail = null
                cachedPlaylistDetailId = null
            }
        }
    }

    val currentTrack = state.currentTrack
    val nowPlayingVisible = state.nowPlayingOpen && currentTrack != null

    LaunchedEffect(nowPlayingVisible) {
        nowPlayingBackProgress.snapTo(0f)
    }

    val hasModalOverlay = state.addToPlaylistTrack != null ||
        state.trackActionsTrack != null ||
        state.artistPickerTrack != null ||
        state.creditsTrack != null ||
        state.queueOpen ||
        state.nowPlayingLyricsOpen

    // LIFO order: secondary page (lowest) -> now playing -> modals/sheets/lyrics (highest)
    KaoriPredictiveBackHandler(
        enabled = activeSecondary != null,
        onProgress = { progress ->
            scope.launch {
                slideProgress.snapTo((1f - progress).coerceIn(0f, 1f))
            }
        },
        onCancel = {
            scope.launch {
                slideProgress.animateTo(1f, animationSpec = SecondaryEnterFloatSpec)
            }
        },
        onBack = {
            val target = activeSecondary
            if (target != null) {
                popSecondaryPage(target, controller)
            }
        },
    )
    KaoriPredictiveBackHandler(
        enabled = nowPlayingVisible && !hasModalOverlay,
        onProgress = { progress ->
            scope.launch {
                nowPlayingBackProgress.snapTo(progress.coerceIn(0f, 1f))
            }
        },
        onCancel = {
            scope.launch {
                nowPlayingBackProgress.animateTo(0f, animationSpec = SecondaryEnterFloatSpec)
            }
        },
        onBack = {
            controller.closeNowPlaying()
        },
    )
    KaoriBackHandler(enabled = hasModalOverlay) {
        controller.handleBack()
    }

    var lastQueueTrack by remember { mutableStateOf<Track?>(null) }
    if (state.nowPlayingOpen && state.queueOpen && currentTrack != null) {
        lastQueueTrack = currentTrack
    }
    var lastArtistPickerTrack by remember { mutableStateOf<Track?>(null) }
    if (state.artistPickerTrack != null) {
        lastArtistPickerTrack = state.artistPickerTrack
    }
    var lastTrackActionsTrack by remember { mutableStateOf<Track?>(null) }
    if (state.trackActionsTrack != null) {
        lastTrackActionsTrack = state.trackActionsTrack
    }
    var lastCreditsTrack by remember { mutableStateOf<Track?>(null) }
    if (state.creditsTrack != null) {
        lastCreditsTrack = state.creditsTrack
    }
    var lastAddToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    if (state.addToPlaylistTrack != null) {
        lastAddToPlaylistTrack = state.addToPlaylistTrack
    }

    val nowPlayingScrimTarget = if (nowPlayingVisible) {
        (if (isDark) 0.36f else 0.22f) * (1f - nowPlayingBackProgress.value.coerceIn(0f, 1f))
    } else {
        0f
    }
    val nowPlayingScrimAlpha by animateFloatAsState(
        targetValue = nowPlayingScrimTarget,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "NowPlayingDimScrim",
    )
    val playerTransition = updateTransition(
        targetState = nowPlayingVisible,
        label = "PlayerNowPlayingTransition",
    )
    val isPlayerTransitionRunning = playerTransition.currentState != playerTransition.targetState ||
        playerTransition.isRunning

    fun snapshotStateFor(page: SecondaryPage): KaoriUiState = when (page) {
        is SecondaryPage.Album -> {
            if (
                state.albumDetail == null &&
                state.albumDetailId == null &&
                cachedAlbumDetailId == page.albumId &&
                cachedAlbumDetail != null
            ) {
                state.copy(
                    albumDetailId = page.albumId,
                    albumDetail = cachedAlbumDetail,
                    albumDetailLoading = false,
                )
            } else {
                state
            }
        }
        is SecondaryPage.Artist -> {
            if (state.artistDetailName == null && cachedArtistDetailName == page.name) {
                state.copy(
                    artistDetailName = cachedArtistDetailName,
                    artistDetailId = cachedArtistDetailId,
                    artistDetail = cachedArtistDetail,
                    artistDetailLoading = false,
                    artistCreditWorks = cachedArtistCreditWorks,
                )
            } else {
                state
            }
        }
        is SecondaryPage.Playlist -> {
            if (
                state.playlistDetail == null &&
                state.playlistDetailId == null &&
                cachedPlaylistDetailId == page.playlistId &&
                cachedPlaylistDetail != null
            ) {
                state.copy(
                    playlistDetailId = page.playlistId,
                    playlistDetail = cachedPlaylistDetail,
                    playlistDetailLoading = false,
                )
            } else {
                state
            }
        }
        is SecondaryPage.Settings -> state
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
        val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val edgeWidthPx = with(density) { SecondaryEdgeSwipeWidth.toPx() }
        val bottomBarClearancePx = with(density) { CompactBottomBarClearance.toPx() }

        val secondaryProgress = if (!wide) slideProgress.value.coerceIn(0f, 1f) else 0f
        val activeCompactSecondary = displayedSecondary
        val settingsProgress = if (!wide && activeCompactSecondary?.isSettingsSubpage == true) {
            secondaryProgress
        } else {
            0f
        }
        val mediaDetailProgress = if (!wide && activeCompactSecondary != null && !activeCompactSecondary.isSettingsSubpage) {
            secondaryProgress
        } else {
            0f
        }

        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedTransitionScope = this
            CompositionLocalProvider(LocalSharedTransitionActive provides isPlayerTransitionRunning) {
            // Background shell (primary tabs + bottom bar/rail + independent secondary pages)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(playerBackdrop),
            ) {
                if (wide) {
                    WideScaffold(
                        state = state,
                        controller = controller,
                        searchFocusRequest = searchFocusRequest,
                        activeSecondary = activeSecondary,
                        backdrop = primaryBackdrop,
                        secondaryStateProvider = ::snapshotStateFor,
                    )
                } else {
                    // Layer 1A: Primary tab shell + bottom navigation bar with parallax & dim scrim
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = -containerWidthPx * SecondaryParallaxFraction * secondaryProgress
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .layerBackdrop(primaryBackdrop),
                        ) {
                            NarrowScaffold(
                                state = state,
                                controller = controller,
                                searchFocusRequest = searchFocusRequest,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                                )
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 8.dp),
                        ) {
                            LiquidBottomBar(
                                selectedTab = state.selectedTab,
                                onTabSelected = controller::selectTab,
                                backdrop = primaryBackdrop,
                                glassEnabled = glassBottomBar,
                                widthFraction = state.appearance.effectiveGlassBottomBarWidthFraction,
                            )
                        }

                        if (secondaryProgress > 0.001f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = secondaryProgress }
                                    .background(Color.Black.copy(alpha = if (isDark) 0.22f else 0.12f)),
                            )
                        }
                    }

                    // Layer 1B: Independent full-screen secondary page sliding over primary shell & bottom bar
                    val secondaryToRender = activeCompactSecondary
                    if (secondaryToRender != null) {
                        val isTransitioning = secondaryProgress < 0.999f
                        val surfaceShape = if (isTransitioning) SecondaryRoundedEdge else RectangleShape
                        val surfaceElevation = if (isTransitioning) 18.dp else 0.dp
                        val secondaryBottomPadding = if (secondaryToRender.isSettingsSubpage || currentTrack == null) {
                            0.dp
                        } else {
                            88.dp
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = containerWidthPx * (1f - secondaryProgress)
                                    alpha = 0.96f + 0.04f * secondaryProgress
                                }
                                .shadow(
                                    elevation = surfaceElevation,
                                    shape = surfaceShape,
                                    clip = false,
                                )
                                .clip(surfaceShape)
                                .background(AppSurfaces.pageContainerColor)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                )
                                .pointerInput(secondaryToRender, containerWidthPx, edgeWidthPx) {
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        if (down.position.x > edgeWidthPx) return@awaitEachGesture
                                        val pointerId = down.id
                                        var totalDx = 0f
                                        var totalDy = 0f
                                        var dragging = false
                                        val velocityTracker = VelocityTracker()
                                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                            if (!change.pressed) {
                                                if (dragging) {
                                                    val vx = velocityTracker.calculateVelocity().x
                                                    val shouldPop = slideProgress.value < SecondaryPopThreshold || vx > SecondaryFlingVelocityPx
                                                    if (shouldPop) {
                                                        scope.launch {
                                                            slideProgress.animateTo(0f, animationSpec = SecondaryExitFloatSpec)
                                                            popSecondaryPage(secondaryToRender, controller)
                                                        }
                                                    } else {
                                                        scope.launch {
                                                            slideProgress.animateTo(1f, animationSpec = SecondaryEnterFloatSpec)
                                                        }
                                                    }
                                                }
                                                break
                                            }
                                            val delta = change.position - change.previousPosition
                                            totalDx += delta.x
                                            totalDy += delta.y
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            if (!dragging) {
                                                if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                                    break
                                                }
                                                if (totalDx > touchSlop && totalDx > abs(totalDy)) {
                                                    dragging = true
                                                    change.consume()
                                                    val next = (1f - totalDx / containerWidthPx).coerceIn(0f, 1f)
                                                    scope.launch { slideProgress.snapTo(next) }
                                                }
                                            } else {
                                                change.consume()
                                                val next = (1f - totalDx / containerWidthPx).coerceIn(0f, 1f)
                                                scope.launch { slideProgress.snapTo(next) }
                                            }
                                        }
                                    }
                                },
                        ) {
                            CompositionLocalProvider(LocalKaoriContentBottomPadding provides secondaryBottomPadding) {
                                AnimatedContent(
                                    targetState = secondaryToRender,
                                    transitionSpec = {
                                        (fadeIn(motionScheme.defaultEffectsSpec()) + slideInHorizontally(
                                            animationSpec = motionScheme.defaultSpatialSpec(),
                                        ) { it / 10 }) togetherWith (fadeOut(motionScheme.fastEffectsSpec()) + slideOutHorizontally(
                                            animationSpec = motionScheme.fastSpatialSpec(),
                                        ) { -it / 14 })
                                    },
                                    label = "CompactSecondaryContent",
                                ) { page ->
                                    SecondaryPageContent(
                                        page = page,
                                        state = snapshotStateFor(page),
                                        controller = controller,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Lightweight translucent dim scrim behind NowPlayingScreen (no full-screen GPU scale/alpha blit)
            if (nowPlayingScrimAlpha > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = nowPlayingScrimAlpha)),
                )
            }

            // Layer 2: Floating PlayerBar <-> Full-screen NowPlayingScreen with Shared Elements
            playerTransition.AnimatedContent(
                transitionSpec = {
                    fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                        fadeOut(motionScheme.fastEffectsSpec()) using
                        SizeTransform(clip = false)
                },
                modifier = Modifier.fillMaxSize(),
            ) { expandedNowPlaying ->
                val animatedVisibilityScope = this
                if (expandedNowPlaying) {
                    NowPlayingScreen(
                        state = state,
                        controller = controller,
                        backProgress = nowPlayingBackProgress.value,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                } else if (currentTrack != null) {
                    val miniQueueVisible = state.queueOpen && !state.nowPlayingOpen
                    if (wide) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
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
                                        enter = fadeIn(motionScheme.defaultEffectsSpec()) +
                                            slideInVertically(motionScheme.defaultSpatialSpec()) { it / 4 },
                                        exit = fadeOut(motionScheme.fastEffectsSpec()) +
                                            slideOutVertically(motionScheme.fastSpatialSpec()) { it / 4 },
                                    ) {
                                        QueuePanel(
                                            tracks = state.queue,
                                            currentTrack = currentTrack,
                                            isPlaying = state.isPlaying,
                                            backdrop = playerBackdrop,
                                            glassEnabled = glassPanels,
                                            onClose = controller::closeQueue,
                                            onSelectTrack = { index -> controller.playTrack(index) },
                                            onRemoveTrack = controller::removeFromQueue,
                                            onClearQueue = controller::clearQueue,
                                            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                                        )
                                    }
                                    PlayerBar(
                                        track = currentTrack,
                                        isPlaying = state.isPlaying,
                                        backdrop = playerBackdrop,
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
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                    )
                                }
                            }
                        }
                    } else if (settingsProgress < 0.99f) {
                        val playerOffsetY = (-bottomBarClearancePx * (1f - mediaDetailProgress)).roundToInt()
                        val playerOffsetX = (-containerWidthPx * SecondaryParallaxFraction * settingsProgress).roundToInt()
                        val playerAlpha = (1f - settingsProgress * 1.35f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                                    )
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = 8.dp)
                                    .offset { IntOffset(x = playerOffsetX, y = playerOffsetY) }
                                    .graphicsLayer { alpha = playerAlpha },
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AnimatedVisibility(
                                    visible = miniQueueVisible,
                                    enter = fadeIn(motionScheme.defaultEffectsSpec()) +
                                        slideInVertically(motionScheme.defaultSpatialSpec()) { it / 4 },
                                    exit = fadeOut(motionScheme.fastEffectsSpec()) +
                                        slideOutVertically(motionScheme.fastSpatialSpec()) { it / 4 },
                                ) {
                                    QueuePanel(
                                        tracks = state.queue,
                                        currentTrack = currentTrack,
                                        isPlaying = state.isPlaying,
                                        backdrop = playerBackdrop,
                                        glassEnabled = glassPanels,
                                        onClose = controller::closeQueue,
                                        onSelectTrack = { index -> controller.playTrack(index) },
                                        onRemoveTrack = controller::removeFromQueue,
                                        onClearQueue = controller::clearQueue,
                                    )
                                }
                                PlayerBar(
                                    track = currentTrack,
                                    isPlaying = state.isPlaying,
                                    backdrop = playerBackdrop,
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
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        AnimatedVisibility(
            visible = state.nowPlayingOpen && state.queueOpen && currentTrack != null,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            val activeTrack = lastQueueTrack ?: currentTrack ?: return@AnimatedVisibility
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
                onMoveTrack = controller::moveQueueItem,
                onRemoveTrack = controller::removeFromQueue,
                onClearQueue = controller::clearQueue,
                sleepTimerRemainingSeconds = state.sleepTimerRemainingSeconds,
                onSelectSleepTimer = controller::setSleepTimer,
                animatedVisibilityScope = this,
            )
        }

        AnimatedVisibility(
            visible = state.artistPickerTrack != null,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            val pickerTrack = lastArtistPickerTrack ?: return@AnimatedVisibility
            ArtistPickerSheet(
                track = pickerTrack,
                onDismiss = controller::closeArtistPicker,
                onSelectArtist = { name, id -> controller.openArtist(name, id) },
                onSelectAlbum = pickerTrack.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                    { controller.jumpToAlbum(albumId) }
                },
                animatedVisibilityScope = this,
            )
        }

        AnimatedVisibility(
            visible = state.trackActionsTrack != null,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            val actionsTrack = lastTrackActionsTrack ?: return@AnimatedVisibility
            val artistCandidates = trackArtistCandidates(actionsTrack)
            val albumId = actionsTrack.albumId?.takeIf { it.isNotBlank() }
            TrackActionsSheet(
                track = actionsTrack,
                lyricsOpen = state.nowPlayingOpen && state.nowPlayingLyricsOpen,
                onDismiss = controller::closeTrackActions,
                onPlayNext = {
                    controller.closeTrackActions()
                    controller.playNext(actionsTrack)
                },
                onAddToQueue = {
                    controller.closeTrackActions()
                    controller.addToQueue(actionsTrack)
                },
                onAddToPlaylist = { controller.openAddToPlaylist(actionsTrack) },
                onOpenCredits = { controller.openCredits(actionsTrack) },
                onToggleLyrics = when {
                    state.nowPlayingOpen -> {
                        {
                            controller.closeTrackActions()
                            controller.toggleNowPlayingLyrics()
                        }
                    }
                    state.currentTrack?.id == actionsTrack.id -> {
                        {
                            controller.closeTrackActions()
                            controller.openNowPlaying()
                            controller.setNowPlayingLyricsOpen(true)
                        }
                    }
                    else -> null
                },
                onToggleStar = {
                    controller.closeTrackActions()
                    controller.toggleTrackStar(actionsTrack)
                },
                onOpenQueue = if (state.queue.isNotEmpty()) {
                    {
                        controller.closeTrackActions()
                        if (!state.queueOpen) controller.toggleQueue()
                    }
                } else {
                    null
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
                animatedVisibilityScope = this,
            )
        }

        AnimatedVisibility(
            visible = state.addToPlaylistTrack != null,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            val targetTrack = lastAddToPlaylistTrack ?: return@AnimatedVisibility
            AddToPlaylistSheet(
                track = targetTrack,
                playlists = state.libraryPlaylists,
                loading = LibrarySection.Playlists in state.loadingLibrarySections,
                submitting = state.addToPlaylistSubmitting,
                error = state.addToPlaylistError,
                errorIsCredential = state.addToPlaylistErrorIsCredential,
                onDismiss = controller::closeAddToPlaylist,
                onSelectPlaylist = { playlist ->
                    controller.addTrackToPlaylist(playlist.id, targetTrack)
                },
                onCreatePlaylistAndAdd = { name ->
                    controller.createPlaylistAndAddTrack(name, targetTrack)
                },
                onGoToSettings = {
                    controller.closeAddToPlaylist()
                    controller.closeNowPlaying()
                    controller.selectTab(KaoriTab.Settings)
                },
                animatedVisibilityScope = this,
            )
        }

        AnimatedVisibility(
            visible = state.creditsTrack != null,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            val creditsTrack = lastCreditsTrack ?: return@AnimatedVisibility
            CreditsSheet(
                track = creditsTrack,
                onDismiss = controller::closeCredits,
                onPersonClick = { name, id -> controller.openArtist(name, id) },
                animatedVisibilityScope = this,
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
        if (state.currentTrack != null) CompactBottomBarClearance else 0.dp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .padding(top = 8.dp),
    ) {
        CompositionLocalProvider(LocalKaoriContentBottomPadding provides contentBottomPadding) {
            PrimaryTabContent(
                state = state,
                controller = controller,
                searchFocusRequest = searchFocusRequest,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideScaffold(
    state: KaoriUiState,
    controller: KaoriAppController,
    searchFocusRequest: Int,
    activeSecondary: SecondaryPage?,
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop,
    secondaryStateProvider: (SecondaryPage) -> KaoriUiState,
) {
    val motionScheme = MaterialTheme.motionScheme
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
                .layerBackdrop(backdrop),
        ) {
            CompositionLocalProvider(LocalKaoriContentBottomPadding provides contentBottomPadding) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End),
                        )
                        .padding(top = 14.dp),
                ) {
                    PrimaryTabContent(
                        state = state,
                        controller = controller,
                        searchFocusRequest = searchFocusRequest,
                    )
                }

                AnimatedContent(
                    targetState = activeSecondary,
                    transitionSpec = {
                        if (targetState != null && initialState == null) {
                            (slideInHorizontally(SecondaryEnterOffsetSpec) { it / 6 } +
                                fadeIn(tween(320, easing = SecondaryEnterEasing))) togetherWith
                                fadeOut(tween(180, easing = SecondaryExitEasing))
                        } else if (targetState == null && initialState != null) {
                            fadeIn(tween(220, easing = SecondaryEnterEasing)) togetherWith
                                (slideOutHorizontally(SecondaryExitOffsetSpec) { it / 6 } +
                                    fadeOut(tween(220, easing = SecondaryExitEasing)))
                        } else {
                            (slideInHorizontally(SecondaryEnterOffsetSpec) { it / 8 } +
                                fadeIn(tween(280, easing = SecondaryEnterEasing))) togetherWith
                                (slideOutHorizontally(SecondaryExitOffsetSpec) { -it / 10 } +
                                    fadeOut(tween(200, easing = SecondaryExitEasing)))
                        }
                    },
                    label = "WideSecondaryContent",
                ) { page ->
                    if (page != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AppSurfaces.pageContainerColor)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                ),
                        ) {
                            SecondaryPageContent(
                                page = page,
                                state = secondaryStateProvider(page),
                                controller = controller,
                            )
                        }
                    }
                }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PrimaryTabContent(
    state: KaoriUiState,
    controller: KaoriAppController,
    searchFocusRequest: Int,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = state.selectedTab,
        transitionSpec = {
            (fadeIn(motionScheme.defaultEffectsSpec()) + scaleIn(
                initialScale = 0.985f,
                animationSpec = motionScheme.defaultSpatialSpec(),
            )) togetherWith fadeOut(motionScheme.fastEffectsSpec())
        },
        label = "PrimaryTabContent",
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

@Composable
private fun SecondaryPageContent(
    page: SecondaryPage,
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    when (page) {
        is SecondaryPage.Settings -> SettingsSubpageScreen(
            section = page.section,
            state = state,
            controller = controller,
        )
        is SecondaryPage.Album -> AlbumDetailScreen(state = state, controller = controller)
        is SecondaryPage.Playlist -> PlaylistDetailScreen(state = state, controller = controller)
        is SecondaryPage.Artist -> ArtistDetailScreen(state = state, controller = controller)
    }
}
