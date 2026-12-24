package com.kaori.shared.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CornerSize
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kaori.shared.core.index.CreditMatch
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.state.DetailRoute
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.state.LibrarySection
import com.kaori.shared.state.SettingsSection
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.generated.KaoriPaletteId
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.components.AddToPlaylistSheet
import com.kaori.shared.ui.components.ArtistPickerSheet
import com.kaori.shared.ui.components.CreditsSheet
import com.kaori.shared.ui.components.KaoriSwipeEdgeLeft
import com.kaori.shared.ui.components.LiquidBottomBar
import com.kaori.shared.ui.components.M3EmphasizedEnterFloatSpec
import com.kaori.shared.ui.components.M3EmphasizedExitFloatSpec
import com.kaori.shared.ui.components.M3EmphasizedFloatSpec
import com.kaori.shared.ui.components.NowPlayingPull
import com.kaori.shared.ui.components.PlayerBar
import com.kaori.shared.ui.components.PredictiveBackCornerRadius
import com.kaori.shared.ui.components.PredictiveBackMargin
import com.kaori.shared.ui.components.PredictiveBackPopThreshold
import com.kaori.shared.ui.components.QueueOverlaySheet
import com.kaori.shared.ui.components.QueuePanel
import com.kaori.shared.ui.components.SecondaryTransitionMode
import com.kaori.shared.ui.components.TopErrorMessageHost
import com.kaori.shared.ui.components.TrackActionsSheet
import com.kaori.shared.ui.components.computeFadeForwardsBackground
import com.kaori.shared.ui.components.computeFadeForwardsForeground
import com.kaori.shared.ui.components.computePredictiveBackBackgroundCommit
import com.kaori.shared.ui.components.computePredictiveBackBackgroundDrag
import com.kaori.shared.ui.components.computePredictiveBackForegroundCommit
import com.kaori.shared.ui.components.computePredictiveBackForegroundDrag
import com.kaori.shared.ui.components.fadeForwardsContentTransform
import com.kaori.shared.ui.components.mainBottomBarBottomInset
import com.kaori.shared.ui.components.shouldShowArtistPicker
import com.kaori.shared.ui.components.trackArtistCandidates
import com.kaori.shared.ui.icons.KaoriBrandLogo
import com.kaori.shared.ui.icons.KaoriIcons
import com.kaori.shared.ui.icons.KaoriLogoSakuraPink
import com.kaori.shared.ui.icons.icon
import com.kaori.shared.ui.platform.KaoriBackHandler
import com.kaori.shared.ui.platform.KaoriPredictiveBackHandler
import com.kaori.shared.ui.screens.AlbumDetailScreen
import com.kaori.shared.ui.screens.ArtistDetailScreen
import com.kaori.shared.ui.screens.CachedTracksScreen
import com.kaori.shared.ui.screens.HomeScreen
import com.kaori.shared.ui.screens.LibraryScreen
import com.kaori.shared.ui.screens.NowPlayingScreen
import com.kaori.shared.ui.screens.PlaylistDetailScreen
import com.kaori.shared.ui.screens.SearchScreen
import com.kaori.shared.ui.screens.SettingsScreen
import com.kaori.shared.ui.screens.SettingsSubpageScreen
import com.kaori.shared.ui.screens.StarredTracksScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs

private val WideBreakpoint = 840.dp
private val SecondaryEdgeSwipeWidth = 24.dp
private val CompactBottomBarClearance = 72.dp
private const val SecondaryFlingVelocityPx = 1200f
private val PredictiveBackCardShadow = 18.dp

val LocalKaoriContentBottomPadding = compositionLocalOf { 0.dp }
val LocalSharedTransitionActive = compositionLocalOf { false }

internal sealed interface SecondaryPage {
    val isSettingsSubpage: Boolean get() = false

    data class Settings(val section: SettingsSection) : SecondaryPage {
        override val isSettingsSubpage: Boolean = true
    }

    data class Album(val albumId: String) : SecondaryPage
    data class Playlist(val playlistId: String) : SecondaryPage
    data class Artist(val name: String, val id: String?) : SecondaryPage
    data object Starred : SecondaryPage
    data object Cached : SecondaryPage
}

internal fun resolveSecondaryPage(state: KaoriUiState): SecondaryPage? {
    when (val route = state.activeDetailRoute) {
        is DetailRoute.Artist -> return SecondaryPage.Artist(route.name, route.artistId)
        is DetailRoute.Playlist -> return SecondaryPage.Playlist(route.playlistId)
        is DetailRoute.Album -> return SecondaryPage.Album(route.albumId)
        null -> Unit
    }
    return when {
        state.artistDetailName != null -> SecondaryPage.Artist(state.artistDetailName, state.artistDetailId)
        state.playlistDetailId != null -> SecondaryPage.Playlist(state.playlistDetailId)
        state.albumDetailId != null -> SecondaryPage.Album(state.albumDetailId)
        state.starredOpen -> SecondaryPage.Starred
        state.cachedOpen -> SecondaryPage.Cached
        state.settingsSection != null -> SecondaryPage.Settings(state.settingsSection)
        else -> null
    }
}

private fun popSecondaryPage(page: SecondaryPage, controller: KaoriAppController) {
    when (page) {
        is SecondaryPage.Artist -> controller.closeArtist()
        is SecondaryPage.Playlist -> controller.closePlaylist()
        is SecondaryPage.Album -> controller.closeAlbum()
        SecondaryPage.Starred -> controller.closeStarred()
        SecondaryPage.Cached -> controller.closeCached()
        is SecondaryPage.Settings -> controller.closeSettingsSection()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun KaoriShell(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val contentBackdrop = rememberLayerBackdrop()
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
    val secondaryCommitProgress = remember { Animatable(0f) }
    var secondaryTransitionMode by remember { mutableStateOf(SecondaryTransitionMode.FadeForwards) }
    var secondarySwipeEdge by remember { mutableIntStateOf(KaoriSwipeEdgeLeft) }
    var secondaryTouchDeltaY by remember { mutableFloatStateOf(0f) }
    var secondaryCommitStartDrag by remember { mutableFloatStateOf(0f) }
    var secondaryCommitStartDeltaY by remember { mutableFloatStateOf(0f) }
    var secondaryCommitSwipeEdge by remember { mutableIntStateOf(KaoriSwipeEdgeLeft) }

    val nowPlayingBackProgress = remember { Animatable(0f) }
    val nowPlayingPull = remember(scope) { NowPlayingPull(scope) }
    val nowPlayingCommitProgress = remember { Animatable(0f) }
    var nowPlayingCommitting by remember { mutableStateOf(false) }
    var nowPlayingSwipeEdge by remember { mutableIntStateOf(KaoriSwipeEdgeLeft) }
    var nowPlayingTouchDeltaY by remember { mutableFloatStateOf(0f) }
    var nowPlayingCommitStartDrag by remember { mutableFloatStateOf(0f) }
    var nowPlayingCommitStartDeltaY by remember { mutableFloatStateOf(0f) }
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
            secondaryTransitionMode = SecondaryTransitionMode.FadeForwards
            secondaryTouchDeltaY = 0f
            secondaryCommitProgress.snapTo(0f)
            slideProgress.animateTo(1f, animationSpec = M3EmphasizedEnterFloatSpec)
        } else if (displayedSecondary != null) {
            if (secondaryTransitionMode == SecondaryTransitionMode.PredictiveBackCommit) {
                secondaryCommitProgress.snapTo(0f)
                secondaryCommitProgress.animateTo(1f, animationSpec = M3EmphasizedFloatSpec)
            } else {
                secondaryTransitionMode = SecondaryTransitionMode.FadeForwards
                slideProgress.animateTo(0f, animationSpec = M3EmphasizedExitFloatSpec)
            }
            if (currentActiveSecondary == null) {
                displayedSecondary = null
                secondaryTransitionMode = SecondaryTransitionMode.FadeForwards
                secondaryTouchDeltaY = 0f
                slideProgress.snapTo(0f)
                secondaryCommitProgress.snapTo(0f)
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
        if (nowPlayingVisible) {
            nowPlayingPull.reset()
            nowPlayingCommitting = false
            nowPlayingBackProgress.snapTo(0f)
            nowPlayingCommitProgress.snapTo(0f)
            nowPlayingTouchDeltaY = 0f
        }
    }

    val hasPlayerOverlay = state.addToPlaylistTrack != null ||
        state.trackActionsTrack != null ||
        state.artistPickerTrack != null ||
        state.creditsTrack != null ||
        state.queueOpen
    val hasModalOverlay = hasPlayerOverlay || state.nowPlayingLyricsOpen
    LaunchedEffect(hasPlayerOverlay, state.nowPlayingLyricsOpen) {
        if (nowPlayingVisible) nowPlayingPull.reset()
    }

    // LIFO order: secondary page (lowest) -> now playing -> modals/sheets/lyrics (highest)
    KaoriPredictiveBackHandler(
        enabled = activeSecondary != null,
        onProgress = {},
        onCancel = {
            scope.launch {
                slideProgress.animateTo(1f, animationSpec = M3EmphasizedEnterFloatSpec)
                secondaryTransitionMode = SecondaryTransitionMode.FadeForwards
                secondaryTouchDeltaY = 0f
            }
        },
        onBack = {
            val target = activeSecondary ?: return@KaoriPredictiveBackHandler
            val drag = (1f - slideProgress.value).coerceIn(0f, 1f)
            if (drag > 0.001f) {
                secondaryCommitStartDrag = drag
                secondaryCommitStartDeltaY = secondaryTouchDeltaY
                secondaryCommitSwipeEdge = secondarySwipeEdge
                secondaryTransitionMode = SecondaryTransitionMode.PredictiveBackCommit
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    secondaryCommitProgress.snapTo(0f)
                }
            }
            popSecondaryPage(target, controller)
        },
        onProgressWithEdge = { progress, swipeEdge, touchDeltaY ->
            secondaryTransitionMode = SecondaryTransitionMode.PredictiveBackDrag
            secondarySwipeEdge = swipeEdge
            secondaryTouchDeltaY = touchDeltaY
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                slideProgress.snapTo((1f - progress).coerceIn(0f, 1f))
            }
        },
    )
    KaoriPredictiveBackHandler(
        enabled = nowPlayingVisible && !hasModalOverlay,
        onProgress = {},
        onCancel = {
            scope.launch {
                nowPlayingBackProgress.animateTo(0f, animationSpec = M3EmphasizedEnterFloatSpec)
                nowPlayingTouchDeltaY = 0f
            }
        },
        onBack = {
            nowPlayingPull.reset()
            val drag = nowPlayingBackProgress.value.coerceIn(0f, 1f)
            if (drag > 0.001f) {
                nowPlayingCommitStartDrag = drag
                nowPlayingCommitStartDeltaY = nowPlayingTouchDeltaY
                nowPlayingCommitting = true
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    nowPlayingCommitProgress.snapTo(0f)
                }
                scope.launch {
                    nowPlayingCommitProgress.animateTo(1f, animationSpec = M3EmphasizedFloatSpec)
                }
            }
            controller.closeNowPlaying()
        },
        onProgressWithEdge = { progress, swipeEdge, touchDeltaY ->
            if (nowPlayingPull.offsetPx > 0f) nowPlayingPull.reset()
            nowPlayingCommitting = false
            nowPlayingSwipeEdge = swipeEdge
            nowPlayingTouchDeltaY = touchDeltaY
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                nowPlayingBackProgress.snapTo(progress.coerceIn(0f, 1f))
            }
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

    val nowPlayingScrimBase by animateFloatAsState(
        targetValue = if (nowPlayingVisible) (if (isDark) 0.36f else 0.22f) else 0f,
        animationSpec = M3EmphasizedFloatSpec,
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
        is SecondaryPage.Settings, SecondaryPage.Starred, SecondaryPage.Cached -> state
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
        val playerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val edgeWidthPx = with(density) { SecondaryEdgeSwipeWidth.toPx() }
        val predictiveMarginPx = with(density) { PredictiveBackMargin.toPx() }
        val predictiveCornerPx = with(density) { PredictiveBackCornerRadius.toPx() }
        val predictiveCardShadowPx = with(density) { PredictiveBackCardShadow.toPx() }

        val secondaryProgress = if (!wide) slideProgress.value.coerceIn(0f, 1f) else 0f
        val activeCompactSecondary = displayedSecondary
        val effectiveSecondaryVisibility = if (wide || activeCompactSecondary == null) {
            0f
        } else if (secondaryTransitionMode == SecondaryTransitionMode.PredictiveBackCommit) {
            lerp(1f - secondaryCommitStartDrag, 0f, secondaryCommitProgress.value.coerceIn(0f, 1f))
        } else {
            secondaryProgress
        }
        val settingsProgress = if (!wide && activeCompactSecondary?.isSettingsSubpage == true) {
            effectiveSecondaryVisibility
        } else {
            0f
        }
        val mediaDetailProgress = if (!wide && activeCompactSecondary != null && !activeCompactSecondary.isSettingsSubpage) {
            effectiveSecondaryVisibility
        } else {
            0f
        }
        val backdropOnSecondary = !wide &&
            activeCompactSecondary != null &&
            secondaryTransitionMode == SecondaryTransitionMode.FadeForwards &&
            secondaryProgress >= 0.999f

        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedTransitionScope = this
            CompositionLocalProvider(LocalSharedTransitionActive provides isPlayerTransitionRunning) {
            // Background shell (single flattened LayerBackdrop shared by bottom bar, player bar & queue panel)
            Box(modifier = Modifier.fillMaxSize()) {
                if (wide) {
                    WideScaffold(
                        state = state,
                        controller = controller,
                        searchFocusRequest = searchFocusRequest,
                        activeSecondary = activeSecondary,
                        backdrop = contentBackdrop,
                        secondaryStateProvider = ::snapshotStateFor,
                    )
                } else {
                    // Layer 1A: Primary tab shell + bottom navigation bar with FadeForwards / PredictiveBack reveal
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val bg = when {
                                    activeCompactSecondary == null -> null
                                    secondaryTransitionMode == SecondaryTransitionMode.PredictiveBackDrag ->
                                        computePredictiveBackBackgroundDrag(1f - secondaryProgress)
                                    secondaryTransitionMode == SecondaryTransitionMode.PredictiveBackCommit ->
                                        computePredictiveBackBackgroundCommit(
                                            commitProgress = secondaryCommitProgress.value,
                                            startDragProgress = secondaryCommitStartDrag,
                                        )
                                    else -> computeFadeForwardsBackground(
                                        progress = secondaryProgress,
                                        widthPx = size.width,
                                        isDark = isDark,
                                    )
                                }
                                translationX = bg?.translationX ?: 0f
                                scaleX = bg?.scale ?: 1f
                                scaleY = bg?.scale ?: 1f
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (!backdropOnSecondary) {
                                        Modifier.layerBackdrop(contentBackdrop)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            NarrowScaffold(
                                state = state,
                                controller = controller,
                                searchFocusRequest = searchFocusRequest,
                            )
                        }

                        if (!backdropOnSecondary) {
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
                                    backdrop = contentBackdrop,
                                    glassEnabled = glassBottomBar,
                                    widthFraction = state.appearance.effectiveGlassBottomBarWidthFraction,
                                )
                            }
                        }

                        if (activeCompactSecondary != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = when (secondaryTransitionMode) {
                                            SecondaryTransitionMode.PredictiveBackDrag ->
                                                computePredictiveBackBackgroundDrag(1f - secondaryProgress).scrimAlpha
                                            SecondaryTransitionMode.PredictiveBackCommit ->
                                                computePredictiveBackBackgroundCommit(
                                                    commitProgress = secondaryCommitProgress.value,
                                                    startDragProgress = secondaryCommitStartDrag,
                                                ).scrimAlpha
                                            SecondaryTransitionMode.FadeForwards ->
                                                computeFadeForwardsBackground(
                                                    progress = secondaryProgress,
                                                    widthPx = size.width,
                                                    isDark = isDark,
                                                ).scrimAlpha
                                        }
                                    }
                                    .background(Color.Black),
                            )
                        }
                    }

                    // Layer 1B: Independent full-screen secondary page (FadeForwards + native Predictive Back)
                    val secondaryToRender = activeCompactSecondary
                    if (secondaryToRender != null) {
                        val secondaryBottomPadding = if (secondaryToRender.isSettingsSubpage || currentTrack == null) {
                            0.dp
                        } else {
                            88.dp
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val fg = when (secondaryTransitionMode) {
                                        SecondaryTransitionMode.PredictiveBackDrag ->
                                            computePredictiveBackForegroundDrag(
                                                dragProgress = 1f - secondaryProgress,
                                                swipeEdge = secondarySwipeEdge,
                                                touchDeltaY = secondaryTouchDeltaY,
                                                widthPx = size.width,
                                                heightPx = size.height,
                                                marginPx = predictiveMarginPx,
                                                maxCornerRadiusPx = predictiveCornerPx,
                                            )
                                        SecondaryTransitionMode.PredictiveBackCommit ->
                                            computePredictiveBackForegroundCommit(
                                                commitProgress = secondaryCommitProgress.value,
                                                startDragProgress = secondaryCommitStartDrag,
                                                swipeEdge = secondaryCommitSwipeEdge,
                                                startTouchDeltaY = secondaryCommitStartDeltaY,
                                                widthPx = size.width,
                                                heightPx = size.height,
                                                marginPx = predictiveMarginPx,
                                                maxCornerRadiusPx = predictiveCornerPx,
                                            )
                                        SecondaryTransitionMode.FadeForwards ->
                                            computeFadeForwardsForeground(
                                                progress = secondaryProgress,
                                                widthPx = size.width,
                                            )
                                    }
                                    translationX = fg.translationX
                                    translationY = fg.translationY
                                    scaleX = fg.scale
                                    scaleY = fg.scale
                                    alpha = fg.alpha
                                    if (fg.cornerRadiusPx > 0.5f) {
                                        shape = RoundedCornerShape(CornerSize(fg.cornerRadiusPx))
                                        clip = true
                                        shadowElevation = predictiveCardShadowPx *
                                            (fg.cornerRadiusPx / predictiveCornerPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    } else {
                                        shape = RectangleShape
                                        clip = false
                                        shadowElevation = 0f
                                    }
                                }
                                .then(
                                    if (backdropOnSecondary) {
                                        Modifier.layerBackdrop(contentBackdrop)
                                    } else {
                                        Modifier
                                    },
                                )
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
                                                    val drag = (1f - slideProgress.value).coerceIn(0f, 1f)
                                                    val shouldPop = drag > PredictiveBackPopThreshold || vx > SecondaryFlingVelocityPx
                                                    if (shouldPop) {
                                                        secondaryCommitStartDrag = drag
                                                        secondaryCommitStartDeltaY = totalDy
                                                        secondaryCommitSwipeEdge = KaoriSwipeEdgeLeft
                                                        secondaryTransitionMode = SecondaryTransitionMode.PredictiveBackCommit
                                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                            secondaryCommitProgress.snapTo(0f)
                                                        }
                                                        popSecondaryPage(secondaryToRender, controller)
                                                    } else {
                                                        scope.launch {
                                                            slideProgress.animateTo(1f, animationSpec = M3EmphasizedEnterFloatSpec)
                                                            secondaryTransitionMode = SecondaryTransitionMode.FadeForwards
                                                            secondaryTouchDeltaY = 0f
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
                                                    secondaryTransitionMode = SecondaryTransitionMode.PredictiveBackDrag
                                                    secondarySwipeEdge = KaoriSwipeEdgeLeft
                                                    secondaryTouchDeltaY = totalDy
                                                    val next = (1f - totalDx / containerWidthPx).coerceIn(0f, 1f)
                                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                        slideProgress.snapTo(next)
                                                    }
                                                }
                                            } else {
                                                change.consume()
                                                secondaryTouchDeltaY = totalDy
                                                val next = (1f - totalDx / containerWidthPx).coerceIn(0f, 1f)
                                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                    slideProgress.snapTo(next)
                                                }
                                            }
                                        }
                                    }
                                },
                        ) {
                            CompositionLocalProvider(LocalKaoriContentBottomPadding provides secondaryBottomPadding) {
                                AnimatedContent(
                                    targetState = secondaryToRender,
                                    transitionSpec = { fadeForwardsContentTransform() },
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

            // Lightweight translucent dim scrim behind NowPlayingScreen (progress read purely in draw layer)
            if (nowPlayingVisible || isPlayerTransitionRunning || nowPlayingScrimBase > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val factor = if (nowPlayingCommitting) {
                                (1f - nowPlayingCommitProgress.value.coerceIn(0f, 1f)) *
                                    (1f - nowPlayingCommitStartDrag)
                            } else {
                                1f - nowPlayingBackProgress.value.coerceIn(0f, 1f)
                            }
                            val pullProgress = (nowPlayingPull.offsetPx / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            alpha = nowPlayingScrimBase * factor.coerceIn(0f, 1f) * (1f - pullProgress)
                        }
                        .background(Color.Black),
                )
            }

            // Layer 2: Floating PlayerBar <-> Full-screen NowPlayingScreen with Shared Elements
            playerTransition.AnimatedContent(
                transitionSpec = {
                    fadeIn(M3EmphasizedEnterFloatSpec) togetherWith
                        fadeOut(M3EmphasizedFloatSpec) using
                        SizeTransform(clip = false)
                },
                modifier = Modifier.fillMaxSize(),
            ) { expandedNowPlaying ->
                val animatedVisibilityScope = this
                if (expandedNowPlaying) {
                    NowPlayingScreen(
                        state = state,
                        controller = controller,
                        modifier = Modifier.graphicsLayer {
                            val fg = when {
                                nowPlayingCommitting -> computePredictiveBackForegroundCommit(
                                    commitProgress = nowPlayingCommitProgress.value,
                                    startDragProgress = nowPlayingCommitStartDrag,
                                    swipeEdge = nowPlayingSwipeEdge,
                                    startTouchDeltaY = nowPlayingCommitStartDeltaY,
                                    widthPx = size.width,
                                    heightPx = size.height,
                                    marginPx = predictiveMarginPx,
                                    maxCornerRadiusPx = predictiveCornerPx,
                                )
                                nowPlayingBackProgress.value > 0.001f -> computePredictiveBackForegroundDrag(
                                    dragProgress = nowPlayingBackProgress.value,
                                    swipeEdge = nowPlayingSwipeEdge,
                                    touchDeltaY = nowPlayingTouchDeltaY,
                                    widthPx = size.width,
                                    heightPx = size.height,
                                    marginPx = predictiveMarginPx,
                                    maxCornerRadiusPx = predictiveCornerPx,
                                )
                                else -> null
                            }
                            if (fg != null) {
                                translationX = fg.translationX
                                translationY = fg.translationY
                                scaleX = fg.scale
                                scaleY = fg.scale
                                alpha = fg.alpha
                                if (fg.cornerRadiusPx > 0.5f) {
                                    shape = RoundedCornerShape(CornerSize(fg.cornerRadiusPx))
                                    clip = true
                                    shadowElevation = predictiveCardShadowPx *
                                        (fg.cornerRadiusPx / predictiveCornerPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                } else {
                                    shape = RectangleShape
                                    clip = false
                                    shadowElevation = 0f
                                }
                            } else {
                                translationX = 0f
                                translationY = nowPlayingPull.offsetPx
                                scaleX = 1f
                                scaleY = 1f
                                alpha = 1f
                                shape = RectangleShape
                                clip = false
                                shadowElevation = 0f
                            }
                        },
                        backProgress = 0f,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        dragDismissEnabled = nowPlayingVisible && !wide && !hasPlayerOverlay && !isPlayerTransitionRunning,
                        onDismissDrag = { delta ->
                            if (nowPlayingCommitting || nowPlayingBackProgress.value > 0.001f) {
                                0f
                            } else {
                                nowPlayingPull.dragBy(delta, playerHeightPx)
                            }
                        },
                        onDismissDragEnd = { velocity ->
                            if (nowPlayingCommitting || nowPlayingBackProgress.value > 0.001f) {
                                false
                            } else {
                                nowPlayingPull.release(velocity, playerHeightPx, density.density, controller::closeNowPlaying)
                            }
                        },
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
                                            backdrop = contentBackdrop,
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
                                        backdrop = contentBackdrop,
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
                                    .padding(bottom = 8.dp + CompactBottomBarClearance * (1f - mediaDetailProgress))
                                    .graphicsLayer {
                                        val isSettings = activeCompactSecondary?.isSettingsSubpage == true
                                        val isPredictive = secondaryTransitionMode != SecondaryTransitionMode.FadeForwards
                                        if (isSettings) {
                                            if (isPredictive) {
                                                val bg = if (secondaryTransitionMode == SecondaryTransitionMode.PredictiveBackCommit) {
                                                    computePredictiveBackBackgroundCommit(
                                                        commitProgress = secondaryCommitProgress.value,
                                                        startDragProgress = secondaryCommitStartDrag,
                                                    )
                                                } else {
                                                    computePredictiveBackBackgroundDrag(1f - secondaryProgress)
                                                }
                                                translationX = 0f
                                                scaleX = bg.scale
                                                scaleY = bg.scale
                                                alpha = (1f - settingsProgress).coerceIn(0f, 1f)
                                            } else {
                                                translationX = computeFadeForwardsBackground(
                                                    progress = settingsProgress,
                                                    widthPx = containerWidthPx,
                                                    isDark = isDark,
                                                ).translationX
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = (1f - settingsProgress * 1.35f).coerceIn(0f, 1f)
                                            }
                                        } else {
                                            translationX = 0f
                                            scaleX = 1f
                                            scaleY = 1f
                                            alpha = 1f
                                        }
                                    },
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
                                        backdrop = contentBackdrop,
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
                                    backdrop = contentBackdrop,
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
                        fadeForwardsContentTransform(
                            reverse = targetState == null && initialState != null,
                        )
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
    val paletteId = LocalKaoriResolvedTheme.current.palette.id
    val petalColor = if (paletteId == KaoriPaletteId.Sakura || paletteId == KaoriPaletteId.Orchid) {
        AppAccents.onFill.copy(alpha = 0.65f)
    } else {
        KaoriLogoSakuraPink
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(AppAccents.fill, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center,
        ) {
            KaoriBrandLogo(
                modifier = Modifier.size(30.dp),
                primaryColor = AppAccents.onFill,
                petalColor = petalColor,
                contentDescription = "Kaori",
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
            KaoriTab.Library -> LibraryScreen(
                state = state,
                controller = controller,
                onOpenCached = controller::openCached,
            )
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
        SecondaryPage.Starred -> StarredTracksScreen(
            state = state,
            controller = controller,
            onBack = controller::closeStarred,
        )
        SecondaryPage.Cached -> CachedTracksScreen(
            state = state,
            controller = controller,
            onBack = controller::closeCached,
        )
    }
}
