package com.kaori.shared.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.lyrics.LyricsSourceKind
import com.kaori.shared.core.lyrics.RichLyrics
import com.kaori.shared.core.lyrics.toRichLyrics
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.core.settings.LyricsAlignment
import com.kaori.shared.core.settings.LyricsFontScale
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.deriveArtworkTint
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.theme.usesPureBlackSurfaces
import com.kaori.shared.ui.components.DynamicLyricsView
import com.kaori.shared.ui.components.DynamicMeshBackground
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.PlayerSharedBoundsTransform
import com.kaori.shared.ui.components.comfortableLineHeight
import com.kaori.shared.ui.components.resolveActiveRichLyricIndex
import com.kaori.shared.ui.components.shouldShowArtistPicker
import com.kaori.shared.ui.components.trackArtistCandidates
import com.kaori.shared.ui.icons.KaoriIcons

private val NowPlayingWideBreakpoint = 840.dp

private data class TopContributor(
    val name: String,
    val id: String?,
    val rolesLabel: String,
)

internal fun resolveActiveLyricIndex(lyrics: Lyrics, positionMillis: Long): Int {
    if (!lyrics.synced || lyrics.lines.isEmpty()) return -1
    val effective = positionMillis + lyrics.offsetMillis
    var active = -1
    for (index in lyrics.lines.indices) {
        val start = lyrics.lines[index].startMillis ?: continue
        if (start <= effective) {
            active = index
        } else if (active >= 0) {
            break
        }
    }
    return active
}

private fun TextStyle.scaledLyricsStyle(scale: Float): TextStyle {
    if (scale == 1f) return this
    return copy(
        fontSize = (fontSize.value * scale).sp,
        lineHeight = (lineHeight.value * scale).sp,
    )
}

private fun LyricsAlignment.toTextAlign(): TextAlign = when (this) {
    LyricsAlignment.Start -> TextAlign.Start
    LyricsAlignment.Center -> TextAlign.Center
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
    modifier: Modifier = Modifier,
    backProgress: Float = 0f,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    dragDismissEnabled: Boolean = false,
    onDismissDrag: (Float) -> Float = { 0f },
    onDismissDragEnd: (Float) -> Boolean = { false },
    onOpenAudioInfo: () -> Unit = {},
) {
    val track = state.currentTrack ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.usesDarkSurfaces()
    val pureBlack = scheme.usesPureBlackSurfaces()
    val pageBase = AppSurfaces.pageContainerColor
    val artworkTint = if (state.playbackPreferences.artworkDynamicColorEnabled && state.artworkSeedArgb != null) {
        deriveArtworkTint(state.artworkSeedArgb, darkTheme = dark)
    } else {
        null
    }
    val rawLyricsCardTint = if (artworkTint != null) {
        val alpha = when {
            pureBlack -> 0.22f
            dark -> 0.32f
            else -> 0.20f
        }
        artworkTint.copy(alpha = alpha)
    } else {
        AppSurfaces.cardContainerColor
    }
    val lyricsCardTint by animateColorAsState(
        targetValue = rawLyricsCardTint,
        animationSpec = tween(420),
        label = "NowPlayingLyricsCardTint",
    )

    val latestPlayback by rememberUpdatedState(state.playback)
    val positionMillisProvider = remember { { latestPlayback.positionMillis } }
    val durationMillisProvider = remember { { latestPlayback.durationMillis } }
    val effectiveRichLyrics = state.richLyrics ?: remember(state.currentLyrics) {
        state.currentLyrics?.toRichLyrics()
    }
    val lyricsPrefs = state.playbackPreferences
    val isPlaybackLoading = state.playback.status == PlaybackStatus.Loading
    val onToggleFurigana = remember(controller) {
        {
            controller.updatePlaybackPreferences {
                it.copy(japaneseFuriganaEnabled = !it.japaneseFuriganaEnabled)
            }
        }
    }
    val onToggleTranslation = remember(controller) {
        {
            controller.updatePlaybackPreferences {
                it.copy(showLyricsTranslation = !it.showLyricsTranslation)
            }
        }
    }

    val onArtistClick = {
        val candidates = trackArtistCandidates(track)
        if (shouldShowArtistPicker(track)) {
            controller.openArtistPicker(track)
        } else {
            val single = candidates.firstOrNull()
            if (single != null) {
                controller.openArtist(single.name, single.id.takeIf { it.isNotBlank() })
            } else {
                controller.openCredits(track)
            }
        }
    }

    val containerSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_container_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillBounds,
                    alignment = Alignment.Center,
                ),
            )
        }
    } else {
        Modifier
    }
    val artworkSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "player_artwork_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
            )
        }
    } else {
        Modifier
    }
    val titleSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_title_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.CenterStart,
                ),
            )
        }
    } else {
        Modifier
    }
    val artistSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "player_artist_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.CenterStart,
                ),
            )
        }
    } else {
        Modifier
    }
    val playSharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "player_play_${track.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = PlayerSharedBoundsTransform,
            )
        }
    } else {
        Modifier
    }

    val clampedBack = backProgress.coerceIn(0f, 1f)
    val dismissDragState = rememberDraggableState { onDismissDrag(it) }
    val headerDragModifier = Modifier.draggable(
        state = dismissDragState,
        orientation = Orientation.Vertical,
        enabled = dragDismissEnabled,
        onDragStopped = { velocity -> if (dragDismissEnabled) onDismissDragEnd(velocity) },
    )
    val bodyDragModifier = playerBodyDismissDrag(
        enabled = dragDismissEnabled && !state.nowPlayingLyricsOpen,
        onDrag = onDismissDrag,
        onDragEnd = onDismissDragEnd,
    )
    BoxWithConstraints(
        modifier = modifier
            .then(containerSharedModifier)
            .graphicsLayer {
                if (clampedBack > 0f) {
                    val scale = 1f - 0.08f * clampedBack
                    scaleX = scale
                    scaleY = scale
                    translationY = size.height * 0.12f * clampedBack
                    alpha = 1f - 0.15f * clampedBack
                }
            }
            .fillMaxSize()
            .background(pageBase)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        val wide = maxWidth >= NowPlayingWideBreakpoint || (maxWidth >= 640.dp && maxWidth > maxHeight)
        val shortWindow = maxHeight < 480.dp
        DynamicMeshBackground(
            artworkSeedArgb = state.artworkSeedArgb,
            enabled = !pureBlack && lyricsPrefs.artworkDynamicColorEnabled,
            intensity = if (wide || state.nowPlayingLyricsOpen) 1f else 0.72f,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(
                    horizontal = if (wide && !shortWindow) 28.dp else 20.dp,
                    vertical = if (shortWindow) 2.dp else 8.dp,
                ),
        ) {
            NowPlayingTopBar(
                playbackSource = state.playbackSource,
                track = track,
                modifier = headerDragModifier,
                onDismiss = {
                    if (!wide && state.nowPlayingLyricsOpen) {
                        controller.setNowPlayingLyricsOpen(false)
                    } else {
                        controller.closeNowPlaying()
                    }
                },
                onSourceClick = { controller.openPlaybackSource() },
                onMoreClick = { controller.openTrackActions(track) },
                lyricsOptions = {
                    if (wide || state.nowPlayingLyricsOpen) {
                        LyricsOptionsMenu(
                            source = state.lyricsSourceUsed,
                            loadingSource = state.lyricsSourceLoading,
                            lyricsPlusEnabled = lyricsPrefs.lyricsPlusEnabled,
                            showFurigana = lyricsPrefs.japaneseFuriganaEnabled,
                            showTranslation = lyricsPrefs.showLyricsTranslation,
                            onSelectSource = controller::selectLyricsSource,
                            onToggleFurigana = onToggleFurigana,
                            onToggleTranslation = onToggleTranslation,
                        )
                    }
                },
            )
            Spacer(
                Modifier.height(
                    if (wide) {
                        if (shortWindow) 4.dp else 14.dp
                    } else {
                        6.dp
                    },
                ),
            )

            if (wide) {
                WideNowPlayingBody(
                    track = track,
                    isPlaying = state.isPlaying,
                    isLoading = isPlaybackLoading,
                    shuffleEnabled = state.shuffleEnabled,
                    repeatMode = state.repeatMode,
                    queueOpen = state.queueOpen,
                    userVolume = state.userVolume,
                    richLyrics = effectiveRichLyrics,
                    lyricsLoading = state.lyricsLoading,
                    showTranslation = lyricsPrefs.showLyricsTranslation,
                    japaneseFuriganaEnabled = lyricsPrefs.japaneseFuriganaEnabled,
                    repeatJapaneseFurigana = lyricsPrefs.repeatJapaneseFurigana,
                    fontScale = lyricsPrefs.resolvedLyricsFontScale,
                    alignment = lyricsPrefs.resolvedLyricsAlignment,
                    manualOffsetMillis = lyricsPrefs.effectiveLyricsOffsetMillis,
                    positionMillisProvider = positionMillisProvider,
                    durationMillisProvider = durationMillisProvider,
                    controller = controller,
                    onArtistClick = onArtistClick,
                    onOpenQualityInfo = onOpenAudioInfo,
                    artworkSharedModifier = artworkSharedModifier,
                    titleSharedModifier = titleSharedModifier,
                    artistSharedModifier = artistSharedModifier,
                    playSharedModifier = playSharedModifier,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                CompactNowPlayingBody(
                    track = track,
                    lyricsMode = state.nowPlayingLyricsOpen,
                    isPlaying = state.isPlaying,
                    isLoading = isPlaybackLoading,
                    shuffleEnabled = state.shuffleEnabled,
                    repeatMode = state.repeatMode,
                    queueOpen = state.queueOpen,
                    lyricsCardColor = lyricsCardTint,
                    richLyrics = effectiveRichLyrics,
                    lyricsLoading = state.lyricsLoading,
                    showTranslation = lyricsPrefs.showLyricsTranslation,
                    japaneseFuriganaEnabled = lyricsPrefs.japaneseFuriganaEnabled,
                    repeatJapaneseFurigana = lyricsPrefs.repeatJapaneseFurigana,
                    fontScale = lyricsPrefs.resolvedLyricsFontScale,
                    alignment = lyricsPrefs.resolvedLyricsAlignment,
                    manualOffsetMillis = lyricsPrefs.effectiveLyricsOffsetMillis,
                    positionMillisProvider = positionMillisProvider,
                    durationMillisProvider = durationMillisProvider,
                    controller = controller,
                    onArtistClick = onArtistClick,
                    onOpenQualityInfo = onOpenAudioInfo,
                    artworkSharedModifier = artworkSharedModifier,
                    titleSharedModifier = titleSharedModifier,
                    artistSharedModifier = artistSharedModifier,
                    playSharedModifier = playSharedModifier,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerDragModifier = headerDragModifier,
                    bodyDragModifier = bodyDragModifier,
                )
            }
        }
    }
}

@Composable
private fun playerBodyDismissDrag(
    enabled: Boolean,
    onDrag: (Float) -> Float,
    onDragEnd: (Float) -> Boolean,
): Modifier {
    val draggingEnabled by rememberUpdatedState(enabled)
    val drag by rememberUpdatedState(onDrag)
    val stop by rememberUpdatedState(onDragEnd)
    val touchActive = remember { mutableStateOf(false) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return if (draggingEnabled && touchActive.value && source == NestedScrollSource.UserInput && available.y < 0f) {
                    Offset(0f, drag(available.y))
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                return if (draggingEnabled && touchActive.value && source == NestedScrollSource.UserInput && available.y > 0f) {
                    Offset(0f, drag(available.y))
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return if (draggingEnabled && stop(available.y)) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }
    return if (enabled) {
        Modifier.pointerInput(connection) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touchActive.value = down.type == PointerType.Touch
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                } finally {
                    touchActive.value = false
                }
            }
        }.nestedScroll(connection)
    } else {
        Modifier
    }
}

@Composable
private fun NowPlayingTopBar(
    playbackSource: PlaybackSource?,
    track: Track,
    onDismiss: () -> Unit,
    onSourceClick: () -> Unit,
    onMoreClick: () -> Unit,
    lyricsOptions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val sourceLabel = resolveSourceHeaderLabel(playbackSource, track)
    val sourceTitle = resolveSourceHeaderTitle(playbackSource, track)
    val sourceClickable = playbackSource != null || !track.albumId.isNullOrBlank()

    Row(
        modifier = modifier.fillMaxWidth().height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconAction(
            icon = KaoriIcons.ExpandMore,
            contentDescription = "收起",
            tint = scheme.onSurface,
            onClick = onDismiss,
            size = 42.dp,
            iconSize = 26.dp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!sourceLabel.isNullOrBlank() || !sourceTitle.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (sourceClickable) Modifier.clickable(onClick = onSourceClick) else Modifier)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!sourceLabel.isNullOrBlank()) {
                        Text(
                            text = sourceLabel,
                            style = MaterialTheme.typography.labelSmall.comfortableLineHeight(15.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (!sourceTitle.isNullOrBlank()) {
                        Text(
                            text = sourceTitle,
                            style = MaterialTheme.typography.labelLarge.comfortableLineHeight(19.sp),
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        lyricsOptions()
        RoundIconAction(
            icon = KaoriIcons.MoreHoriz,
            contentDescription = "更多操作",
            tint = scheme.onSurface,
            onClick = onMoreClick,
            size = 42.dp,
            iconSize = 24.dp,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun LyricsOptionsMenu(
    source: LyricsSourceKind?,
    loadingSource: LyricsSourceKind?,
    lyricsPlusEnabled: Boolean,
    showFurigana: Boolean,
    showTranslation: Boolean,
    onSelectSource: (LyricsSourceKind) -> Unit,
    onToggleFurigana: () -> Unit,
    onToggleTranslation: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Box {
        RoundIconAction(
            icon = KaoriIcons.Tune,
            contentDescription = "歌词选项",
            tint = scheme.onSurface,
            onClick = {
                focusManager.clearFocus()
                keyboardController?.hide()
                expanded = true
            },
            size = 42.dp,
            iconSize = 22.dp,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = AppSurfaces.modalContainerColor,
        ) {
            DropdownMenuItem(
                text = { Text("日语注音") },
                onClick = onToggleFurigana,
                modifier = Modifier.semantics { selected = showFurigana },
                trailingIcon = { if (showFurigana) Icon(KaoriIcons.Check, null, tint = scheme.primary) },
            )
            DropdownMenuItem(
                text = { Text("显示译文") },
                onClick = onToggleTranslation,
                modifier = Modifier.semantics { selected = showTranslation },
                trailingIcon = { if (showTranslation) Icon(KaoriIcons.Check, null, tint = scheme.primary) },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "歌词来源",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            LyricsSourceKind.entries.forEach { option ->
                if (option != LyricsSourceKind.LyricsPlus || lyricsPlusEnabled || option == source || option == loadingSource) {
                    val isSelected = option == (loadingSource ?: source)
                    DropdownMenuItem(
                        text = { Text(option.shortLabel) },
                        onClick = {
                            expanded = false
                            onSelectSource(option)
                        },
                        modifier = Modifier.semantics { selected = isSelected },
                        trailingIcon = {
                            when {
                                option == loadingSource -> LoadingIndicator(modifier = Modifier.size(18.dp), color = scheme.primary)
                                isSelected -> Icon(KaoriIcons.Check, null, tint = scheme.primary)
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun resolveSourceHeaderLabel(source: PlaybackSource?, track: Track): String? =
    when (source?.type) {
        PlaybackSourceType.Album -> "播放自专辑"
        PlaybackSourceType.Playlist -> "播放自歌单"
        PlaybackSourceType.Artist -> "播放自艺人"
        PlaybackSourceType.Search -> "播放自搜索"
        null -> if (track.album.isNotBlank()) "播放自专辑" else null
    }

private fun resolveSourceHeaderTitle(source: PlaybackSource?, track: Track): String? =
    source?.title?.takeIf { it.isNotBlank() } ?: track.album.takeIf { it.isNotBlank() }

@Composable
private fun WideNowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    queueOpen: Boolean,
    userVolume: Float,
    richLyrics: RichLyrics?,
    lyricsLoading: Boolean,
    showTranslation: Boolean,
    japaneseFuriganaEnabled: Boolean,
    repeatJapaneseFurigana: Boolean,
    fontScale: LyricsFontScale,
    alignment: LyricsAlignment,
    manualOffsetMillis: Long,
    positionMillisProvider: () -> Long,
    durationMillisProvider: () -> Long,
    controller: KaoriAppController,
    onArtistClick: () -> Unit,
    onOpenQualityInfo: () -> Unit,
    artworkSharedModifier: Modifier = Modifier,
    titleSharedModifier: Modifier = Modifier,
    artistSharedModifier: Modifier = Modifier,
    playSharedModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val topContributors = remember(track) { buildTopContributors(track) }

    BoxWithConstraints(modifier = modifier) {
        val denseVertical = maxHeight < 620.dp
        val ultraDense = maxHeight < 430.dp
        val artworkMaxWidth = when {
            ultraDense -> (maxHeight * 0.30f).coerceIn(88.dp, 380.dp)
            denseVertical -> (maxHeight * 0.42f).coerceIn(96.dp, 380.dp)
            else -> 380.dp
        }
        val coverSpacerHeight = when {
            ultraDense -> 4.dp
            denseVertical -> 10.dp
            else -> 20.dp
        }
        val headerSpacerHeight = when {
            ultraDense -> 4.dp
            denseVertical -> 8.dp
            else -> 12.dp
        }
        val seekSpacerHeight = when {
            ultraDense -> 2.dp
            denseVertical -> 4.dp
            else -> 8.dp
        }
        val transportSpacerHeight = when {
            ultraDense -> 2.dp
            denseVertical -> 4.dp
            else -> 10.dp
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 1140.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(
                        horizontal = 16.dp,
                        vertical = when {
                            ultraDense -> 0.dp
                            denseVertical -> 2.dp
                            else -> 6.dp
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (ultraDense) 28.dp else 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoxWithConstraints(
                    modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = if (denseVertical) {
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        } else {
                            Modifier.fillMaxWidth()
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = if (denseVertical) Arrangement.Top else Arrangement.Center,
                    ) {
                        CoverArtDisplay(
                            track = track,
                            modifier = Modifier.widthIn(max = artworkMaxWidth).fillMaxWidth(),
                            sharedModifier = artworkSharedModifier,
                        )
                        Spacer(Modifier.height(coverSpacerHeight))
                        TrackMetadataHeader(
                            track = track,
                            onArtistClick = onArtistClick,
                            onStarToggle = controller::toggleCurrentTrackStar,
                            titleSharedModifier = titleSharedModifier,
                            artistSharedModifier = artistSharedModifier,
                        )
                        Spacer(Modifier.height(headerSpacerHeight))
                        SeekProgressBlock(
                            track = track,
                            positionMillisProvider = positionMillisProvider,
                            durationMillisProvider = durationMillisProvider,
                            onSeekTo = controller::seekTo,
                        )
                        Spacer(Modifier.height(seekSpacerHeight))
                        TransportControls(
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            shuffleEnabled = shuffleEnabled,
                            repeatMode = repeatMode,
                            onToggleShuffle = controller::toggleShuffle,
                            onPrevious = controller::previousTrack,
                            onPlayToggle = controller::togglePlayback,
                            onNext = controller::nextTrack,
                            onCycleRepeatMode = controller::cycleRepeatMode,
                            playSharedModifier = playSharedModifier,
                        )
                        Spacer(Modifier.height(transportSpacerHeight))
                        WideBottomActions(
                            track = track,
                            userVolume = userVolume,
                            queueOpen = queueOpen,
                            onVolumeChange = controller::setVolume,
                            onOpenQueue = { if (!queueOpen) controller.toggleQueue() },
                            onOpenQualityInfo = onOpenQualityInfo,
                        )
                    }
                }

            Column(
                modifier = Modifier.weight(0.55f).fillMaxHeight(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "歌词",
                        style = MaterialTheme.typography.titleMedium.comfortableLineHeight(22.sp),
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    if (topContributors.isNotEmpty() || track.contributors.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AppSurfaces.insetContainerColor, CircleShape)
                                .clickable { controller.openCredits(track) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "制作人",
                                style = MaterialTheme.typography.labelMedium.comfortableLineHeight(17.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurfaceVariant,
                            )
                            topContributors.firstOrNull()?.let { lead ->
                                Text(
                                    text = "· ${lead.name}",
                                    style = MaterialTheme.typography.labelMedium.comfortableLineHeight(17.sp),
                                    color = scheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                DynamicLyricsView(
                    richLyrics = richLyrics,
                    loading = lyricsLoading,
                    isPlaying = isPlaying,
                    positionMillisProvider = positionMillisProvider,
                    onSeekTo = controller::seekTo,
                    japaneseFuriganaEnabled = japaneseFuriganaEnabled,
                    repeatJapaneseFurigana = repeatJapaneseFurigana,
                    showTranslation = showTranslation,
                    fontScale = fontScale,
                    alignment = alignment,
                    manualOffsetMillis = manualOffsetMillis,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompactNowPlayingBody(
    track: Track,
    lyricsMode: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    queueOpen: Boolean,
    lyricsCardColor: Color,
    richLyrics: RichLyrics?,
    lyricsLoading: Boolean,
    showTranslation: Boolean,
    japaneseFuriganaEnabled: Boolean,
    repeatJapaneseFurigana: Boolean,
    fontScale: LyricsFontScale,
    alignment: LyricsAlignment,
    manualOffsetMillis: Long,
    positionMillisProvider: () -> Long,
    durationMillisProvider: () -> Long,
    controller: KaoriAppController,
    onArtistClick: () -> Unit,
    onOpenQualityInfo: () -> Unit,
    artworkSharedModifier: Modifier = Modifier,
    titleSharedModifier: Modifier = Modifier,
    artistSharedModifier: Modifier = Modifier,
    playSharedModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    bodyDragModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = lyricsMode,
        transitionSpec = {
            if (targetState) {
                (fadeIn(motionScheme.defaultEffectsSpec()) + slideInVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                ) { it / 16 }) togetherWith (fadeOut(motionScheme.fastEffectsSpec()) + slideOutVertically(
                    animationSpec = motionScheme.fastSpatialSpec(),
                ) { -it / 24 })
            } else {
                (fadeIn(motionScheme.defaultEffectsSpec()) + slideInVertically(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                ) { -it / 24 }) togetherWith (fadeOut(motionScheme.fastEffectsSpec()) + slideOutVertically(
                    animationSpec = motionScheme.fastSpatialSpec(),
                ) { it / 16 })
            }
        },
        modifier = modifier,
        label = "NowPlayingCompactMode",
    ) { showLyrics ->
        if (showLyrics) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = headerDragModifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkCover(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.title} 封面",
                        size = 44.dp,
                        cornerRadius = 10.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title.ifBlank { "未命名曲目" },
                            style = MaterialTheme.typography.titleSmall.comfortableLineHeight(20.sp),
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.outerArtist.ifBlank { "未知艺人" },
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onArtistClick),
                        )
                    }
                    RoundIconAction(
                        icon = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                        contentDescription = if (track.starred) "取消收藏" else "收藏",
                        tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant,
                        onClick = controller::toggleCurrentTrackStar,
                        size = 40.dp,
                        iconSize = 22.dp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                DynamicLyricsView(
                    richLyrics = richLyrics,
                    loading = lyricsLoading,
                    isPlaying = isPlaying,
                    positionMillisProvider = positionMillisProvider,
                    onSeekTo = controller::seekTo,
                    japaneseFuriganaEnabled = japaneseFuriganaEnabled,
                    repeatJapaneseFurigana = repeatJapaneseFurigana,
                    showTranslation = showTranslation,
                    fontScale = fontScale,
                    alignment = alignment,
                    manualOffsetMillis = manualOffsetMillis,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                SeekProgressBlock(
                    track = track,
                    positionMillisProvider = positionMillisProvider,
                    durationMillisProvider = durationMillisProvider,
                    onSeekTo = controller::seekTo,
                )
                Spacer(Modifier.height(6.dp))
                TransportControls(
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onToggleShuffle = controller::toggleShuffle,
                    onPrevious = controller::previousTrack,
                    onPlayToggle = controller::togglePlayback,
                    onNext = controller::nextTrack,
                    onCycleRepeatMode = controller::cycleRepeatMode,
                )
                Spacer(Modifier.height(6.dp))
                CompactBottomStrip(
                    track = track,
                    lyricsOpen = true,
                    queueOpen = queueOpen,
                    onToggleLyrics = { controller.setNowPlayingLyricsOpen(false) },
                    onOpenQueue = { if (!queueOpen) controller.toggleQueue() },
                    onOpenQualityInfo = onOpenQualityInfo,
                )
            }
        } else {
            val topContributors = remember(track) { buildTopContributors(track) }
            val primaryArtist = remember(track) { trackArtistCandidates(track).firstOrNull() }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val denseVertical = maxHeight < 680.dp
                val coverMaxWidth = if (denseVertical) {
                    (maxHeight * 0.48f).coerceIn(140.dp, 360.dp)
                } else {
                    360.dp
                }
                val topSpacerHeight = if (denseVertical) 2.dp else 8.dp
                val coverSpacerHeight = if (denseVertical) 12.dp else 24.dp
                val headerSpacerHeight = if (denseVertical) 6.dp else 12.dp
                val seekSpacerHeight = if (denseVertical) 2.dp else 8.dp
                val transportSpacerHeight = if (denseVertical) 2.dp else 10.dp
                LazyColumn(
                    modifier = bodyDragModifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = if (denseVertical) 4.dp else 6.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (denseVertical) 12.dp else 16.dp),
                ) {
                    item(key = "player") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(topSpacerHeight))
                            CoverArtDisplay(
                                track = track,
                                modifier = Modifier.widthIn(max = coverMaxWidth).fillMaxWidth(),
                                sharedModifier = artworkSharedModifier,
                            )
                            Spacer(Modifier.height(coverSpacerHeight))
                            TrackMetadataHeader(
                                track = track,
                                onArtistClick = onArtistClick,
                                onStarToggle = controller::toggleCurrentTrackStar,
                                titleSharedModifier = titleSharedModifier,
                                artistSharedModifier = artistSharedModifier,
                            )
                            Spacer(Modifier.height(headerSpacerHeight))
                            SeekProgressBlock(
                                track = track,
                                positionMillisProvider = positionMillisProvider,
                                durationMillisProvider = durationMillisProvider,
                                onSeekTo = controller::seekTo,
                            )
                            Spacer(Modifier.height(seekSpacerHeight))
                            TransportControls(
                                isPlaying = isPlaying,
                                isLoading = isLoading,
                                shuffleEnabled = shuffleEnabled,
                                repeatMode = repeatMode,
                                onToggleShuffle = controller::toggleShuffle,
                                onPrevious = controller::previousTrack,
                                onPlayToggle = controller::togglePlayback,
                                onNext = controller::nextTrack,
                                onCycleRepeatMode = controller::cycleRepeatMode,
                                playSharedModifier = playSharedModifier,
                            )
                            Spacer(Modifier.height(transportSpacerHeight))
                            CompactBottomStrip(
                                track = track,
                                lyricsOpen = false,
                                queueOpen = queueOpen,
                                onToggleLyrics = { controller.setNowPlayingLyricsOpen(true) },
                                onOpenQueue = { if (!queueOpen) controller.toggleQueue() },
                                onOpenQualityInfo = onOpenQualityInfo,
                            )
                        }
                    }

                if (topContributors.isNotEmpty()) {
                    item(key = "credits-card") {
                        CreditsPreviewCard(
                            contributors = topContributors,
                            onShowAll = { controller.openCredits(track) },
                            onContributorClick = { person ->
                                controller.openArtist(person.name, person.id)
                            },
                        )
                    }
                }

                item(key = "lyrics-preview") {
                    LyricsPreviewCard(
                        richLyrics = richLyrics,
                        loading = lyricsLoading,
                        positionMillisProvider = positionMillisProvider,
                        containerColor = lyricsCardColor,
                        showTranslation = showTranslation,
                        fontScale = fontScale,
                        alignment = alignment,
                        manualOffsetMillis = manualOffsetMillis,
                        onExpand = { controller.setNowPlayingLyricsOpen(true) },
                    )
                }

                if (primaryArtist != null) {
                    item(key = "about-artist") {
                        AboutArtistCard(
                            artistName = primaryArtist.name,
                            subtitle = if (trackArtistCandidates(track).size > 1) {
                                track.outerArtist
                            } else {
                                track.album.takeIf { it.isNotBlank() } ?: "艺人"
                            },
                            onClick = {
                                controller.openArtist(
                                    primaryArtist.name,
                                    primaryArtist.id.takeIf { it.isNotBlank() },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
private fun CompactBottomStrip(
    track: Track,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenQualityInfo: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QualityPill(track = track, onClick = onOpenQualityInfo)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RoundIconAction(
                icon = KaoriIcons.Lyrics,
                contentDescription = if (lyricsOpen) "返回封面" else "歌词",
                tint = if (lyricsOpen) scheme.primary else scheme.onSurfaceVariant,
                onClick = onToggleLyrics,
                size = 42.dp,
                iconSize = 22.dp,
            )
            RoundIconAction(
                icon = KaoriIcons.QueueMusic,
                contentDescription = "队列",
                tint = if (queueOpen) scheme.primary else scheme.onSurfaceVariant,
                onClick = onOpenQueue,
                size = 42.dp,
                iconSize = 22.dp,
            )
        }
    }
}

@Composable
private fun QualityPill(
    track: Track,
    onClick: () -> Unit,
) {
    val label = remember(track.id, track.suffix, track.bitRate) { compactQualityLabel(track) }
    if (label == null) {
        Spacer(Modifier.width(1.dp))
        return
    }
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = AppSurfaces.insetContainerColor,
        contentColor = scheme.onSurfaceVariant,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = KaoriIcons.GraphicEq,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                ).comfortableLineHeight(16.sp),
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private fun compactQualityLabel(track: Track): String? {
    val format = track.suffix?.trim()?.takeIf { it.isNotBlank() }?.uppercase()
    val bitRate = track.bitRate?.takeIf { it > 0 }
    return when {
        format != null && bitRate != null -> "$format · $bitRate kbps"
        format != null -> format
        bitRate != null -> "$bitRate kbps"
        else -> null
    }
}

@Composable
private fun CreditsPreviewCard(
    contributors: List<TopContributor>,
    onShowAll: () -> Unit,
    onContributorClick: (TopContributor) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = AppSurfaces.surfaceBorderColor
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = AppSurfaces.cardContainerColor,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "制作人",
                    style = MaterialTheme.typography.titleMedium.comfortableLineHeight(24.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = "显示全部",
                    style = MaterialTheme.typography.labelLarge.comfortableLineHeight(18.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onShowAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            contributors.forEachIndexed { index, person ->
                if (index > 0) {
                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.24f),
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onContributorClick(person) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = person.name,
                            style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = person.rolesLabel,
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    Icon(
                        imageVector = KaoriIcons.ChevronRight,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun buildTopContributors(track: Track): List<TopContributor> {
    val groups = track.creditGroups()
    data class Acc(val name: String, var id: String?, val roles: LinkedHashSet<String>)
    val byName = LinkedHashMap<String, Acc>()
    fun record(name: String, id: String?, roleLabel: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val key = trimmed.lowercase()
        val acc = byName.getOrPut(key) { Acc(trimmed, id?.takeIf(String::isNotBlank), LinkedHashSet()) }
        if (acc.id == null && !id.isNullOrBlank()) acc.id = id
        acc.roles += roleLabel
    }
    groups.idols.forEach { record(it.name, it.id, "主要艺人") }
    groups.performers.forEach { record(it.name, it.artistId, "演唱") }
    groups.composers.forEach { record(it.name, it.artistId, "作曲") }
    groups.lyricists.forEach { record(it.name, it.artistId, "作词") }
    groups.arrangers.forEach { record(it.name, it.artistId, "编曲") }
    return byName.values.take(3).map {
        TopContributor(
            name = it.name,
            id = it.id,
            rolesLabel = it.roles.joinToString(" · "),
        )
    }
}

@Composable
private fun LyricsPreviewCard(
    richLyrics: RichLyrics?,
    loading: Boolean,
    positionMillisProvider: () -> Long,
    containerColor: Color,
    showTranslation: Boolean,
    fontScale: LyricsFontScale,
    alignment: LyricsAlignment,
    manualOffsetMillis: Long,
    onExpand: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = AppSurfaces.surfaceBorderColor
    val lines = richLyrics?.lines.orEmpty()
    val synced = richLyrics?.synced == true
    val effectiveOffsetMillis = (richLyrics?.offsetMillis ?: 0L) + manualOffsetMillis
    val activeIdx by remember(lines, synced, effectiveOffsetMillis) {
        derivedStateOf {
            if (synced) {
                resolveActiveRichLyricIndex(lines, true, positionMillisProvider(), effectiveOffsetMillis)
            } else {
                -1
            }
        }
    }
    val scale = fontScale.fontScale
    val textAlign = alignment.toTextAlign()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "歌词",
                    style = MaterialTheme.typography.titleMedium.comfortableLineHeight(24.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurface.copy(alpha = 0.10f), CircleShape)
                        .clickable(onClick = onExpand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.OpenInFull,
                        contentDescription = "展开歌词",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            when {
                loading -> {
                    Text(
                        text = "正在载入…",
                        style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(22.sp),
                        color = scheme.onSurfaceVariant,
                    )
                }
                lines.isEmpty() -> {
                    Text(
                        text = "暂无歌词",
                        style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(22.sp),
                        color = scheme.onSurfaceVariant,
                    )
                }
                else -> {
                    val center = if (activeIdx >= 0) activeIdx else 0
                    val start = (center - 1).coerceAtLeast(0)
                    val end = (center + 2).coerceAtMost(lines.lastIndex)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (idx in start..end) {
                            val line = lines[idx]
                            val highlighted = if (activeIdx >= 0) idx == activeIdx else idx == 0
                            Column {
                                Text(
                                    text = line.text.ifBlank { " " },
                                    style = (if (highlighted) {
                                        MaterialTheme.typography.titleLarge
                                    } else {
                                        MaterialTheme.typography.titleMedium
                                    }).scaledLyricsStyle(scale)
                                        .comfortableLineHeight(((if (highlighted) 30f else 24f) * scale).sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (highlighted) {
                                        scheme.onSurface
                                    } else {
                                        scheme.onSurface.copy(alpha = 0.56f)
                                    },
                                    textAlign = textAlign,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (showTranslation) {
                                    line.translation?.let { secondary ->
                                        Text(
                                            text = secondary,
                                            style = (if (highlighted) {
                                                MaterialTheme.typography.bodyLarge
                                            } else {
                                                MaterialTheme.typography.bodyMedium
                                            }).scaledLyricsStyle(scale).comfortableLineHeight((22f * scale).sp),
                                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (highlighted) {
                                                scheme.primary
                                            } else {
                                                scheme.onSurface.copy(alpha = 0.45f)
                                            },
                                            textAlign = textAlign,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp),
                                        )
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
private fun AboutArtistCard(
    artistName: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = AppSurfaces.surfaceBorderColor
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = AppSurfaces.cardContainerColor,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = "关于艺人",
                style = MaterialTheme.typography.titleMedium.comfortableLineHeight(24.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(AppSurfaces.insetActiveContainerColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Artist,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artistName,
                        style = MaterialTheme.typography.titleMedium.comfortableLineHeight(22.sp),
                        fontWeight = FontWeight.Bold,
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
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Icon(
                    imageVector = KaoriIcons.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CoverArtDisplay(
    track: Track,
    modifier: Modifier = Modifier,
    sharedModifier: Modifier = Modifier,
) {
    val borderColor = AppSurfaces.surfaceBorderColor
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.then(sharedModifier).aspectRatio(1f),
        shape = shape,
        color = AppSurfaces.insetActiveContainerColor,
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
    ) {
        ArtworkCover(
            artworkUrl = track.highResArtworkUrl?.takeIf { it.isNotBlank() } ?: track.artworkUrl,
            placeholderMemoryCacheKey = track.artworkUrl?.takeIf { it.isNotBlank() },
            contentDescription = "${track.title} 封面",
            modifier = Modifier.fillMaxSize(),
            size = null,
            cornerRadius = 20.dp,
        )
    }
}

@Composable
private fun TrackMetadataHeader(
    track: Track,
    onArtistClick: () -> Unit,
    onStarToggle: () -> Unit,
    titleSharedModifier: Modifier = Modifier,
    artistSharedModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title.ifBlank { "未命名曲目" },
                style = MaterialTheme.typography.headlineSmall.comfortableLineHeight(32.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleSharedModifier,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = track.outerArtist.ifBlank { "未知艺人" },
                style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(24.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = artistSharedModifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onArtistClick),
            )
        }
        Spacer(Modifier.width(8.dp))
        RoundIconAction(
            icon = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
            contentDescription = if (track.starred) "取消收藏" else "收藏",
            tint = if (track.starred) scheme.primary else scheme.onSurfaceVariant,
            onClick = onStarToggle,
            size = 44.dp,
            iconSize = 24.dp,
        )
    }
}

@Composable
private fun SeekProgressBlock(
    track: Track,
    positionMillisProvider: () -> Long,
    durationMillisProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val totalMillis = durationMillisProvider().takeIf { it > 0L }
        ?: (track.durationSeconds.coerceAtLeast(0).toLong() * 1000L)
    var dragPositionMillis by remember(track.id) { mutableStateOf<Long?>(null) }
    val displayPositionMillis = (dragPositionMillis ?: positionMillisProvider())
        .let { if (totalMillis > 0L) it.coerceIn(0L, totalMillis) else it.coerceAtLeast(0L) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = if (totalMillis > 0L) {
                (displayPositionMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            },
            onValueChange = { fraction ->
                if (totalMillis > 0L) {
                    dragPositionMillis = (fraction * totalMillis).toLong().coerceIn(0L, totalMillis)
                }
            },
            onValueChangeFinished = {
                val target = dragPositionMillis
                dragPositionMillis = null
                if (target != null) onSeekTo(target)
            },
            enabled = totalMillis > 0L,
            valueRange = 0f..1f,
            colors = AppAccents.sliderColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatNowPlayingTime(displayPositionMillis),
                style = MaterialTheme.typography.labelSmall.comfortableLineHeight(15.sp),
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = formatNowPlayingTime(totalMillis),
                style = MaterialTheme.typography.labelSmall.comfortableLineHeight(15.sp),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransportControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayToggle: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    playSharedModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconAction(
            icon = KaoriIcons.Shuffle,
            contentDescription = "随机播放",
            tint = if (shuffleEnabled) scheme.primary else scheme.onSurfaceVariant,
            onClick = onToggleShuffle,
            size = 44.dp,
            iconSize = 22.dp,
        )
        RoundIconAction(
            icon = KaoriIcons.SkipPrevious,
            contentDescription = "上一首",
            tint = scheme.onSurface,
            onClick = onPrevious,
            size = 50.dp,
            iconSize = 30.dp,
        )
        Surface(
            onClick = onPlayToggle,
            modifier = playSharedModifier.size(64.dp),
            shape = CircleShape,
            color = AppAccents.fill,
            contentColor = AppAccents.onFill,
            tonalElevation = 0.dp,
            shadowElevation = 2.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    LoadingIndicator(
                        modifier = Modifier.size(28.dp),
                        color = AppAccents.onFill,
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = AppAccents.onFill,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        RoundIconAction(
            icon = KaoriIcons.SkipNext,
            contentDescription = "下一首",
            tint = scheme.onSurface,
            onClick = onNext,
            size = 50.dp,
            iconSize = 30.dp,
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onCycleRepeatMode),
            contentAlignment = Alignment.Center,
        ) {
            val active = repeatMode != RepeatMode.Off
            val tint = if (active) scheme.primary else scheme.onSurfaceVariant
            val desc = when (repeatMode) {
                RepeatMode.Off -> "循环播放"
                RepeatMode.All -> "列表循环"
                RepeatMode.One -> "单曲循环"
            }
            Icon(
                imageVector = KaoriIcons.Repeat,
                contentDescription = desc,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            if (repeatMode == RepeatMode.One) {
                Text(
                    text = "1",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun WideBottomActions(
    track: Track,
    userVolume: Float,
    queueOpen: Boolean,
    onVolumeChange: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenQualityInfo: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val muted = userVolume <= 0.001f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QualityPill(track = track, onClick = onOpenQualityInfo)
        Spacer(Modifier.width(8.dp))
        RoundIconAction(
            icon = if (muted) KaoriIcons.VolumeOff else KaoriIcons.VolumeUp,
            contentDescription = if (muted) "取消静音" else "静音",
            tint = if (muted) scheme.primary else scheme.onSurfaceVariant,
            onClick = { onVolumeChange(if (muted) 1f else 0f) },
            size = 36.dp,
            iconSize = 20.dp,
        )
        Slider(
            value = userVolume.coerceIn(0f, 1f),
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            colors = AppAccents.sliderColors(),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        Spacer(Modifier.width(4.dp))
        RoundIconAction(
            icon = KaoriIcons.QueueMusic,
            contentDescription = "队列",
            tint = if (queueOpen) scheme.primary else scheme.onSurfaceVariant,
            onClick = onOpenQueue,
            size = 38.dp,
            iconSize = 22.dp,
        )
    }
}

@Composable
private fun RoundIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    size: Dp = 42.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

private fun formatNowPlayingTime(millis: Long): String {
    val totalSeconds = millis.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}
