package com.kaori.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriDemoData
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.TrackRow
import com.kaori.shared.ui.icons.KaoriIcons

@Suppress("DEPRECATION")
@Composable
fun SearchScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val query = state.searchQuery
    val trimmed = query.trim()
    val results = state.searchResults
    val tracks = KaoriDemoData.tracks

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Text(
                text = "搜索",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = "支持按歌曲、艺人、专辑与流派检索 Navidrome 曲库。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(AppSurfaces.insetContainerColor)
                .border(
                    width = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(22.dp),
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = KaoriIcons.Search,
                contentDescription = null,
                tint = if (trimmed.isEmpty()) scheme.onSurfaceVariant else scheme.primary,
                modifier = Modifier.size(21.dp),
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = controller::setSearchQuery,
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索歌曲、艺人或专辑",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { controller.setSearchQuery("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KaoriIcons.Close,
                        contentDescription = "清空搜索",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KaoriDemoData.genres.forEach { genre ->
                AccentChip(
                    label = genre,
                    selected = trimmed.equals(genre, ignoreCase = true),
                    onClick = { controller.setSearchQuery(genre) },
                )
            }
        }

        when {
            trimmed.isEmpty() -> {
                SectionHeader(
                    title = "不妨试试",
                    subtitle = "搜索框为空时展示的推荐曲目",
                )
                KaoriCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(8.dp),
                ) {
                    tracks.take(4).forEachIndexed { index, track ->
                        TrackRow(
                            track = track,
                            active = index == state.currentTrackIndex,
                            isPlaying = state.isPlaying,
                            onClick = { controller.playTrack(index) },
                        )
                    }
                }
            }

            results.isEmpty() -> {
                KaoriCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = KaoriIcons.Search,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "没有找到“$trimmed”",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                            )
                            Text(
                                text = "可以换一个关键词，或点击上方流派试试。",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            else -> {
                SectionHeader(
                    title = "搜索结果",
                    subtitle = "找到 ${results.size} 首匹配“$trimmed”的曲目",
                )
                KaoriCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(8.dp),
                ) {
                    results.forEach { track ->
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
        }
        Spacer(Modifier.height(4.dp))
    }
}
