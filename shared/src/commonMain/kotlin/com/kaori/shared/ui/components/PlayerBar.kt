package com.kaori.shared.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.Track
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.icons.KaoriIcons
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule

@Composable
fun PlayerBar(
    track: Track,
    isPlaying: Boolean,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    expanded: Boolean,
    queueOpen: Boolean,
    onPlayToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onQueueToggle: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
) {
    val shape = rememberCapsuleShape()
    val barHeight = if (expanded) 82.dp else 66.dp
    GlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = shape,
        modifier = modifier.fillMaxWidth().height(barHeight),
        fallbackColor = AppSurfaces.modalContainerColor,
        shadowElevation = 12.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkTile(
                track = track,
                size = if (expanded) 58.dp else 48.dp,
                cornerRadius = 16.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                ProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
                if (expanded) {
                    Spacer(Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatTime((track.durationSeconds * progress).toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${track.genre ?: "未分类"} · ${track.year ?: "未知年份"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatTime(track.durationSeconds),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            if (expanded) {
                PlayerIconButton(
                    icon = KaoriIcons.SkipPrevious,
                    contentDescription = "上一首",
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onPrevious,
                )
            }
            PlayPauseButton(isPlaying = isPlaying, onClick = onPlayToggle)
            if (expanded) {
                PlayerIconButton(
                    icon = KaoriIcons.SkipNext,
                    contentDescription = "下一首",
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onNext,
                )
            }
            PlayerIconButton(
                icon = KaoriIcons.QueueMusic,
                contentDescription = if (queueOpen) "收起播放队列" else "展开播放队列",
                tint = if (queueOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onQueueToggle,
            )
        }
    }
}

@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(42.dp),
        shape = CircleShape,
        color = AppAccents.fill,
        contentColor = AppAccents.onFill,
        shadowElevation = 1.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = AppAccents.onFill,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun QueuePanel(
    tracks: List<Track>,
    currentTrack: Track,
    isPlaying: Boolean,
    backdrop: Backdrop,
    glassEnabled: Boolean,
    onClose: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    val upcoming = buildList {
        if (tracks.isNotEmpty()) {
            val start = tracks.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
            repeat(minOf(4, tracks.size)) { offset ->
                add(tracks[(start + offset) % tracks.size])
            }
        }
    }
    GlassSurface(
        backdrop = backdrop,
        glassEnabled = glassEnabled,
        shape = shape,
        modifier = modifier.fillMaxWidth(),
        fallbackColor = AppSurfaces.modalContainerColor,
        shadowElevation = 18.dp,
        contentPadding = PaddingValues(14.dp),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "播放队列",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "当前歌曲与接下来 ${(upcoming.size - 1).coerceAtLeast(0)} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Close,
                        contentDescription = "关闭播放队列",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            upcoming.forEach { track ->
                val index = tracks.indexOf(track)
                TrackRow(
                    track = track,
                    active = track.id == currentTrack.id,
                    isPlaying = isPlaying,
                    showDuration = false,
                    onClick = { onSelectTrack(index) },
                )
            }
        }
    }
}

@Composable
private fun rememberCapsuleShape(): Capsule = remember { Capsule() }

private fun formatTime(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return "${safe / 60}:${(safe % 60).toString().padStart(2, '0')}"
}
