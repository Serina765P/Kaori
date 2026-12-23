package com.kaori.shared.state

import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.data.toPersisted
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.HomeFeed
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.SearchResult
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.AlbumListType
import com.kaori.shared.core.network.ConnectionTestResult
import com.kaori.shared.core.network.OpenSubsonicClient
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.network.ServerConnectionInfo
import com.kaori.shared.core.network.SubsonicException
import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class KaoriTab(val label: String, val description: String) {
    Home("主页", "继续聆听与每日精选"),
    Library("曲库", "专辑、艺人与歌单"),
    Search("搜索", "在 Navidrome 中检索"),
    Settings("设置", "外观与播放偏好"),
}

enum class LibrarySection(val label: String) {
    Albums("专辑"),
    Artists("艺术家"),
    Playlists("歌单"),
    Genres("流派"),
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(val info: ServerConnectionInfo) : ConnectionTestState
    data class Failure(val message: String, val code: Int? = null) : ConnectionTestState
}

object KaoriDemoData {
    val tracks: List<Track> = listOf(
        Track("blue-hour", "Blue Hour", "Lumen Ensemble", album = "After Rain", durationSeconds = 238, year = 2026, genre = "Indie"),
        Track("glass-garden", "Glass Garden", "Nao & The Quiet", album = "Soft Focus", durationSeconds = 204, year = 2025, genre = "Dream Pop"),
        Track("low-tide", "Low Tide", "Mira Vale", album = "Salt & Snow", durationSeconds = 267, year = 2024, genre = "Ambient"),
        Track("paper-moon", "Paper Moon", "Kite Club", album = "Night Postcards", durationSeconds = 191, year = 2026, genre = "City Pop"),
        Track("seafoam", "Seafoam", "Hana Kō", album = "Tidal", durationSeconds = 222, year = 2025, genre = "Folk"),
        Track("periwinkle-sky", "Periwinkle Sky", "Kaori Radio", album = "Palette Sessions", durationSeconds = 215, year = 2026, genre = "Lo-fi"),
    )

    val genres: List<String> = listOf("Indie", "Dream Pop", "Ambient", "City Pop", "Folk", "Lo-fi")
    val recentlyAdded: List<Track> = listOf(tracks[0], tracks[5], tracks[3], tracks[1])
}

data class KaoriUiState(
    val selectedTab: KaoriTab = KaoriTab.Home,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val libraryFilter: String = "全部",
    val searchQuery: String = "",
    val isPlaying: Boolean = false,
    val currentTrackIndex: Int = 0,
    val queue: List<Track> = KaoriDemoData.tracks,
    val queueOpen: Boolean = false,
    val servers: List<ServerConfig> = emptyList(),
    val activeServerId: String? = null,
    val connectionTest: ConnectionTestState = ConnectionTestState.Idle,
    val homeFeed: HomeFeed = HomeFeed(),
    val homeLoading: Boolean = false,
    val homeError: String? = null,
    val homeErrorIsCredential: Boolean = false,
    val librarySection: LibrarySection = LibrarySection.Albums,
    val libraryAlbums: List<Album> = emptyList(),
    val libraryArtists: List<Artist> = emptyList(),
    val libraryPlaylists: List<Playlist> = emptyList(),
    val libraryGenres: List<Genre> = emptyList(),
    val loadedLibrarySections: Set<LibrarySection> = emptySet(),
    val loadingLibrarySections: Set<LibrarySection> = emptySet(),
    val libraryError: String? = null,
    val libraryErrorIsCredential: Boolean = false,
    val albumDetailId: String? = null,
    val albumDetail: Album? = null,
    val albumDetailLoading: Boolean = false,
    val albumDetailError: String? = null,
    val albumDetailErrorIsCredential: Boolean = false,
    val searchResult: SearchResult = SearchResult(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchErrorIsCredential: Boolean = false,
) {
    val activeServer: ServerConfig?
        get() = servers.firstOrNull { it.id == activeServerId }

    val hasActiveServer: Boolean
        get() = activeServerId != null && activeServer != null

    val currentTrack: Track?
        get() = queue.getOrNull(currentTrackIndex)

    val libraryTracks: List<Track>
        get() = if (libraryFilter == "全部") {
            KaoriDemoData.tracks
        } else {
            KaoriDemoData.tracks.filter { it.genre == libraryFilter }
        }

    val searchResults: List<Track>
        get() = searchResult.tracks
}

class KaoriAppController(
    initialState: KaoriUiState = KaoriUiState(),
    private val settingsRepository: KaoriSettingsRepository? = null,
    private val clientFactory: OpenSubsonicClientFactory = OpenSubsonicClientFactory(),
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<KaoriUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeClient: OpenSubsonicClient? = null
    private var homeJob: Job? = null
    private val libraryJobs = mutableMapOf<LibrarySection, Job>()
    private var albumJob: Job? = null
    private var searchJob: Job? = null
    private var testConnectionJob: Job? = null

    init {
        val repository = settingsRepository
        if (repository != null) {
            val persisted = repository.load()
            val activeId = persisted.activeServerId
                ?.takeIf { id -> persisted.servers.any { it.id == id } }
                ?: persisted.servers.firstOrNull()?.id
            _state.update {
                it.copy(
                    appearance = persisted.appearance.toAppearance(),
                    servers = persisted.servers,
                    activeServerId = activeId,
                )
            }
            if (activeId != null) {
                bindActiveClient(activeId, refresh = true)
            }
        } else {
            val activeId = _state.value.activeServerId
            if (activeId != null && _state.value.servers.any { it.id == activeId }) {
                bindActiveClient(activeId, refresh = false)
            }
        }
    }

    fun selectTab(tab: KaoriTab) {
        _state.update { it.copy(selectedTab = tab) }
        if (tab == KaoriTab.Library) {
            ensureLibrarySectionLoaded(_state.value.librarySection)
        }
    }

    fun close() {
        cancelDataJobs()
        scope.cancel()
    }

    fun setThemeMode(mode: ThemeMode) {
        _state.update { it.copy(appearance = it.appearance.copy(themeMode = mode)) }
        persistSettings()
    }

    fun selectPalette(id: KaoriPaletteId) {
        _state.update { it.copy(appearance = it.appearance.copy(paletteId = id)) }
        persistSettings()
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(dynamicColorEnabled = enabled)) }
        persistSettings()
    }

    fun setAmoledPureBlack(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(amoledPureBlack = enabled)) }
        persistSettings()
    }

    fun setGlassBottomBarEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(glassBottomBarEnabled = enabled)) }
        persistSettings()
    }

    fun setGlassPanelsEnabled(enabled: Boolean) {
        _state.update { it.copy(appearance = it.appearance.copy(glassPanelsEnabled = enabled)) }
        persistSettings()
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    searchResult = SearchResult(tracks = demoTracksForQuery(query)),
                    searchLoading = false,
                    searchError = null,
                    searchErrorIsCredential = false,
                )
            }
            return
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update {
                it.copy(
                    searchResult = SearchResult(),
                    searchLoading = false,
                    searchError = null,
                    searchErrorIsCredential = false,
                )
            }
            return
        }
        _state.update { it.copy(searchLoading = true, searchError = null, searchErrorIsCredential = false) }
        searchJob = scope.launch {
            delay(350)
            try {
                val result = client.search3(trimmed)
                if (activeClient !== client || _state.value.searchQuery.trim() != trimmed) return@launch
                _state.update {
                    it.copy(
                        searchResult = result,
                        searchLoading = false,
                        searchError = null,
                        searchErrorIsCredential = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient === client && _state.value.searchQuery.trim() == trimmed) {
                    _state.update {
                        it.copy(
                            searchResult = SearchResult(),
                            searchLoading = false,
                            searchError = e.userMessage(),
                            searchErrorIsCredential = e.isCredentialError(),
                        )
                    }
                }
            }
        }
    }

    fun setLibraryFilter(filter: String) {
        _state.update { it.copy(libraryFilter = filter) }
    }

    fun selectLibrarySection(section: LibrarySection) {
        _state.update { it.copy(librarySection = section) }
        ensureLibrarySectionLoaded(section)
    }

    fun refreshLibrarySection(section: LibrarySection) {
        ensureLibrarySectionLoaded(section, force = true)
    }

    fun refreshHome() {
        homeJob?.cancel()
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    homeFeed = HomeFeed(),
                    homeLoading = false,
                    homeError = null,
                    homeErrorIsCredential = false,
                )
            }
            return
        }
        _state.update { it.copy(homeLoading = true, homeError = null, homeErrorIsCredential = false) }
        homeJob = scope.launch {
            try {
                val newest = client.getAlbumList2(AlbumListType.Newest, size = 12)
                val frequent = client.getAlbumList2(AlbumListType.Frequent, size = 12)
                val random = client.getAlbumList2(AlbumListType.Random, size = 12)
                if (activeClient !== client) return@launch
                _state.update {
                    it.copy(
                        homeFeed = HomeFeed(
                            recentlyAdded = newest,
                            frequentlyPlayed = frequent,
                            random = random,
                        ),
                        homeLoading = false,
                        homeError = null,
                        homeErrorIsCredential = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update {
                    it.copy(
                        homeLoading = false,
                        homeError = e.userMessage(),
                        homeErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun openAlbum(albumId: String) {
        albumJob?.cancel()
        val cached = findAlbum(albumId)
        _state.update {
            it.copy(
                albumDetailId = albumId,
                albumDetail = cached,
                albumDetailLoading = true,
                albumDetailError = null,
                albumDetailErrorIsCredential = false,
            )
        }
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    albumDetailLoading = false,
                    albumDetailError = "尚未配置服务器，请先在设置中连接 Navidrome。",
                    albumDetailErrorIsCredential = false,
                )
            }
            return
        }
        albumJob = scope.launch {
            try {
                val album = client.getAlbum(albumId)
                if (activeClient !== client || _state.value.albumDetailId != albumId) return@launch
                _state.update {
                    it.copy(
                        albumDetail = album,
                        albumDetailLoading = false,
                        albumDetailError = null,
                        albumDetailErrorIsCredential = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client || _state.value.albumDetailId != albumId) return@launch
                _state.update {
                    it.copy(
                        albumDetailLoading = false,
                        albumDetailError = e.userMessage(),
                        albumDetailErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun closeAlbum() {
        albumJob?.cancel()
        _state.update {
            it.copy(
                albumDetailId = null,
                albumDetail = null,
                albumDetailLoading = false,
                albumDetailError = null,
                albumDetailErrorIsCredential = false,
            )
        }
    }

    fun toggleAlbumStar(album: Album) {
        val client = activeClient ?: return
        if (album.id.isBlank()) return
        val target = !album.starred
        _state.update { it.copy(albumDetailError = null, albumDetailErrorIsCredential = false) }
        scope.launch {
            try {
                if (target) {
                    client.star(albumIds = listOf(album.id))
                } else {
                    client.unstar(albumIds = listOf(album.id))
                }
                if (activeClient !== client) return@launch
                updateAlbumStarred(album.id, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient === client) {
                    _state.update {
                        it.copy(
                            albumDetailError = e.userMessage(),
                            albumDetailErrorIsCredential = e.isCredentialError(),
                        )
                    }
                }
            }
        }
    }

    fun toggleTrackStar(track: Track) {
        val client = activeClient ?: return
        if (track.id.isBlank()) return
        val target = !track.starred
        _state.update { it.copy(albumDetailError = null, albumDetailErrorIsCredential = false) }
        scope.launch {
            try {
                if (target) {
                    client.star(songIds = listOf(track.id))
                } else {
                    client.unstar(songIds = listOf(track.id))
                }
                if (activeClient !== client) return@launch
                updateTrackStarred(track.id, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient === client) {
                    _state.update {
                        it.copy(
                            albumDetailError = e.userMessage(),
                            albumDetailErrorIsCredential = e.isCredentialError(),
                        )
                    }
                }
            }
        }
    }

    fun saveServer(config: ServerConfig, activate: Boolean = true): Boolean {
        val normalized = config.sanitizedCredentials().copy(
            id = config.id.ifBlank { generateServerId() },
            name = config.name.trim(),
            baseUrl = config.normalizedBaseUrl,
            username = config.username.trim(),
        )
        if (normalized.validationError() != null) return false
        val updated = _state.value.servers.toMutableList()
        val index = updated.indexOfFirst { it.id == normalized.id }
        if (index >= 0) updated[index] = normalized else updated.add(normalized)
        _state.update {
            it.copy(
                servers = updated,
                activeServerId = if (activate) normalized.id else it.activeServerId,
            )
        }
        persistSettings()
        if (activate) bindActiveClient(normalized.id, refresh = true)
        return true
    }

    fun selectServer(id: String): Boolean {
        if (_state.value.servers.none { it.id == id }) return false
        _state.update { it.copy(activeServerId = id) }
        persistSettings()
        bindActiveClient(id, refresh = true)
        return true
    }

    fun deleteServer(id: String) {
        val current = _state.value
        if (current.servers.none { it.id == id }) return
        val remaining = current.servers.filterNot { it.id == id }
        val wasActive = current.activeServerId == id
        val nextActive = if (wasActive) remaining.firstOrNull()?.id else current.activeServerId
        _state.update {
            it.copy(
                servers = remaining,
                activeServerId = nextActive?.takeIf { active -> remaining.any { server -> server.id == active } },
            )
        }
        persistSettings()
        if (wasActive) {
            val active = _state.value.activeServerId
            if (active != null) {
                bindActiveClient(active, refresh = true)
            } else {
                bindActiveClient(null, refresh = false)
            }
        }
    }

    fun testConnection(config: ServerConfig) {
        val validation = config.validationError()
        if (validation != null) {
            testConnectionJob?.cancel()
            _state.update { it.copy(connectionTest = ConnectionTestState.Failure(validation)) }
            return
        }
        testConnectionJob?.cancel()
        val candidate = config.sanitizedCredentials().copy(
            baseUrl = config.normalizedBaseUrl,
            username = config.username.trim(),
        )
        _state.update { it.copy(connectionTest = ConnectionTestState.Testing) }
        testConnectionJob = scope.launch {
            val result = clientFactory.create(candidate).testConnection()
            _state.update { state ->
                state.copy(
                    connectionTest = when (result) {
                        is ConnectionTestResult.Success -> ConnectionTestState.Success(result.info)
                        is ConnectionTestResult.Failure -> ConnectionTestState.Failure(result.message, result.code)
                    },
                )
            }
        }
    }

    fun clearConnectionTest() {
        testConnectionJob?.cancel()
        testConnectionJob = null
        _state.update { it.copy(connectionTest = ConnectionTestState.Idle) }
    }

    fun togglePlayback() {
        if (_state.value.queue.isEmpty()) return
        _state.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun toggleQueue() {
        if (_state.value.queue.isEmpty()) return
        _state.update { it.copy(queueOpen = !it.queueOpen) }
    }

    fun closeQueue() {
        _state.update { it.copy(queueOpen = false) }
    }

    fun playTrack(index: Int) {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        _state.update { it.copy(currentTrackIndex = index.mod(queueSize), isPlaying = true) }
    }

    fun playTrack(track: Track, context: List<Track> = listOf(track)) {
        val queue = if (context.any { it.id == track.id }) context else listOf(track)
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.update { it.copy(queue = queue, currentTrackIndex = index, isPlaying = true) }
    }

    fun selectTrack(index: Int) {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        _state.update { it.copy(currentTrackIndex = index.mod(queueSize)) }
    }

    fun nextTrack() {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        _state.update { it.copy(currentTrackIndex = (it.currentTrackIndex + 1).mod(queueSize)) }
    }

    fun previousTrack() {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        _state.update { it.copy(currentTrackIndex = (it.currentTrackIndex - 1 + queueSize).mod(queueSize)) }
    }

    private fun ensureLibrarySectionLoaded(section: LibrarySection, force: Boolean = false) {
        val client = activeClient ?: return
        val current = _state.value
        if (!force && (section in current.loadedLibrarySections || section in current.loadingLibrarySections)) {
            return
        }
        libraryJobs[section]?.cancel()
        _state.update {
            it.copy(
                loadingLibrarySections = it.loadingLibrarySections + section,
                libraryError = null,
                libraryErrorIsCredential = false,
            )
        }
        libraryJobs[section] = scope.launch {
            try {
                when (section) {
                    LibrarySection.Albums -> {
                        val items = client.getAlbumList2(AlbumListType.AlphabeticalByName, size = 500)
                        applyLibrarySuccess(client, section) { it.copy(libraryAlbums = items) }
                    }
                    LibrarySection.Artists -> {
                        val items = client.getArtists()
                        applyLibrarySuccess(client, section) { it.copy(libraryArtists = items) }
                    }
                    LibrarySection.Playlists -> {
                        val items = client.getPlaylists()
                        applyLibrarySuccess(client, section) { it.copy(libraryPlaylists = items) }
                    }
                    LibrarySection.Genres -> {
                        val items = client.getGenres()
                        applyLibrarySuccess(client, section) { it.copy(libraryGenres = items) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update {
                    it.copy(
                        loadingLibrarySections = it.loadingLibrarySections - section,
                        libraryError = e.userMessage(),
                        libraryErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    private fun applyLibrarySuccess(
        client: OpenSubsonicClient,
        section: LibrarySection,
        transform: (KaoriUiState) -> KaoriUiState,
    ) {
        if (activeClient !== client) return
        _state.update { state ->
            val updated = transform(state)
            updated.copy(
                loadedLibrarySections = state.loadedLibrarySections + section,
                loadingLibrarySections = state.loadingLibrarySections - section,
                libraryError = null,
                libraryErrorIsCredential = false,
            )
        }
    }

    private fun bindActiveClient(serverId: String?, refresh: Boolean) {
        cancelDataJobs()
        val config = _state.value.servers.firstOrNull { it.id == serverId }
        activeClient = config?.let { clientFactory.create(it) }
        _state.update { state ->
            val clearDemoQueue = config != null &&
                state.queue.isNotEmpty() &&
                state.queue.all { track -> KaoriDemoData.tracks.any { it.id == track.id } }
            val queue = if (clearDemoQueue) emptyList() else state.queue
            val currentTrackIndex = when {
                queue.isEmpty() -> -1
                state.currentTrackIndex !in queue.indices -> 0
                else -> state.currentTrackIndex
            }
            state.copy(
                activeServerId = config?.id,
                queue = queue,
                currentTrackIndex = currentTrackIndex,
                isPlaying = if (queue.isEmpty()) false else state.isPlaying,
                queueOpen = if (clearDemoQueue || queue.isEmpty()) false else state.queueOpen,
                connectionTest = ConnectionTestState.Idle,
                homeFeed = HomeFeed(),
                homeLoading = false,
                homeError = null,
                homeErrorIsCredential = false,
                libraryAlbums = emptyList(),
                libraryArtists = emptyList(),
                libraryPlaylists = emptyList(),
                libraryGenres = emptyList(),
                loadedLibrarySections = emptySet(),
                loadingLibrarySections = emptySet(),
                libraryError = null,
                libraryErrorIsCredential = false,
                albumDetailId = null,
                albumDetail = null,
                albumDetailLoading = false,
                albumDetailError = null,
                albumDetailErrorIsCredential = false,
                searchResult = SearchResult(),
                searchLoading = false,
                searchError = null,
                searchErrorIsCredential = false,
            )
        }
        if (config != null && refresh) {
            refreshHome()
            if (_state.value.selectedTab == KaoriTab.Library) {
                ensureLibrarySectionLoaded(_state.value.librarySection)
            }
            if (_state.value.searchQuery.isNotBlank()) {
                setSearchQuery(_state.value.searchQuery)
            }
        }
    }

    private fun cancelDataJobs() {
        homeJob?.cancel()
        homeJob = null
        libraryJobs.values.forEach { it.cancel() }
        libraryJobs.clear()
        albumJob?.cancel()
        albumJob = null
        searchJob?.cancel()
        searchJob = null
        testConnectionJob?.cancel()
        testConnectionJob = null
    }

    private fun updateAlbumStarred(albumId: String, starred: Boolean) {
        fun List<Album>.withStarred(): List<Album> =
            map { if (it.id == albumId) it.copy(starred = starred) else it }

        _state.update { state ->
            state.copy(
                homeFeed = state.homeFeed.copy(
                    recentlyAdded = state.homeFeed.recentlyAdded.withStarred(),
                    frequentlyPlayed = state.homeFeed.frequentlyPlayed.withStarred(),
                    random = state.homeFeed.random.withStarred(),
                ),
                libraryAlbums = state.libraryAlbums.withStarred(),
                searchResult = state.searchResult.copy(albums = state.searchResult.albums.withStarred()),
                albumDetail = state.albumDetail?.let { if (it.id == albumId) it.copy(starred = starred) else it },
            )
        }
    }

    private fun updateTrackStarred(trackId: String, starred: Boolean) {
        _state.update { state ->
            state.copy(
                searchResult = state.searchResult.copy(
                    tracks = state.searchResult.tracks.map {
                        if (it.id == trackId) it.copy(starred = starred) else it
                    },
                ),
                albumDetail = state.albumDetail?.let { album ->
                    album.copy(
                        tracks = album.tracks.map {
                            if (it.id == trackId) it.copy(starred = starred) else it
                        },
                    )
                },
            )
        }
    }

    private fun findAlbum(albumId: String): Album? {
        val state = _state.value
        return state.homeFeed.recentlyAdded.firstOrNull { it.id == albumId }
            ?: state.homeFeed.frequentlyPlayed.firstOrNull { it.id == albumId }
            ?: state.homeFeed.random.firstOrNull { it.id == albumId }
            ?: state.libraryAlbums.firstOrNull { it.id == albumId }
            ?: state.searchResult.albums.firstOrNull { it.id == albumId }
    }

    private fun demoTracksForQuery(query: String): List<Track> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return KaoriDemoData.tracks.filter { track ->
            track.title.contains(trimmed, ignoreCase = true) ||
                track.artist.contains(trimmed, ignoreCase = true) ||
                track.album.contains(trimmed, ignoreCase = true) ||
                track.genre?.contains(trimmed, ignoreCase = true) == true
        }
    }

    private fun persistSettings() {
        val repository = settingsRepository ?: return
        val state = _state.value
        repository.save(
            PersistedSettings(
                appearance = state.appearance.toPersisted(),
                servers = state.servers,
                activeServerId = state.activeServerId,
            ),
        )
    }

    private fun generateServerId(): String =
        "srv-${Random.nextLong().toString().replace("-", "")}"

    private fun Throwable.isCredentialError(): Boolean = (this as? SubsonicException)?.isCredentialError == true

    private fun Throwable.userMessage(): String = when (this) {
        is SubsonicException -> message ?: "请求失败。"
        else -> message?.takeIf { it.isNotBlank() } ?: "请求失败，请稍后重试。"
    }
}
