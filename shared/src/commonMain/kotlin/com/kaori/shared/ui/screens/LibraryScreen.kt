package com.kaori.shared.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriDemoData
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AlbumCard
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow

private val LibraryFilters = listOf("全部", "Indie", "Dream Pop", "Ambient", "City Pop", "Folk", "Lo-fi")

@Composable
fun LibraryScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val tracks = KaoriDemoData.tracks
    val filtered = state.libraryTracks

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = "曲库",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Badge(text = "离线示例")
            }
            Text(
                text = "专辑、艺人与歌单会在这里按 ID3 标签整理。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryFilters.forEach { filter ->
                AccentChip(
                    label = filter,
                    selected = state.libraryFilter == filter,
                    onClick = { controller.setLibraryFilter(filter) },
                )
            }
        }

        SectionHeader(
            title = "专辑",
            subtitle = "共 ${filtered.size} 张匹配当前筛选",
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 680.dp) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                filtered.chunked(columns).forEach { rowTracks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowTracks.forEach { track ->
                            val index = tracks.indexOf(track)
                            AlbumCard(
                                track = track,
                                onClick = { controller.playTrack(index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - rowTracks.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        SectionHeader(
            title = "歌曲",
            subtitle = if (state.libraryFilter == "全部") "全部 ${filtered.size} 首" else "${state.libraryFilter} · ${filtered.size} 首",
        )
        if (filtered.isEmpty()) {
            KaoriCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "这个流派暂时没有示例曲目。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            KaoriCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(8.dp),
            ) {
                filtered.forEach { track ->
                    val index = tracks.indexOf(track)
                    TrackRow(
                        track = track,
                        active = index == state.currentTrackIndex,
                        isPlaying = state.isPlaying,
                        onClick = { controller.playTrack(index) },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
