package com.kaori.shared.state

import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class KaoriTab(val label: String, val description: String) {
    Home("主页", "继续聆听与每日精选"),
    Library("曲库", "专辑、艺人与歌单"),
    Search("搜索", "在 Navidrome 中检索"),
    Settings("设置", "外观与播放偏好"),
}

data class DemoTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Int,
    val year: Int,
    val genre: String,
    val artworkUrl: String? = null,
) {
    val durationLabel: String
        get() {
            val minutes = durationSeconds / 60
            val seconds = durationSeconds % 60
            return "$minutes:${seconds.toString().padStart(2, '0')}"
        }
}

object KaoriDemoData {
    val tracks: List<DemoTrack> = listOf(
        DemoTrack("blue-hour", "Blue Hour", "Lumen Ensemble", "After Rain", 238, 2026, "Indie"),
        DemoTrack("glass-garden", "Glass Garden", "Nao & The Quiet", "Soft Focus", 204, 2025, "Dream Pop"),
        DemoTrack("low-tide", "Low Tide", "Mira Vale", "Salt & Snow", 267, 2024, "Ambient"),
        DemoTrack("paper-moon", "Paper Moon", "Kite Club", "Night Postcards", 191, 2026, "City Pop"),
        DemoTrack("seafoam", "Seafoam", "Hana Kō", "Tidal", 222, 2025, "Folk"),
        DemoTrack("periwinkle-sky", "Periwinkle Sky", "Kaori Radio", "Palette Sessions", 215, 2026, "Lo-fi"),
    )

    val genres: List<String> = listOf("Indie", "Dream Pop", "Ambient", "City Pop", "Folk", "Lo-fi")
    val recentlyAdded: List<DemoTrack> = listOf(tracks[0], tracks[5], tracks[3], tracks[1])
}

data class KaoriUiState(
    val selectedTab: KaoriTab = KaoriTab.Home,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val libraryFilter: String = "全部",
    val searchQuery: String = "",
    val isPlaying: Boolean = false,
    val currentTrackIndex: Int = 0,
    val queueOpen: Boolean = false,
) {
    val currentTrack: DemoTrack
        get() = KaoriDemoData.tracks[currentTrackIndex.coerceIn(0, KaoriDemoData.tracks.lastIndex)]

    val libraryTracks: List<DemoTrack>
        get() = if (libraryFilter == "全部") {
            KaoriDemoData.tracks
        } else {
            KaoriDemoData.tracks.filter { it.genre == libraryFilter }
        }

    val searchResults: List<DemoTrack>
        get() {
            val query = searchQuery.trim()
            if (query.isEmpty()) return emptyList()
            return KaoriDemoData.tracks.filter { track ->
                track.title.contains(query, ignoreCase = true) ||
                    track.artist.contains(query, ignoreCase = true) ||
                    track.album.contains(query, ignoreCase = true) ||
                    track.genre.contains(query, ignoreCase = true)
            }
        }
}

class KaoriAppController(initialState: KaoriUiState = KaoriUiState()) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<KaoriUiState> = _state.asStateFlow()

    fun selectTab(tab: KaoriTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _state.update { it.copy(appearance = it.appearance.copy(themeMode = mode)) }
    }

    fun selectPalette(id: KaoriPaletteId) {
        _state.update { it.copy(appearance = it.appearance.copy(paletteId = id)) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(dynamicColorEnabled = enabled)) }
    }

    fun setAmoledPureBlack(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(amoledPureBlack = enabled)) }
    }

    fun setGlassBottomBarEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(glassBottomBarEnabled = enabled)) }
    }

    fun setGlassPanelsEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(glassPanelsEnabled = enabled)) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun setLibraryFilter(filter: String) {
        _state.update { it.copy(libraryFilter = filter) }
    }

    fun togglePlayback() {
        _state.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun toggleQueue() {
        _state.update { it.copy(queueOpen = !it.queueOpen) }
    }

    fun closeQueue() {
        _state.update { it.copy(queueOpen = false) }
    }

    fun playTrack(index: Int) {
        val count = KaoriDemoData.tracks.size
        _state.update {
            it.copy(currentTrackIndex = index.mod(count), isPlaying = true)
        }
    }

    fun selectTrack(index: Int) {
        val count = KaoriDemoData.tracks.size
        _state.update { it.copy(currentTrackIndex = index.mod(count)) }
    }

    fun nextTrack() {
        _state.update {
            it.copy(currentTrackIndex = (it.currentTrackIndex + 1).mod(KaoriDemoData.tracks.size))
        }
    }

    fun previousTrack() {
        _state.update {
            it.copy(currentTrackIndex = (it.currentTrackIndex - 1 + KaoriDemoData.tracks.size).mod(KaoriDemoData.tracks.size))
        }
    }
}
