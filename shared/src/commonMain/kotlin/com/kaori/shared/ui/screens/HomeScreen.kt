package com.kaori.shared.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriDemoData
import com.kaori.shared.state.KaoriTab
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.ArtworkTile
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun HomeScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val resolved = LocalKaoriResolvedTheme.current
    val scheme = MaterialTheme.colorScheme
    val current = state.currentTrack
    val tracks = KaoriDemoData.tracks

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column {
            Text(
                text = "KAORI · ${resolved.palette.localizedName}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "晚上好",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = "从你的 Navidrome 曲库里挑了些适合此刻的声音。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        KaoriCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkTile(
                    track = current,
                    size = 92.dp,
                    cornerRadius = 24.dp,
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "继续聆听",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        text = "${current.artist} · ${current.album}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PrimaryButton(
                            text = if (state.isPlaying) "暂停" else "播放",
                            onClick = controller::togglePlayback,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (state.isPlaying) KaoriIcons.Pause else KaoriIcons.Play,
                                    contentDescription = null,
                                    tint = AppAccents.onFill,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                        AccentChip(
                            label = if (state.queueOpen) "收起队列" else "队列 ${tracks.size}",
                            selected = state.queueOpen,
                            onClick = controller::toggleQueue,
                        )
                    }
                }
            }
        }

        SectionHeader(
            title = "最近添加",
            subtitle = "来自你最近同步的专辑",
            trailing = {
                AccentChip(
                    label = "查看曲库",
                    selected = false,
                    onClick = { controller.selectTab(KaoriTab.Library) },
                )
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KaoriDemoData.recentlyAdded.forEach { track ->
                val index = tracks.indexOf(track)
                AlbumCard(
                    track = track,
                    onClick = { controller.playTrack(index) },
                    modifier = Modifier.width(148.dp),
                )
            }
        }

        SectionHeader(
            title = "为你推荐",
            subtitle = "根据当前配色与聆听习惯混排",
        )
        KaoriCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(8.dp),
        ) {
            tracks.drop(1).take(4).forEachIndexed { offset, track ->
                val index = offset + 1
                TrackRow(
                    track = track,
                    active = index == state.currentTrackIndex,
                    isPlaying = state.isPlaying,
                    onClick = { controller.playTrack(index) },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
