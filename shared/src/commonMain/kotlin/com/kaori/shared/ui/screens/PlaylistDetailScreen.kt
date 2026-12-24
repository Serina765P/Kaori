package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.model.formatTotalDuration
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AppAlertDialog
import com.kaori.shared.ui.components.ArtworkCover
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.LoadingCard
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.SubpageScaffold
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.components.kaoriVerticalScrollbar
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun PlaylistDetailScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val playlist = state.playlistDetail
    val error = state.playlistDetailError
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val listState = rememberLazyListState()
    val title = playlist?.name?.takeIf { it.isNotBlank() } ?: "歌单"
    var showRename by remember(playlist?.id) { mutableStateOf(false) }
    var showDelete by remember(playlist?.id) { mutableStateOf(false) }

    SubpageScaffold(
        title = title,
        onBack = controller::closePlaylist,
        actions = {
            if (playlist != null && !playlist.readonly) {
                TextButton(
                    onClick = { showRename = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = scheme.primary),
                ) {
                    Text(
                        text = "重命名",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = { showDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = scheme.error),
                ) {
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding)
                .kaoriVerticalScrollbar(
                    state = listState,
                    topPadding = 8.dp,
                    bottomPadding = 24.dp + contentBottomPadding,
                ),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
        ) {
            if (error != null) {
                item(key = "error") {
                    Column {
                        val credentialError = state.playlistDetailErrorIsCredential
                        MessageCard(
                            title = if (credentialError) "账号验证失败" else "加载失败",
                            body = error,
                            actionLabel = if (credentialError) "去设置" else "重试",
                            onAction = if (credentialError) {
                                {
                                    controller.closePlaylist()
                                    controller.selectTab(KaoriTab.Settings)
                                }
                            } else {
                                {
                                    val playlistId = state.playlistDetailId
                                    if (playlistId != null) controller.openPlaylist(playlistId)
                                }
                            },
                            isError = true,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }

            if (playlist == null) {
                if (error == null && state.playlistDetailLoading) {
                    item(key = "loading") {
                        LoadingCard("正在载入…")
                    }
                }
            } else {
                item(key = "hero") {
                    PlaylistHero(playlist = playlist, controller = controller)
                }
                item(key = "tracksHeader") {
                    Box(modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) {
                        SectionHeader(
                            title = "曲目",
                            subtitle = "${playlist.tracks.size} 首 · " +
                                formatTotalDuration(playlist.tracks.sumOf { it.durationSeconds }),
                        )
                    }
                }
                when {
                    playlist.tracks.isEmpty() && state.playlistDetailLoading -> {
                        item(key = "tracksLoading") {
                            LoadingCard("正在载入…")
                        }
                    }

                    playlist.tracks.isEmpty() -> {
                        item(key = "tracksEmpty") {
                            MessageCard(title = "暂无曲目", body = "")
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = playlist.tracks,
                            key = { index, track -> "${track.id}-$index" },
                        ) { index, track ->
                            PlaylistTrackRow(
                                track = track,
                                playlist = playlist,
                                index = index,
                                state = state,
                                controller = controller,
                            )
                        }
                    }
                }
            }
        }
    }

    if (playlist != null && showRename) {
        PlaylistNameDialog(
            title = "重命名歌单",
            initialName = playlist.name,
            confirmLabel = "保存",
            onConfirm = { newName ->
                controller.renamePlaylist(playlist, newName)
                showRename = false
            },
            onDismiss = { showRename = false },
        )
    }

    if (playlist != null && showDelete) {
        AppAlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("删除歌单") },
            text = { Text("确定要删除“${playlist.name}”吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.deletePlaylist(playlist.id)
                        showDelete = false
                    },
                ) {
                    Text(
                        text = "删除",
                        color = scheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun PlaylistHero(
    playlist: Playlist,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ArtworkCover(
            artworkUrl = playlist.artworkUrl,
            contentDescription = "${playlist.name} 封面",
            size = 120.dp,
            cornerRadius = 16.dp,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name.ifBlank { "歌单" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val owner = playlist.owner
            if (!owner.isNullOrBlank()) {
                Text(
                    text = owner,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            val meta = "${playlist.songCount} 首 · ${playlist.durationLabel}"
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            val comment = playlist.comment
            if (!comment.isNullOrBlank()) {
                Text(
                    text = comment,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (playlist.readonly || playlist.isPublic) {
                Spacer(Modifier.height(8.dp))
                Row {
                    if (playlist.readonly) {
                        Badge(text = "只读")
                    }
                    if (playlist.readonly && playlist.isPublic) {
                        Spacer(Modifier.width(6.dp))
                    }
                    if (playlist.isPublic) {
                        Badge(text = "公开")
                    }
                }
            }
            if (playlist.tracks.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                AccentChip(
                    label = "播放全部",
                    selected = false,
                    onClick = {
                        controller.playTrack(
                            playlist.tracks.first(),
                            playlist.tracks,
                            source = PlaybackSource(PlaybackSourceType.Playlist, playlist.id, playlist.name),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    track: Track,
    playlist: Playlist,
    index: Int,
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    TrackRow(
        track = track,
        active = state.currentTrack?.id == track.id,
        isPlaying = state.isPlaying,
        showArtwork = true,
        showDivider = true,
        onClick = {
            controller.playTrack(
                track,
                playlist.tracks,
                source = PlaybackSource(PlaybackSourceType.Playlist, playlist.id, playlist.name),
            )
        },
        trailing = {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { controller.openTrackActions(track) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.MoreHoriz,
                    contentDescription = "更多操作",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (!playlist.readonly) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { controller.removeTrackFromPlaylist(playlist, index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Close,
                        contentDescription = "从歌单移除",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    )
}

@Composable
internal fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember(initialName) { mutableStateOf(initialName) }
    var error by remember(initialName) { mutableStateOf<String?>(null) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
        },
        text = {
            Column {
                val shape = RoundedCornerShape(14.dp)
                BasicTextField(
                    value = name,
                    onValueChange = { raw ->
                        name = raw.filterNot { it == '\r' || it == '\n' }
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(AppSurfaces.insetContainerColor)
                                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (name.isEmpty()) {
                                Text(
                                    text = "歌单名称",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        error = "请输入歌单名称"
                    } else {
                        onConfirm(trimmed)
                    }
                },
            ) {
                Text(
                    text = confirmLabel,
                    color = scheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}
