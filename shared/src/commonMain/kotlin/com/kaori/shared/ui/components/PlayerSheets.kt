package com.kaori.shared.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.model.formatSampleRate
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.icons.KaoriIcons
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun trackArtistCandidates(track: Track): List<ArtistRef> {
    val idols = track.creditGroups().idols
        .filter { it.name.isNotBlank() }
        .distinctBy { it.name.trim().lowercase() }
    if (idols.isNotEmpty()) return idols
    val fallback = track.outerArtist.trim()
    return if (fallback.isNotEmpty()) {
        listOf(ArtistRef(id = track.artistId.orEmpty(), name = fallback))
    } else {
        emptyList()
    }
}

internal fun shouldShowArtistPicker(track: Track): Boolean {
    val candidates = trackArtistCandidates(track)
    return candidates.size > 1 || (candidates.isNotEmpty() && !track.albumId.isNullOrBlank())
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BottomSheetOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val borderColor = AppSurfaces.surfaceBorderColor
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val sheetEnterExit = if (animatedVisibilityScope != null) {
        with(animatedVisibilityScope) {
            Modifier.animateEnterExit(
                enter = slideInVertically(motionScheme.defaultSpatialSpec()) { it },
                exit = slideOutVertically(motionScheme.fastSpatialSpec()) { it },
            )
        }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = sheetEnterExit
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = shape,
            color = AppSurfaces.modalContainerColor,
            contentColor = scheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 24.dp,
            border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(top = 10.dp, bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.36f)),
                )
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueOverlaySheet(
    tracks: List<Track>,
    currentTrack: Track,
    currentTrackIndex: Int,
    isPlaying: Boolean,
    playbackSource: PlaybackSource?,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onDismiss: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onMoveTrack: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onRemoveTrack: (index: Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    sleepTimerRemainingSeconds: Int? = null,
    onSelectSleepTimer: (Int?) -> Unit = {},
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val sourceTitle = playbackSource?.title?.takeIf { it.isNotBlank() }
        ?: currentTrack.album.takeIf { it.isNotBlank() }
        ?: currentTrack.outerArtist
    val listState = rememberLazyListState()
    val activeIdx = currentTrackIndex.takeIf { it in tracks.indices }
        ?: tracks.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
    var timerPickerOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(activeIdx, tracks.size) {
        if (!editing && tracks.isNotEmpty() && activeIdx > 0) {
            listState.scrollToItem((activeIdx - 1).coerceAtLeast(0))
        }
    }

    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "队列",
                    style = MaterialTheme.typography.titleLarge.comfortableLineHeight(28.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                if (sourceTitle.isNotBlank()) {
                    Text(
                        text = "正在播放 $sourceTitle",
                        style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (sleepTimerRemainingSeconds != null) {
                    Text(
                        text = "睡眠定时 · ${formatSleepTimerCountdown(sleepTimerRemainingSeconds)}",
                        style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                        color = scheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (tracks.isNotEmpty()) {
                TextButton(
                    onClick = { editing = !editing },
                ) {
                    Text(
                        text = if (editing) "完成" else "编辑",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.primary,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.Close,
                    contentDescription = "关闭",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))

        if (editing && tracks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${tracks.size} 首歌曲",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                TextButton(onClick = onClearQueue) {
                    Text(
                        text = "清空队列",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.error,
                    )
                }
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.18f))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 420.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            itemsIndexed(
                items = tracks,
                key = { index, track -> "${track.id}-$index" },
            ) { index, track ->
                val active = index == activeIdx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) AppSurfaces.insetActiveContainerColor else Color.Transparent,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable(enabled = !editing) { onSelectTrack(index) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkCover(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.title} 封面",
                        size = 44.dp,
                        cornerRadius = 8.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title.ifBlank { "未命名曲目" },
                            style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) scheme.primary else scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artist = track.outerArtist
                        if (artist.isNotBlank()) {
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (editing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            QueueRowIconButton(
                                icon = KaoriIcons.ExpandLess,
                                contentDescription = "上移",
                                enabled = index > 0,
                                onClick = { onMoveTrack(index, index - 1) },
                            )
                            QueueRowIconButton(
                                icon = KaoriIcons.ExpandMore,
                                contentDescription = "下移",
                                enabled = index < tracks.lastIndex,
                                onClick = { onMoveTrack(index, index + 1) },
                            )
                            QueueRowIconButton(
                                icon = KaoriIcons.Close,
                                contentDescription = "移除",
                                tint = scheme.onSurfaceVariant,
                                onClick = { onRemoveTrack(index) },
                            )
                        }
                    } else if (active) {
                        Icon(
                            imageVector = if (isPlaying) KaoriIcons.GraphicEq else KaoriIcons.Play,
                            contentDescription = if (isPlaying) "正在播放" else "已暂停",
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Text(
                            text = track.durationLabel,
                            style = MaterialTheme.typography.labelSmall.comfortableLineHeight(16.sp),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QueueModeButton(
                label = "随机播放",
                icon = KaoriIcons.Shuffle,
                active = shuffleEnabled,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f),
            )
            val repeatLabel = when (repeatMode) {
                RepeatMode.Off -> "循环播放"
                RepeatMode.All -> "列表循环"
                RepeatMode.One -> "单曲循环"
            }
            QueueModeButton(
                label = repeatLabel,
                icon = KaoriIcons.Repeat,
                active = repeatMode != RepeatMode.Off,
                badge = if (repeatMode == RepeatMode.One) "1" else null,
                onClick = onCycleRepeatMode,
                modifier = Modifier.weight(1f),
            )
            QueueModeButton(
                label = "定时",
                icon = KaoriIcons.History,
                active = sleepTimerRemainingSeconds != null,
                onClick = { timerPickerOpen = !timerPickerOpen },
                modifier = Modifier.weight(1f),
            )
        }
        if (timerPickerOpen) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SleepTimerPresetMinutes.forEach { minutes ->
                    val selected = when {
                        minutes == null -> sleepTimerRemainingSeconds == null
                        sleepTimerRemainingSeconds == null -> false
                        else -> activeSleepTimerPreset(sleepTimerRemainingSeconds) == minutes
                    }
                    AccentChip(
                        label = sleepTimerOptionLabel(minutes),
                        selected = selected,
                        onClick = {
                            onSelectSleepTimer(minutes)
                            timerPickerOpen = false
                        },
                    )
                }
            }
        }
    }
}

private val SleepTimerPresetMinutes: List<Int?> = listOf(null, 15, 30, 45, 60)

private fun sleepTimerOptionLabel(minutes: Int?): String =
    if (minutes == null) "关闭" else "$minutes 分钟"

private fun activeSleepTimerPreset(remainingSeconds: Int): Int? =
    SleepTimerPresetMinutes
        .filterNotNull()
        .firstOrNull { remainingSeconds <= it * 60 }

private fun formatSleepTimerCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return "${safe / 60}:${(safe % 60).toString().padStart(2, '0')}"
}

@Composable
private fun QueueModeButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (active) AppAccents.fill else AppSurfaces.insetContainerColor
    val content = if (active) AppAccents.onFill else scheme.onSurface
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(22.dp),
                )
                if (badge != null) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 18.dp),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.comfortableLineHeight(17.sp),
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QueueRowIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.3f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun TrackActionsSheet(
    track: Track,
    lyricsOpen: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenCredits: () -> Unit,
    onToggleLyrics: (() -> Unit)?,
    onToggleStar: () -> Unit,
    onOpenQueue: (() -> Unit)?,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                artworkUrl = track.artworkUrl,
                contentDescription = "${track.title} 封面",
                size = 50.dp,
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title.ifBlank { "未命名曲目" },
                    style = MaterialTheme.typography.titleMedium.comfortableLineHeight(22.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(
                    track.outerArtist.takeIf { it.isNotBlank() },
                    track.album.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
        Spacer(Modifier.height(4.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SheetActionRow(
                icon = KaoriIcons.SkipNext,
                label = "下一首播放",
                onClick = onPlayNext,
            )
            SheetActionRow(
                icon = KaoriIcons.QueueMusic,
                label = "加入队列",
                onClick = onAddToQueue,
            )
            SheetActionRow(
                icon = KaoriIcons.Playlist,
                label = "加入歌单",
                onClick = onAddToPlaylist,
            )
            SheetActionRow(
                icon = KaoriIcons.Info,
                label = "查看演职员",
                onClick = onOpenCredits,
            )
            if (onToggleLyrics != null) {
                SheetActionRow(
                    icon = KaoriIcons.Lyrics,
                    label = if (lyricsOpen) "关闭歌词" else "歌词",
                    onClick = onToggleLyrics,
                )
            }
            SheetActionRow(
                icon = if (track.starred) KaoriIcons.Star else KaoriIcons.StarOutline,
                label = if (track.starred) "取消收藏" else "收藏",
                iconTint = if (track.starred) scheme.primary else scheme.onSurfaceVariant,
                onClick = onToggleStar,
            )
            if (onOpenQueue != null) {
                SheetActionRow(
                    icon = KaoriIcons.FormatListBulleted,
                    label = "播放队列",
                    onClick = onOpenQueue,
                )
            }
            if (onGoToAlbum != null) {
                SheetActionRow(
                    icon = KaoriIcons.Album,
                    label = "转至专辑",
                    onClick = onGoToAlbum,
                )
            }
            if (onGoToArtist != null) {
                SheetActionRow(
                    icon = KaoriIcons.Artist,
                    label = "转至艺人",
                    onClick = onGoToArtist,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<Playlist>,
    loading: Boolean,
    submitting: Boolean,
    error: String?,
    errorIsCredential: Boolean,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Playlist) -> Unit,
    onCreatePlaylistAndAdd: (String) -> Unit,
    onGoToSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    var createExpanded by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var localNameError by remember { mutableStateOf<String?>(null) }
    val orderedPlaylists = remember(playlists) {
        playlists.sortedBy { it.readonly }
    }

    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "加入歌单",
                    style = MaterialTheme.typography.titleLarge.comfortableLineHeight(28.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                val subtitle = listOfNotNull(
                    track.title.takeIf { it.isNotBlank() },
                    track.outerArtist.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.Close,
                    contentDescription = "关闭",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))

        if (!error.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.errorContainer.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                    color = scheme.error,
                    modifier = Modifier.weight(1f),
                )
                if (errorIsCredential && onGoToSettings != null) {
                    TextButton(onClick = onGoToSettings) {
                        Text(
                            text = "去设置",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                        )
                    }
                }
            }
        }

        if (createExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shape = RoundedCornerShape(14.dp)
                BasicTextField(
                    value = newName,
                    onValueChange = { raw ->
                        newName = raw.filterNot { it == '\r' || it == '\n' }
                        localNameError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !submitting,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(AppSurfaces.insetContainerColor, shape)
                                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (newName.isEmpty()) {
                                Text(
                                    text = "输入歌单名称",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (localNameError != null) {
                    Text(
                        text = localNameError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !submitting,
                        onClick = {
                            createExpanded = false
                            newName = ""
                            localNameError = null
                        },
                    ) {
                        Text("取消")
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        enabled = !submitting,
                        onClick = {
                            val trimmed = newName.trim()
                            if (trimmed.isEmpty()) {
                                localNameError = "请输入歌单名称"
                            } else {
                                onCreatePlaylistAndAdd(trimmed)
                            }
                        },
                    ) {
                        Text(
                            text = if (submitting) "处理中…" else "创建并加入",
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        } else {
            SheetActionRow(
                icon = KaoriIcons.Add,
                label = "新建歌单并加入",
                iconTint = scheme.primary,
                onClick = { if (!submitting) createExpanded = true },
            )
        }

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.2f))

        when {
            loading && orderedPlaylists.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = scheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "正在载入歌单…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            orderedPlaylists.isEmpty() -> {
                Text(
                    text = "暂无歌单，可先新建并加入",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 360.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    itemsIndexed(
                        items = orderedPlaylists,
                        key = { index, playlist -> "${playlist.id}-$index" },
                    ) { _, playlist ->
                        val readonly = playlist.readonly
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .alpha(if (readonly) 0.52f else 1f)
                                .clickable(enabled = !readonly && !submitting) {
                                    onSelectPlaylist(playlist)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtworkCover(
                                artworkUrl = playlist.artworkUrl,
                                contentDescription = "${playlist.name} 封面",
                                size = 44.dp,
                                cornerRadius = 8.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name.ifBlank { "未命名歌单" },
                                    style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${playlist.songCount} 首",
                                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (readonly) {
                                Badge(
                                    text = "只读",
                                    color = scheme.onSurfaceVariant,
                                    containerColor = AppSurfaces.insetActiveContainerColor,
                                )
                            } else {
                                Icon(
                                    imageVector = KaoriIcons.Add,
                                    contentDescription = "加入此歌单",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    iconTint: Color? = null,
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
            tint = iconTint ?: scheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
        )
    }
}

@Composable
fun ArtistPickerSheet(
    track: Track,
    onDismiss: () -> Unit,
    onSelectArtist: (name: String, id: String?) -> Unit,
    onSelectAlbum: ((albumId: String) -> Unit)?,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val artists = remember(track) { trackArtistCandidates(track) }
    val albumId = track.albumId?.takeIf { it.isNotBlank() }

    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "艺人与专辑",
                style = MaterialTheme.typography.titleMedium.comfortableLineHeight(24.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            artists.forEach { artist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectArtist(artist.name, artist.id.takeIf { it.isNotBlank() }) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(AppSurfaces.insetActiveContainerColor, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = KaoriIcons.Artist,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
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
                            text = "艺人",
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                            color = scheme.onSurfaceVariant,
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
            if (albumId != null && onSelectAlbum != null) {
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectAlbum(albumId) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkCover(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.album} 封面",
                        size = 48.dp,
                        cornerRadius = 10.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.album.ifBlank { "未命名专辑" },
                            style = MaterialTheme.typography.bodyLarge.comfortableLineHeight(22.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "专辑",
                            style = MaterialTheme.typography.bodySmall.comfortableLineHeight(17.sp),
                            color = scheme.onSurfaceVariant,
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
}

internal data class AudioInfoRowData(
    val label: String,
    val value: String,
)

internal fun buildAudioInfoRows(track: Track): List<AudioInfoRowData> {
    val rows = mutableListOf<AudioInfoRowData>()
    track.suffix?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()?.let { format ->
        rows += AudioInfoRowData("格式", format)
    }
    track.bitRate?.takeIf { it > 0 }?.let { bitRate ->
        rows += AudioInfoRowData("码率", "$bitRate kbps")
    }
    track.sampleRate?.takeIf { it > 0 }?.let { sampleRate ->
        rows += AudioInfoRowData("采样率", formatSampleRate(sampleRate))
    }
    track.bitDepth?.takeIf { it > 0 }?.let { bitDepth ->
        rows += AudioInfoRowData("位深", "$bitDepth-bit")
    }
    val gain = track.replayGain
    if (gain != null) {
        val parts = buildList {
            gain.trackGain?.let { add("曲目 ${formatSignedDb(it)}") }
            gain.albumGain?.let { add("专辑 ${formatSignedDb(it)}") }
        }
        if (parts.isNotEmpty()) {
            rows += AudioInfoRowData("回放增益", parts.joinToString(" · "))
        }
    }
    return rows
}

private fun formatSignedDb(db: Double): String {
    val tenths = (db * 10.0).roundToInt()
    val sign = when {
        tenths > 0 -> "+"
        tenths < 0 -> "-"
        else -> ""
    }
    val absTenths = abs(tenths)
    return "$sign${absTenths / 10}.${absTenths % 10} dB"
}

@Composable
fun AudioInfoSheet(
    track: Track,
    onDismiss: () -> Unit,
    onOpenPlaybackSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val rows = remember(track) { buildAudioInfoRows(track) }
    BottomSheetOverlay(
        onDismiss = onDismiss,
        modifier = modifier,
        animatedVisibilityScope = animatedVisibilityScope,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "音频信息",
                style = MaterialTheme.typography.titleLarge.comfortableLineHeight(28.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.Close,
                    contentDescription = "关闭",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))

        if (rows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Text(
                    text = "源文件",
                    style = MaterialTheme.typography.labelLarge.comfortableLineHeight(18.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )
                Spacer(Modifier.height(4.dp))
                rows.forEach { row ->
                    AudioInfoFieldRow(label = row.label, value = row.value)
                }
                Text(
                    text = "源文件信息，播放时可能经过转码",
                    style = MaterialTheme.typography.bodySmall.comfortableLineHeight(18.sp),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(top = 6.dp, bottom = 10.dp),
                )
            }
        }

        if (onOpenPlaybackSettings != null) {
            if (rows.isNotEmpty()) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.2f))
            }
            SheetActionRow(
                icon = KaoriIcons.Tune,
                label = "播放设置",
                iconTint = scheme.primary,
                onClick = {
                    onDismiss()
                    onOpenPlaybackSettings()
                },
            )
        }
    }
}

@Composable
private fun AudioInfoFieldRow(
    label: String,
    value: String,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(20.sp),
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.comfortableLineHeight(20.sp),
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
