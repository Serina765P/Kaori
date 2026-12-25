package com.kaori.shared.state

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.CacheDirectoryStats
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.cache.clearCoverCache as clearPlatformCoverCache
import com.kaori.shared.core.cache.coverCacheStats as platformCoverCacheStats
import com.kaori.shared.core.cache.defaultAudioCacheLimitBytes
import com.kaori.shared.core.cache.getAvailableStorageBytes
import com.kaori.shared.core.cache.platformAudioCacheStats
import com.kaori.shared.core.cache.platformClearAudioCache
import com.kaori.shared.core.cache.readCoverCacheBytes as readPlatformCoverCacheBytes
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.data.toPersisted
import com.kaori.shared.core.db.CreditHitRecord
import com.kaori.shared.core.db.IndexedTrackRecord
import com.kaori.shared.core.db.KaoriDatabase
import com.kaori.shared.core.db.KaoriDatabaseMigrator
import com.kaori.shared.core.db.SearchHistoryEntry
import com.kaori.shared.core.db.decodeSanitizedTrackJson
import com.kaori.shared.core.db.encodeSanitizedTrackJson
import com.kaori.shared.core.db.toIndexedTrackRecord
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.ContributorIndexStats
import com.kaori.shared.core.index.CreditMatch
import com.kaori.shared.core.index.LibraryCatalog
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.lyrics.LyricsPlusClient
import com.kaori.shared.core.lyrics.LyricsSourceKind
import com.kaori.shared.core.lyrics.MultiSourceLyricsResolver
import com.kaori.shared.core.lyrics.NeteaseLyricsClient
import com.kaori.shared.core.lyrics.RichLyrics
import com.kaori.shared.core.lyrics.toLyrics
import com.kaori.shared.core.lyrics.toRichLyrics
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.HomeFeed
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.SearchResult
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.AlbumListType
import com.kaori.shared.core.network.ConnectionTestResult
import com.kaori.shared.core.network.LrclibClient
import com.kaori.shared.core.network.OpenSubsonicClient
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.network.ServerConnectionInfo
import com.kaori.shared.core.network.SubsonicApiException
import com.kaori.shared.core.network.SubsonicErrorCodes
import com.kaori.shared.core.network.SubsonicException
import com.kaori.shared.core.network.SubsonicHttpException
import com.kaori.shared.core.network.createKaoriHttpClient
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.KaoriMediaSessionActions
import com.kaori.shared.core.playback.NoOpAudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSession
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.ReconnectedMediaProvider
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.core.playback.ReplayGainCalculator
import com.kaori.shared.core.playback.ScrobbleQueue
import com.kaori.shared.core.playback.SeekAction
import com.kaori.shared.core.playback.SeekMode
import com.kaori.shared.core.playback.StreamSeekStrategy
import com.kaori.shared.core.playback.currentEpochMillis
import com.kaori.shared.core.playback.shouldScrobble
import com.kaori.shared.core.settings.PlaybackPreferences
import com.kaori.shared.core.settings.toPlaybackPreferences
import com.kaori.shared.core.util.synchronizedBlock
import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.decodeCoverPixelsForPalette
import com.kaori.shared.theme.extractSeedColor
import com.kaori.shared.theme.generated.KaoriPaletteId
import com.kaori.shared.theme.resolvedGlassBottomBarWidthFraction
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.URLBuilder
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

enum class KaoriTab(val label: String) {
    Home("主页"),
    Library("曲库"),
    Search("搜索"),
    Settings("设置"),
}

enum class LibrarySection(val label: String) {
    All("全部"),
    Albums("专辑"),
    Artists("艺人"),
    Playlists("歌单");

    internal val contentSections: List<LibrarySection>
        get() = if (this == All) entries.drop(1) else listOf(this)
}

enum class LibrarySort(val label: String) {
    RecentPlayed("最近播放"),
    RecentlyAdded("最近添加"),
    Alphabetical("按字母顺序"),
    Creator("艺人"),
    Year("年份"),
}

data class LibraryLoadError(val message: String, val isCredentialError: Boolean)

enum class SettingsSection(val title: String) {
    Server("服务器"),
    Playback("播放与音质"),
    Lyrics("歌词"),
    Cache("缓存与索引"),
    Appearance("外观"),
    About("关于"),
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(val info: ServerConnectionInfo) : ConnectionTestState
    data class Failure(val message: String, val code: Int? = null) : ConnectionTestState
}

sealed interface DetailRoute {
    data class Album(val albumId: String) : DetailRoute
    data class Artist(val name: String, val artistId: String?) : DetailRoute
    data class Playlist(val playlistId: String) : DetailRoute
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

data class SearchSuggestion(
    val text: String,
    val fromHistory: Boolean,
)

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
    val librarySection: LibrarySection = LibrarySection.All,
    val librarySort: LibrarySort = LibrarySort.RecentPlayed,
    val libraryGridView: Boolean = false,
    val libraryAlbums: List<Album> = emptyList(),
    val libraryArtists: List<Artist> = emptyList(),
    val libraryPlaylists: List<Playlist> = emptyList(),
    val libraryGenres: List<Genre> = emptyList(),
    val loadedLibrarySections: Set<LibrarySection> = emptySet(),
    val loadingLibrarySections: Set<LibrarySection> = emptySet(),
    val libraryLoadErrors: Map<LibrarySection, LibraryLoadError> = emptyMap(),
    val libraryError: String? = null,
    val libraryErrorIsCredential: Boolean = false,
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
    val recentPlayedTracks: List<Track> = emptyList(),
    val lastPlayedLibrarySources: Map<PlaybackSourceKey, Long> = emptyMap(),
    val starredTracks: List<Track> = emptyList(),
    val starredLoading: Boolean = false,
    val starredOpen: Boolean = false,
    val cachedTracks: List<Track> = emptyList(),
    val cachedOpen: Boolean = false,
    val albumDetailId: String? = null,
    val albumDetail: Album? = null,
    val albumDetailLoading: Boolean = false,
    val albumDetailError: String? = null,
    val albumDetailErrorIsCredential: Boolean = false,
    val artistDetailName: String? = null,
    val artistDetailId: String? = null,
    val artistDetail: Artist? = null,
    val artistDetailLoading: Boolean = false,
    val artistDetailError: String? = null,
    val artistDetailErrorIsCredential: Boolean = false,
    val artistCreditWorks: List<CreditMatch> = emptyList(),
    val playlistDetailId: String? = null,
    val playlistDetail: Playlist? = null,
    val playlistDetailLoading: Boolean = false,
    val playlistDetailError: String? = null,
    val playlistDetailErrorIsCredential: Boolean = false,
    val detailBackStack: List<DetailRoute> = emptyList(),
    val settingsSection: SettingsSection? = null,
    val searchResult: SearchResult = SearchResult(),
    val creditSearchMatches: List<CreditMatch> = emptyList(),
    val searchAlbumMatches: List<Album> = emptyList(),
    val searchArtistMatches: List<Artist> = emptyList(),
    val searchPlaylistMatches: List<Playlist> = emptyList(),
    val searchSuggestions: List<SearchSuggestion> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchErrorIsCredential: Boolean = false,
    val indexStats: ContributorIndexStats = ContributorIndexStats(),
    val indexSyncing: Boolean = false,
    val indexSyncProgress: String? = null,
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val repeatMode: RepeatMode = RepeatMode.Off,
    val shuffleEnabled: Boolean = false,
    val playbackError: String? = null,
    val nowPlayingOpen: Boolean = false,
    val nowPlayingLyricsOpen: Boolean = false,
    val creditsTrack: Track? = null,
    val trackActionsTrack: Track? = null,
    val artistPickerTrack: Track? = null,
    val addToPlaylistTrack: Track? = null,
    val addToPlaylistSubmitting: Boolean = false,
    val addToPlaylistError: String? = null,
    val addToPlaylistErrorIsCredential: Boolean = false,
    val currentLyrics: Lyrics? = null,
    val richLyrics: RichLyrics? = null,
    val lyricsSourceUsed: LyricsSourceKind? = null,
    val lyricsSourceLoading: LyricsSourceKind? = null,
    val lyricsLoading: Boolean = false,
    val artworkSeedArgb: Int? = null,
    val userVolume: Float = 1f,
    val playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
    val playbackSource: PlaybackSource? = null,
    val sleepTimerRemainingSeconds: Int? = null,
    val scrobblePendingCount: Int = 0,
    val serverCapabilities: ServerConnectionInfo? = null,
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

    val activeDetailRoute: DetailRoute?
        get() = detailBackStack.lastOrNull()
}

class KaoriAppController(
    initialState: KaoriUiState = KaoriUiState(),
    private val settingsRepository: KaoriSettingsRepository? = null,
    private val clientFactory: OpenSubsonicClientFactory = OpenSubsonicClientFactory(),
    private val audioEngine: AudioPlayerEngine = NoOpAudioPlayerEngine(),
    private val scrobbleQueue: ScrobbleQueue? = null,
    private val contributorIndex: ContributorIndex? = null,
    private val artworkBytesFetcher: (suspend (String) -> ByteArray?)? = null,
    private val audioCacheManager: AudioCacheManager? = null,
    private val libraryCatalogStore: LibraryCatalogStore? = null,
    private val playbackSessionStore: PlaybackSessionStore? = null,
    private val lrclibClient: LrclibClient? = null,
    preloadedSettings: PersistedSettings? = null,
    private val database: KaoriDatabase? = null,
    private val neteaseLyricsClient: NeteaseLyricsClient? = null,
    private val lyricsPlusClient: LyricsPlusClient? = null,
    private val awaitInitialFrame: suspend () -> Unit = {},
) {
    private val asyncStartupHydration: Boolean = preloadedSettings != null
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<KaoriUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settingsPersistenceLock = Any()
    private var activeClient: OpenSubsonicClient? = null
    private var ownedArtworkHttpClient: HttpClient? = null
    private var hydrationJob: Job? = null
    private var homeJob: Job? = null
    private val libraryJobs = mutableMapOf<LibrarySection, Job>()
    private val libraryCatalogMutex = Mutex()
    private var albumJob: Job? = null
    private var artistJob: Job? = null
    private var playlistJob: Job? = null
    private var searchJob: Job? = null
    private var starredJob: Job? = null
    private var cachedTracksJob: Job? = null
    private var indexSyncJob: Job? = null
    private var testConnectionJob: Job? = null
    private var engineJob: Job? = null
    private var reconnectJob: Job? = null
    private var probeJob: Job? = null
    private var lyricsJob: Job? = null
    private var artworkJob: Job? = null
    private var serverCapabilitiesJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var playSessionId: String = ""
    private val pendingLibraryPlayback = MutableStateFlow<PendingLibraryPlayback?>(null)
    private val loadedPlayback = MutableStateFlow<LoadedPlayback?>(null)
    private val currentLoadedTrackId: String? get() = loadedPlayback.value?.trackId
    private val playbackStateLock = Any()
    private var awaitingPlaybackReconnect = true
    private var scrobbledSessionId: String? = null
    private var endedHandled: Boolean = false
    private val streamAcceptRangesCache = mutableMapOf<String, Boolean>()
    private data class LyricsCacheKey(
        val trackId: String,
        val artist: String,
        val displayArtist: String?,
        val title: String,
        val album: String,
        val durationSeconds: Int,
        val performers: List<String>,
    )
    private val lyricsCache = mutableMapOf<LyricsCacheKey, RichLyrics?>()
    private val sourceLyricsCache = mutableMapOf<Pair<LyricsCacheKey, LyricsSourceKind>, RichLyrics?>()
    private val artworkSeedLock = Any()
    private val artworkSeedCache = mutableMapOf<String, Int?>()
    private var previousLoadedAlbumId: String? = null
    private var lastTrackSameAlbumTransition: Boolean = false
    private var lastPlaybackStatus: PlaybackStatus = PlaybackStatus.Idle
    private var restoredPlaybackPending: Boolean = false
    private var indexSyncToken: Long = 0L
    private var indexSyncAuto: Boolean = false
    private var searchToken: Long = 0L
    private val indexStatsMutex = Mutex()

    init {
        if (!asyncStartupHydration) {
            scrobbleQueue?.let { queue ->
                val pendingCount = queue.pending.size
                if (pendingCount > 0) {
                    _state.update { it.copy(scrobblePendingCount = pendingCount) }
                }
            }
        }
        KaoriMediaSessionActions.register(
            owner = this,
            onSkipNext = { nextTrack() },
            onSkipPrevious = { previousTrack() },
        )
        contributorIndex?.updateCoverUrlProvider { id, size -> activeClient?.coverArtUrl(id, size) }
        playbackSessionStore?.updateCoverUrlProvider { id, size -> activeClient?.coverArtUrl(id, size) }
        val repository = settingsRepository
        val persisted = preloadedSettings ?: repository?.load()
        if (persisted != null) {
            val activeId = persisted.activeServerId
                ?.takeIf { id -> persisted.servers.any { it.id == id } }
                ?: persisted.servers.firstOrNull()?.id
            if (asyncStartupHydration) {
                val initialPrefs = persisted.toPlaybackPreferences()
                _state.update {
                    it.copy(
                        appearance = persisted.appearance.toAppearance(),
                        servers = persisted.servers,
                        activeServerId = activeId,
                        playbackPreferences = initialPrefs,
                        libraryGridView = persisted.libraryGridView,
                    )
                }
                if (activeId != null) {
                    bindActiveClient(activeId, refresh = true)
                } else if (scrobbleQueue != null) {
                    scope.launch(Dispatchers.IO) {
                        awaitInitialFrame()
                        scrobbleQueue.reload()
                        refreshScrobblePendingCount()
                    }
                }
                scope.launch(Dispatchers.IO) {
                    awaitInitialFrame()
                    val savedLimit = persisted.audioCacheLimitBytes
                    val resolvedLimit = if (savedLimit > 0L) {
                        savedLimit
                    } else {
                        val computed = defaultAudioCacheLimitBytes(getAvailableStorageBytes())
                        var updatedFromUnset = false
                        _state.update { state ->
                            if (state.playbackPreferences.audioCacheLimitBytes <= 0L) {
                                updatedFromUnset = true
                                state.copy(
                                    playbackPreferences = state.playbackPreferences.copy(
                                        audioCacheLimitBytes = computed,
                                    ),
                                )
                            } else {
                                updatedFromUnset = false
                                state
                            }
                        }
                        if (updatedFromUnset && repository != null) {
                            runCatching { persistSettings() }
                        }
                        computed
                    }
                    val effectiveLimit = _state.value.playbackPreferences.audioCacheLimitBytes
                        .takeIf { it > 0L } ?: resolvedLimit
                    if (effectiveLimit > 0L) {
                        audioCacheManager?.setLimitBytes(effectiveLimit)
                    }
                }
            } else {
                val resolvedCacheLimit = if (persisted.audioCacheLimitBytes > 0L) {
                    persisted.audioCacheLimitBytes
                } else {
                    defaultAudioCacheLimitBytes(getAvailableStorageBytes())
                }
                val resolvedPrefs = persisted.toPlaybackPreferences().copy(
                    audioCacheLimitBytes = resolvedCacheLimit,
                )
                if (persisted.audioCacheLimitBytes <= 0L && repository != null) {
                    runCatching { repository.save(resolvedPrefs.applyTo(persisted)) }
                }
                _state.update {
                    it.copy(
                        appearance = persisted.appearance.toAppearance(),
                        servers = persisted.servers,
                        activeServerId = activeId,
                        playbackPreferences = resolvedPrefs,
                        libraryGridView = persisted.libraryGridView,
                    )
                }
                if (activeId != null) {
                    bindActiveClient(activeId, refresh = true)
                }
            }
        } else {
            val activeId = _state.value.activeServerId
            if (activeId != null && _state.value.servers.any { it.id == activeId }) {
                bindActiveClient(activeId, refresh = false)
            }
        }
        if (!asyncStartupHydration) {
            restorePlaybackSessionOnReconnect(audioEngine.state.value)
        }
        engineJob = scope.launch {
            audioEngine.state.collect { snapshot ->
                onPlaybackSnapshot(snapshot)
            }
        }
        val reconnectProvider = audioEngine as? ReconnectedMediaProvider
        if (reconnectProvider != null) {
            reconnectJob = scope.launch(Dispatchers.IO) {
                reconnectProvider.reconnectedMedia.collect { media ->
                    if (media != null && currentLoadedTrackId == null) {
                        restorePlaybackSessionOnReconnect(audioEngine.state.value)
                    }
                }
            }
        }
        if (!asyncStartupHydration) {
            val initialCacheLimit = _state.value.playbackPreferences.audioCacheLimitBytes
            if (initialCacheLimit > 0L) {
                audioCacheManager?.setLimitBytes(initialCacheLimit)
            }
        }
        val startupDb = database
        if (startupDb != null) {
            if (asyncStartupHydration) {
                if (_state.value.activeServerId == null) {
                    scope.launch(Dispatchers.IO) {
                        awaitInitialFrame()
                        val savedSort = loadLibrarySortFromDb(startupDb)
                        if (savedSort != null) {
                            _state.update { it.copy(librarySort = savedSort) }
                        }
                    }
                }
            } else {
                val savedSort = loadLibrarySortFromDb(startupDb)
                if (savedSort != null) {
                    _state.update { it.copy(librarySort = savedSort) }
                }
            }
        }
        val startupState = _state.value
        if (startupState.hasActiveServer && activeClient != null) {
            autoSyncLibraryIndexIfEnabled()
        }
    }

    fun selectTab(tab: KaoriTab) {
        _state.update { state ->
            state.copy(
                selectedTab = tab,
                settingsSection = if (tab == KaoriTab.Settings) state.settingsSection else null,
            )
        }
        if (tab == KaoriTab.Library) {
            ensureLibrarySectionLoaded(_state.value.librarySection)
        }
    }

    fun close() {
        KaoriMediaSessionActions.clear(this)
        if (_state.value.currentTrack != null) {
            persistPlaybackSession()
        }
        cancelDataJobs()
        probeJob?.cancel()
        probeJob = null
        lyricsJob?.cancel()
        lyricsJob = null
        artworkJob?.cancel()
        artworkJob = null
        serverCapabilitiesJob?.cancel()
        serverCapabilitiesJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        engineJob?.cancel()
        engineJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        scope.cancel()
        ownedArtworkHttpClient?.close()
        ownedArtworkHttpClient = null
        audioEngine.release()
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

    fun setGlassBottomBarWidthFraction(fraction: Float) {
        _state.update {
            it.copy(
                appearance = it.appearance.copy(
                    glassBottomBarWidthFraction = resolvedGlassBottomBarWidthFraction(fraction),
                ),
            )
        }
        persistSettings()
    }

    fun openSettingsSection(section: SettingsSection) {
        _state.update { it.copy(settingsSection = section) }
    }

    fun closeSettingsSection() {
        _state.update { it.copy(settingsSection = null) }
    }

    fun setSearchQuery(query: String) {
        val token = ++searchToken
        searchJob?.cancel()
        searchJob = null
        _state.update { it.copy(searchQuery = query) }
        val client = activeClient
        val trimmed = query.trim()
        if (client == null) {
            _state.update { state ->
                if (state.searchQuery != query) return@update state
                val demo = demoTracksForQuery(query)
                state.copy(
                    searchResult = SearchResult(tracks = demo),
                    creditSearchMatches = emptyList(),
                    searchAlbumMatches = emptyList(),
                    searchArtistMatches = emptyList(),
                    searchPlaylistMatches = emptyList(),
                    searchSuggestions = buildSearchSuggestions(
                        query = trimmed,
                        history = state.searchHistory,
                        artists = state.libraryArtists,
                        albums = state.libraryAlbums,
                        tracks = demo,
                    ),
                    searchLoading = false,
                    searchError = null,
                    searchErrorIsCredential = false,
                )
            }
            return
        }
        if (trimmed.isEmpty()) {
            _state.update { state ->
                if (state.searchQuery != query) return@update state
                state.copy(
                    searchResult = SearchResult(),
                    creditSearchMatches = emptyList(),
                    searchAlbumMatches = emptyList(),
                    searchArtistMatches = emptyList(),
                    searchPlaylistMatches = emptyList(),
                    searchSuggestions = emptyList(),
                    searchLoading = false,
                    searchError = null,
                    searchErrorIsCredential = false,
                )
            }
            return
        }
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
        _state.update { state ->
            if (state.searchQuery != query) return@update state
            state.copy(
                searchResult = SearchResult(),
                creditSearchMatches = emptyList(),
                searchAlbumMatches = emptyList(),
                searchArtistMatches = emptyList(),
                searchPlaylistMatches = emptyList(),
                searchSuggestions = emptyList(),
                searchLoading = true,
                searchError = null,
                searchErrorIsCredential = false,
            )
        }
        searchJob = scope.launch {
            try {
                val local = try {
                    loadLocalTrackMatches(serverId, trimmed, client)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                if (!isCurrentSearch(token, query, client, serverId)) return@launch
                val (trackMatches, creditMatches) = local.partition { match ->
                    match.matchedRoles.isEmpty() ||
                        match.track.title.contains(trimmed, ignoreCase = true) ||
                        match.track.outerArtist.contains(trimmed, ignoreCase = true)
                }
                val localTracks = trackMatches.map { it.track }
                _state.update { state ->
                    if (!isCurrentSearch(state, token, query, client, serverId)) return@update state
                    state.copy(
                        searchResult = SearchResult(tracks = localTracks),
                        creditSearchMatches = creditMatches,
                        searchLoading = true,
                        searchError = null,
                        searchErrorIsCredential = false,
                    ).withLocalSearchCatalogMatches()
                }
                delay(SEARCH_REMOTE_DEBOUNCE_MILLIS)
                if (!isCurrentSearch(token, query, client, serverId)) return@launch
                val result = client.search3(trimmed)
                if (!isCurrentSearch(token, query, client, serverId)) return@launch
                val remoteTracksById = result.tracks.associateBy { it.id }
                val mergedTracks = (localTracks.map { remoteTracksById[it.id] ?: it } + result.tracks)
                    .distinctBy { it.id }
                val remoteAlbumIds = result.albums.mapTo(HashSet()) { it.id }
                val remoteArtistIds = result.artists.mapTo(HashSet()) { it.id }
                _state.update { state ->
                    if (!isCurrentSearch(state, token, query, client, serverId)) return@update state
                    val unmatchedCredits = state.creditSearchMatches.filterNot { match ->
                        match.track.id in remoteTracksById
                    }
                    val albumMatches = state.searchAlbumMatches.filterNot { it.id in remoteAlbumIds }
                    val artistMatches = state.searchArtistMatches.filterNot { it.id in remoteArtistIds }
                    state.copy(
                        searchResult = result.copy(tracks = mergedTracks),
                        creditSearchMatches = unmatchedCredits,
                        searchAlbumMatches = albumMatches,
                        searchArtistMatches = artistMatches,
                        searchLoading = false,
                        searchError = null,
                        searchErrorIsCredential = false,
                    ).withSearchSuggestions(trimmed)
                }
                indexTracks(serverId, result.tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    if (!isCurrentSearch(state, token, query, client, serverId)) return@update state
                    state.copy(
                        searchLoading = false,
                        searchError = e.userMessage(),
                        searchErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun recordSearch(
        query: String,
        itemType: String = SearchHistoryEntry.TYPE_QUERY,
        itemId: String = "",
        subtitle: String = "",
        coverArtId: String? = null,
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val entry = SearchHistoryEntry(
            query = trimmed,
            itemType = itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY },
            itemId = itemId.trim(),
            subtitle = subtitle.trim(),
            coverArtId = coverArtId?.takeIf { it.isNotBlank() },
            timestampMillis = currentEpochMillis(),
        )
        val db = database
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
        if (db != null && serverId != null) {
            if (asyncStartupHydration) {
                _state.update { state ->
                    state.copy(searchHistory = state.searchHistory.withPrepended(entry))
                }
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { db.recordSearchHistory(serverId, entry) }
                    }
                    if (_state.value.activeServerId != serverId) return@launch
                    val updated = withContext(Dispatchers.IO) {
                        runCatching { db.getSearchHistory(serverId) }.getOrNull()
                    } ?: return@launch
                    _state.update { it.copy(searchHistory = updated) }
                }
            } else {
                runCatching { db.recordSearchHistory(serverId, entry) }
                val updated = runCatching { db.getSearchHistory(serverId) }.getOrDefault(emptyList())
                _state.update { it.copy(searchHistory = updated) }
            }
        } else {
            _state.update { state ->
                state.copy(searchHistory = state.searchHistory.withPrepended(entry))
            }
        }
    }

    fun deleteSearchHistory(entry: SearchHistoryEntry) {
        val targetType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY }
        val targetQuery = entry.query.trim()
        val targetItemId = entry.itemId.trim()
        val db = database
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
        if (db != null && serverId != null) {
            if (asyncStartupHydration) {
                _state.update { state ->
                    state.copy(
                        searchHistory = state.searchHistory.filterNot {
                            it.query == targetQuery && it.itemType == targetType && it.itemId == targetItemId
                        },
                    )
                }
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { db.deleteSearchHistory(serverId, entry) }
                    }
                    if (_state.value.activeServerId != serverId) return@launch
                    val updated = withContext(Dispatchers.IO) {
                        runCatching { db.getSearchHistory(serverId) }.getOrNull()
                    } ?: return@launch
                    _state.update { it.copy(searchHistory = updated) }
                }
            } else {
                runCatching { db.deleteSearchHistory(serverId, entry) }
                val updated = runCatching { db.getSearchHistory(serverId) }.getOrDefault(emptyList())
                _state.update { it.copy(searchHistory = updated) }
            }
        } else {
            _state.update { state ->
                state.copy(
                    searchHistory = state.searchHistory.filterNot {
                        it.query == targetQuery && it.itemType == targetType && it.itemId == targetItemId
                    },
                )
            }
        }
    }

    fun clearSearchHistory() {
        val db = database
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
        _state.update { it.copy(searchHistory = emptyList()) }
        if (db != null && serverId != null) {
            if (asyncStartupHydration) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { db.clearSearchHistory(serverId) }
                    }
                }
            } else {
                runCatching { db.clearSearchHistory(serverId) }
            }
        }
    }

    fun setLibraryFilter(filter: String) {
        _state.update { it.copy(libraryFilter = filter) }
    }

    fun setLibrarySort(sort: LibrarySort) {
        _state.update { it.copy(librarySort = sort) }
        val db = database ?: return
        if (asyncStartupHydration) {
            scope.launch {
                runCatching { db.setMeta(META_LIBRARY_SORT, sort.name) }
            }
        } else {
            runCatching { db.setMeta(META_LIBRARY_SORT, sort.name) }
        }
    }

    fun setLibraryGridView(enabled: Boolean) {
        _state.update { it.copy(libraryGridView = enabled) }
        persistSettings()
    }

    fun openStarred() {
        _state.update { it.copy(starredOpen = true) }
        refreshStarred()
    }

    fun closeStarred() {
        starredJob?.cancel()
        starredJob = null
        _state.update { it.copy(starredOpen = false, starredLoading = false) }
    }

    fun openCached() {
        _state.update { it.copy(cachedOpen = true) }
        refreshCachedTracks()
    }

    fun closeCached() {
        _state.update { it.copy(cachedOpen = false) }
    }

    fun refreshStarred() {
        starredJob?.cancel()
        val client = activeClient
        if (client == null) {
            starredJob = null
            _state.update { it.copy(starredTracks = emptyList(), starredLoading = false) }
            return
        }
        _state.update { it.copy(starredLoading = true) }
        starredJob = scope.launch {
            try {
                val starred = client.getStarred2()
                if (activeClient !== client) return@launch
                indexTracks(_state.value.activeServerId, starred.tracks)
                _state.update {
                    it.copy(
                        starredTracks = starred.tracks,
                        starredLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (activeClient === client) {
                    _state.update { it.copy(starredLoading = false) }
                }
            }
        }
    }

    fun refreshCachedTracks() {
        cachedTracksJob?.cancel()
        val manager = audioCacheManager
        val server = _state.value.activeServer
        val serverId = server?.id?.takeIf { it.isNotBlank() }
        if (manager == null || server == null || serverId == null) {
            cachedTracksJob = null
            _state.update { it.copy(cachedTracks = emptyList()) }
            return
        }
        val snapshot = _state.value
        val client = activeClient
        val db = database
        val legacyIndex = contributorIndex
        val prefs = snapshot.playbackPreferences
        val cacheServerIds = buildList {
            add(serverId)
            streamCacheServerId(server.normalizedBaseUrl)?.let(::add)
        }.distinct()
        val transcodeFormat = prefs.effectiveTranscodeFormat?.lowercase()
        val transcodeBitRate = prefs.effectiveTranscodeMaxBitRate

        cachedTracksJob = scope.launch(Dispatchers.IO) {
            val keys = runCatching { manager.cachedKeys() }.getOrDefault(emptySet())
            if (activeClient !== client || _state.value.activeServerId != serverId) return@launch
            if (keys.isEmpty()) {
                _state.update { it.copy(cachedTracks = emptyList()) }
                return@launch
            }
            val candidates = LinkedHashMap<String, Track>()
            fun addCandidate(track: Track) {
                if (track.id.isBlank() || isDemoTrack(track)) return
                candidates.putIfAbsent(track.id, track)
            }
            if (db != null) {
                runCatching { db.listTracks(serverId) }
                    .getOrDefault(emptyList())
                    .forEach { record ->
                        decodeSanitizedTrackJson(record.json) { id, size ->
                            client?.coverArtUrl(id, size)
                        }?.let(::addCandidate)
                    }
            } else {
                runCatching { legacyIndex?.exportSnapshot(serverId)?.tracks.orEmpty() }
                    .getOrDefault(emptyList())
                    .forEach(::addCandidate)
            }
            snapshot.libraryAlbums.forEach { album -> album.tracks.forEach(::addCandidate) }
            snapshot.libraryPlaylists.forEach { playlist -> playlist.tracks.forEach(::addCandidate) }
            snapshot.albumDetail?.tracks?.forEach(::addCandidate)
            snapshot.playlistDetail?.tracks?.forEach(::addCandidate)
            snapshot.starredTracks.forEach(::addCandidate)
            snapshot.recentPlayedTracks.forEach(::addCandidate)
            snapshot.queue.forEach(::addCandidate)

            val matched = candidates.values.filter { track ->
                cacheServerIds.any { keyServerId ->
                    audioCacheKey(keyServerId, track.id, null, null) in keys ||
                        (
                            (transcodeFormat != null || transcodeBitRate != null) &&
                                audioCacheKey(keyServerId, track.id, transcodeFormat, transcodeBitRate) in keys
                        )
                }
            }
            if (activeClient !== client || _state.value.activeServerId != serverId) return@launch
            _state.update { it.copy(cachedTracks = matched) }
        }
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
                val serverId = _state.value.activeServerId
                if (serverId != null && activeClient === client) {
                    launchScrobbleFlush(client, serverId)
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
        val route = DetailRoute.Album(albumId)
        showAlbumDetail(albumId) { stack ->
            if (stack.lastOrNull() == route) stack else stack + route
        }
    }

    private fun showAlbumDetail(
        albumId: String,
        stackTransform: (List<DetailRoute>) -> List<DetailRoute>,
    ) {
        albumJob?.cancel()
        albumJob = null
        val cached = findAlbum(albumId)
        _state.update {
            it.copy(
                detailBackStack = stackTransform(it.detailBackStack),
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
                    albumDetailError = "未连接服务器",
                    albumDetailErrorIsCredential = false,
                )
            }
            return
        }
        albumJob = scope.launch {
            try {
                val album = client.getAlbum(albumId)
                if (activeClient !== client || _state.value.albumDetailId != albumId) return@launch
                indexTracks(_state.value.activeServerId, album.tracks, albumId = album.id)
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
        val current = _state.value
        val top = current.detailBackStack.lastOrNull()
        if (top != null && top !is DetailRoute.Album) return
        albumJob?.cancel()
        albumJob = null
        if (top == null) {
            _state.update {
                it.copy(
                    albumDetailId = null,
                    albumDetail = null,
                    albumDetailLoading = false,
                    albumDetailError = null,
                    albumDetailErrorIsCredential = false,
                )
            }
            return
        }
        val remaining = current.detailBackStack.dropLast(1)
        val previous = remaining.lastOrNull { it is DetailRoute.Album } as? DetailRoute.Album
        if (previous != null) {
            showAlbumDetail(previous.albumId) { remaining }
        } else {
            _state.update {
                it.copy(
                    detailBackStack = remaining,
                    albumDetailId = null,
                    albumDetail = null,
                    albumDetailLoading = false,
                    albumDetailError = null,
                    albumDetailErrorIsCredential = false,
                )
            }
        }
    }

    fun openArtist(name: String, id: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val resolvedId = id?.trim()?.takeIf { it.isNotBlank() }
        val route = DetailRoute.Artist(trimmed, resolvedId)
        showArtistDetail(
            trimmed = trimmed,
            resolvedId = resolvedId,
            clearOverlays = true,
        ) { stack ->
            if (stack.lastOrNull() == route) stack else stack + route
        }
    }

    private fun showArtistDetail(
        trimmed: String,
        resolvedId: String?,
        clearOverlays: Boolean,
        stackTransform: (List<DetailRoute>) -> List<DetailRoute>,
    ) {
        artistJob?.cancel()
        artistJob = null
        val snapshot = _state.value
        val serverId = snapshot.activeServerId?.takeIf { it.isNotBlank() }
        val localArtist = snapshot.libraryArtists.firstOrNull { artist ->
            (resolvedId != null && artist.id == resolvedId) ||
                artist.name.trim().equals(trimmed, ignoreCase = true)
        }
        val localAlbums = snapshot.libraryAlbums.filter { album ->
            albumMatchesArtist(album, trimmed, resolvedId)
        }
        val localWorks = loadArtistCreditWorks(serverId, trimmed)
        val localAlbumList = mergeArtistAlbums(localAlbums, localArtist?.albums.orEmpty())
        val localDetail = when {
            localArtist != null -> localArtist.copy(
                albums = mergeArtistAlbums(localArtist.albums, localAlbums),
                albumCount = maxOf(localArtist.albumCount, localAlbumList.size),
            )
            localAlbums.isNotEmpty() -> Artist(
                id = resolvedId.orEmpty(),
                name = trimmed,
                albumCount = localAlbums.size,
                artworkUrl = localAlbums.firstNotNullOfOrNull { it.artworkUrl },
                albums = localAlbums,
            )
            else -> null
        }
        val client = activeClient
        _state.update { state ->
            val base = if (clearOverlays) {
                state.copy(
                    creditsTrack = null,
                    trackActionsTrack = null,
                    artistPickerTrack = null,
                    addToPlaylistTrack = null,
                    addToPlaylistSubmitting = false,
                    addToPlaylistError = null,
                    addToPlaylistErrorIsCredential = false,
                    nowPlayingOpen = false,
                    nowPlayingLyricsOpen = false,
                    queueOpen = false,
                )
            } else {
                state
            }
            base.copy(
                detailBackStack = stackTransform(state.detailBackStack),
                artistDetailName = trimmed,
                artistDetailId = resolvedId,
                artistDetail = localDetail,
                artistDetailLoading = resolvedId != null && client != null,
                artistDetailError = null,
                artistDetailErrorIsCredential = false,
                artistCreditWorks = localWorks,
            )
        }
        if (resolvedId == null || client == null) return
        artistJob = scope.launch {
            try {
                val remote = client.getArtist(resolvedId)
                if (
                    activeClient !== client ||
                    _state.value.artistDetailName != trimmed ||
                    _state.value.artistDetailId != resolvedId
                ) {
                    return@launch
                }
                val mergedAlbums = mergeArtistAlbums(remote.albums, localAlbumList)
                val merged = remote.copy(
                    name = remote.name.takeIf { it.isNotBlank() } ?: trimmed,
                    artworkUrl = remote.artworkUrl
                        ?: localArtist?.artworkUrl
                        ?: localAlbums.firstNotNullOfOrNull { it.artworkUrl },
                    albumCount = maxOf(remote.albumCount, mergedAlbums.size),
                    albums = mergedAlbums,
                )
                _state.update { state ->
                    if (
                        state.artistDetailName != trimmed ||
                        state.artistDetailId != resolvedId
                    ) {
                        return@update state
                    }
                    state.copy(
                        artistDetail = merged,
                        artistDetailLoading = false,
                        artistDetailError = null,
                        artistDetailErrorIsCredential = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (
                    activeClient !== client ||
                    _state.value.artistDetailName != trimmed ||
                    _state.value.artistDetailId != resolvedId
                ) {
                    return@launch
                }
                _state.update { state ->
                    state.copy(
                        artistDetailLoading = false,
                        artistDetailError = e.userMessage(),
                        artistDetailErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun closeArtist() {
        val current = _state.value
        val top = current.detailBackStack.lastOrNull()
        if (top != null && top !is DetailRoute.Artist) return
        artistJob?.cancel()
        artistJob = null
        if (top == null) {
            _state.update {
                it.copy(
                    artistDetailName = null,
                    artistDetailId = null,
                    artistDetail = null,
                    artistDetailLoading = false,
                    artistDetailError = null,
                    artistDetailErrorIsCredential = false,
                    artistCreditWorks = emptyList(),
                )
            }
            return
        }
        val remaining = current.detailBackStack.dropLast(1)
        val previous = remaining.lastOrNull { it is DetailRoute.Artist } as? DetailRoute.Artist
        if (previous != null) {
            showArtistDetail(
                trimmed = previous.name,
                resolvedId = previous.artistId,
                clearOverlays = false,
            ) { remaining }
        } else {
            _state.update {
                it.copy(
                    detailBackStack = remaining,
                    artistDetailName = null,
                    artistDetailId = null,
                    artistDetail = null,
                    artistDetailLoading = false,
                    artistDetailError = null,
                    artistDetailErrorIsCredential = false,
                    artistCreditWorks = emptyList(),
                )
            }
        }
    }

    fun openPlaylist(playlistId: String) {
        val route = DetailRoute.Playlist(playlistId)
        showPlaylistDetail(playlistId) { stack ->
            if (stack.lastOrNull() == route) stack else stack + route
        }
    }

    private fun showPlaylistDetail(
        playlistId: String,
        stackTransform: (List<DetailRoute>) -> List<DetailRoute>,
    ) {
        playlistJob?.cancel()
        playlistJob = null
        val cached = findPlaylist(playlistId)
        _state.update {
            it.copy(
                detailBackStack = stackTransform(it.detailBackStack),
                playlistDetailId = playlistId,
                playlistDetail = cached,
                playlistDetailLoading = true,
                playlistDetailError = null,
                playlistDetailErrorIsCredential = false,
            )
        }
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    playlistDetailLoading = false,
                    playlistDetailError = "未连接服务器",
                    playlistDetailErrorIsCredential = false,
                )
            }
            return
        }
        playlistJob = scope.launch {
            try {
                val fresh = client.getPlaylist(playlistId)
                if (activeClient !== client || _state.value.playlistDetailId != playlistId) return@launch
                val unchanged = cached != null &&
                    cached.tracks.isNotEmpty() &&
                    cached.changed == fresh.changed
                val resolved = if (unchanged) cached else fresh
                if (!unchanged) {
                    indexTracks(_state.value.activeServerId, fresh.tracks)
                }
                _state.update { state ->
                    state.copy(
                        playlistDetail = resolved,
                        playlistDetailLoading = false,
                        playlistDetailError = null,
                        playlistDetailErrorIsCredential = false,
                        libraryPlaylists = state.libraryPlaylists.map { existing ->
                            if (existing.id == playlistId && !unchanged) {
                                existing.copy(
                                    name = fresh.name,
                                    comment = fresh.comment,
                                    owner = fresh.owner,
                                    songCount = fresh.songCount,
                                    durationSeconds = fresh.durationSeconds,
                                    isPublic = fresh.isPublic,
                                    coverArtId = fresh.coverArtId,
                                    artworkUrl = fresh.artworkUrl,
                                    changed = fresh.changed,
                                    readonly = fresh.readonly,
                                )
                            } else {
                                existing
                            }
                        },
                    )
                }
                if (!unchanged) {
                    val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
                    if (serverId != null && activeClient === client) {
                        saveCatalogSection(client, LibrarySection.Playlists, _state.value.libraryPlaylists)
                    }
                }
                refreshIndexStatsSuspend()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client || _state.value.playlistDetailId != playlistId) return@launch
                _state.update {
                    it.copy(
                        playlistDetailLoading = false,
                        playlistDetailError = e.userMessage(),
                        playlistDetailErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun closePlaylist() {
        val current = _state.value
        val top = current.detailBackStack.lastOrNull()
        if (top != null && top !is DetailRoute.Playlist) return
        playlistJob?.cancel()
        playlistJob = null
        if (top == null) {
            _state.update {
                it.copy(
                    playlistDetailId = null,
                    playlistDetail = null,
                    playlistDetailLoading = false,
                    playlistDetailError = null,
                    playlistDetailErrorIsCredential = false,
                )
            }
            return
        }
        val remaining = current.detailBackStack.dropLast(1)
        val previous = remaining.lastOrNull { it is DetailRoute.Playlist } as? DetailRoute.Playlist
        if (previous != null) {
            showPlaylistDetail(previous.playlistId) { remaining }
        } else {
            _state.update {
                it.copy(
                    detailBackStack = remaining,
                    playlistDetailId = null,
                    playlistDetail = null,
                    playlistDetailLoading = false,
                    playlistDetailError = null,
                    playlistDetailErrorIsCredential = false,
                )
            }
        }
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(libraryError = "未连接服务器", libraryErrorIsCredential = false)
            }
            return
        }
        val tempId = "local-${Random.nextLong().toString().replace("-", "")}"
        val optimistic = Playlist(id = tempId, name = trimmed, readonly = false)
        _state.update { state ->
            state.copy(
                libraryPlaylists = state.libraryPlaylists + optimistic,
                libraryError = null,
                libraryErrorIsCredential = false,
            )
        }
        scope.launch {
            try {
                val created = client.createPlaylist(trimmed)
                if (activeClient !== client) return@launch
                _state.update { state ->
                    val next = if (created != null) {
                        state.libraryPlaylists.map { if (it.id == tempId) created else it }
                    } else {
                        state.libraryPlaylists.filterNot { it.id == tempId }
                    }
                    state.copy(libraryPlaylists = next)
                }
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update { state ->
                    state.copy(
                        libraryPlaylists = state.libraryPlaylists.filterNot { it.id == tempId },
                        libraryError = e.userMessage(),
                        libraryErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun renamePlaylist(playlist: Playlist, newName: String) {
        if (playlist.readonly) return
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == playlist.name) return
        val client = activeClient
        val detailContext = _state.value.playlistDetailId == playlist.id || _state.value.playlistDetail?.id == playlist.id
        if (client == null) {
            val message = "未连接服务器"
            _state.update { state ->
                if (detailContext) {
                    state.copy(playlistDetailError = message, playlistDetailErrorIsCredential = false)
                } else {
                    state.copy(libraryError = message, libraryErrorIsCredential = false)
                }
            }
            return
        }
        _state.update { state ->
            state.copy(
                libraryPlaylists = state.libraryPlaylists.map {
                    if (it.id == playlist.id) it.copy(name = trimmed) else it
                },
                playlistDetail = state.playlistDetail?.let {
                    if (it.id == playlist.id) it.copy(name = trimmed) else it
                },
                playlistDetailError = if (detailContext) null else state.playlistDetailError,
                playlistDetailErrorIsCredential = if (detailContext) false else state.playlistDetailErrorIsCredential,
                libraryError = if (!detailContext) null else state.libraryError,
                libraryErrorIsCredential = if (!detailContext) false else state.libraryErrorIsCredential,
            )
        }
        scope.launch {
            try {
                client.updatePlaylist(playlist.id, name = trimmed)
                if (activeClient !== client) return@launch
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                val message = e.userMessage()
                val credential = e.isCredentialError()
                _state.update { state ->
                    state.copy(
                        libraryPlaylists = state.libraryPlaylists.map {
                            if (it.id == playlist.id) it.copy(name = playlist.name) else it
                        },
                        playlistDetail = state.playlistDetail?.let {
                            if (it.id == playlist.id) it.copy(name = playlist.name) else it
                        },
                        playlistDetailError = if (detailContext) message else state.playlistDetailError,
                        playlistDetailErrorIsCredential = if (detailContext) credential else state.playlistDetailErrorIsCredential,
                        libraryError = if (!detailContext) message else state.libraryError,
                        libraryErrorIsCredential = if (!detailContext) credential else state.libraryErrorIsCredential,
                    )
                }
            }
        }
    }

    fun deletePlaylist(playlistId: String) {
        if (playlistId.isBlank()) return
        val before = _state.value
        val target = before.libraryPlaylists.firstOrNull { it.id == playlistId }
            ?: before.playlistDetail?.takeIf { it.id == playlistId }
        if (target?.readonly == true) return
        val client = activeClient
        val removedRoute = DetailRoute.Playlist(playlistId)
        val previousStack = before.detailBackStack
        val routeContext = previousStack.lastOrNull() == removedRoute
        val hadRoute = previousStack.any { it == removedRoute }
        val optimisticStack = previousStack.filterNot { it == removedRoute }
        val detailContext = routeContext ||
            before.playlistDetailId == playlistId ||
            before.playlistDetail?.id == playlistId
        if (client == null) {
            val message = "未连接服务器"
            _state.update { state ->
                if (detailContext) {
                    state.copy(playlistDetailError = message, playlistDetailErrorIsCredential = false)
                } else {
                    state.copy(libraryError = message, libraryErrorIsCredential = false)
                }
            }
            return
        }
        val previousList = before.libraryPlaylists
        val previousIndex = previousList.indexOfFirst { it.id == playlistId }
        val previousDetailId = before.playlistDetailId
        val previousDetail = before.playlistDetail
        val previousLoading = before.playlistDetailLoading
        if (detailContext) {
            playlistJob?.cancel()
            playlistJob = null
        }
        _state.update { state ->
            state.copy(
                detailBackStack = state.detailBackStack.filterNot { it == removedRoute },
                libraryPlaylists = state.libraryPlaylists.filterNot { it.id == playlistId },
                playlistDetailId = if (state.playlistDetailId == playlistId) null else state.playlistDetailId,
                playlistDetail = if (state.playlistDetail?.id == playlistId) null else state.playlistDetail,
                playlistDetailLoading = if (state.playlistDetailId == playlistId) false else state.playlistDetailLoading,
                playlistDetailError = if (state.playlistDetailId == playlistId) null else state.playlistDetailError,
                playlistDetailErrorIsCredential = if (state.playlistDetailId == playlistId) {
                    false
                } else {
                    state.playlistDetailErrorIsCredential
                },
                libraryError = null,
                libraryErrorIsCredential = false,
            )
        }
        if (routeContext) {
            val previousPlaylist = optimisticStack.lastOrNull { it is DetailRoute.Playlist } as? DetailRoute.Playlist
            if (previousPlaylist != null) {
                showPlaylistDetail(previousPlaylist.playlistId) { optimisticStack }
            }
        }
        scope.launch {
            try {
                client.deletePlaylist(playlistId)
                if (activeClient !== client) return@launch
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                val message = e.userMessage()
                val credential = e.isCredentialError()
                val restoreEntry = target ?: previousDetail
                val current = _state.value
                if (hadRoute && current.detailBackStack == optimisticStack) {
                    playlistJob?.cancel()
                    playlistJob = null
                }
                _state.update { state ->
                    val restoreRoute = hadRoute && state.detailBackStack == optimisticStack
                    val restoredList = if (
                        restoreEntry != null &&
                        previousIndex >= 0 &&
                        state.libraryPlaylists.none { it.id == playlistId }
                    ) {
                        val mutable = state.libraryPlaylists.toMutableList()
                        mutable.add(previousIndex.coerceAtMost(mutable.size), restoreEntry)
                        mutable.toList()
                    } else {
                        state.libraryPlaylists
                    }
                    state.copy(
                        detailBackStack = if (restoreRoute) previousStack else state.detailBackStack,
                        libraryPlaylists = restoredList,
                        playlistDetailId = if (detailContext && (state.playlistDetailId == null || restoreRoute)) {
                            previousDetailId
                        } else {
                            state.playlistDetailId
                        },
                        playlistDetail = if (detailContext && (state.playlistDetail == null || restoreRoute)) {
                            previousDetail
                        } else {
                            state.playlistDetail
                        },
                        playlistDetailLoading = if (detailContext && (state.playlistDetail == null || restoreRoute)) {
                            previousLoading
                        } else {
                            state.playlistDetailLoading
                        },
                        playlistDetailError = if (detailContext) message else state.playlistDetailError,
                        playlistDetailErrorIsCredential = if (detailContext) {
                            credential
                        } else {
                            state.playlistDetailErrorIsCredential
                        },
                        libraryError = if (!detailContext) message else state.libraryError,
                        libraryErrorIsCredential = if (!detailContext) {
                            credential
                        } else {
                            state.libraryErrorIsCredential
                        },
                    )
                }
            }
        }
    }

    fun removeTrackFromPlaylist(playlist: Playlist, index: Int) {
        if (playlist.readonly) return
        val detailBefore = _state.value.playlistDetail?.takeIf { it.id == playlist.id }
        val base = detailBefore ?: playlist
        if (index !in base.tracks.indices) return
        val removed = base.tracks[index]
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(playlistDetailError = "未连接服务器", playlistDetailErrorIsCredential = false)
            }
            return
        }
        val previousDetail = detailBefore
        val previousListEntry = _state.value.libraryPlaylists.firstOrNull { it.id == playlist.id }
        val updatedTracks = base.tracks.toMutableList().also { it.removeAt(index) }
        val updatedDetail = base.copy(
            tracks = updatedTracks,
            songCount = (base.songCount - 1).coerceAtLeast(0),
            durationSeconds = (base.durationSeconds - removed.durationSeconds).coerceAtLeast(0),
        )
        _state.update { state ->
            state.copy(
                playlistDetail = if (state.playlistDetail?.id == playlist.id) updatedDetail else state.playlistDetail,
                libraryPlaylists = state.libraryPlaylists.map {
                    if (it.id == playlist.id) {
                        it.copy(
                            songCount = updatedDetail.songCount,
                            durationSeconds = updatedDetail.durationSeconds,
                        )
                    } else {
                        it
                    }
                },
                playlistDetailError = null,
                playlistDetailErrorIsCredential = false,
            )
        }
        scope.launch {
            try {
                client.updatePlaylist(playlist.id, songIndexesToRemove = listOf(index))
                if (activeClient !== client) return@launch
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update { state ->
                    state.copy(
                        playlistDetail = if (previousDetail != null && state.playlistDetail?.id == playlist.id) {
                            previousDetail
                        } else {
                            state.playlistDetail
                        },
                        libraryPlaylists = state.libraryPlaylists.map { existing ->
                            if (existing.id == playlist.id && previousListEntry != null) {
                                previousListEntry
                            } else {
                                existing
                            }
                        },
                        playlistDetailError = e.userMessage(),
                        playlistDetailErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun syncLibraryIndex() {
        startLibraryIndexSync(auto = false)
    }

    private fun autoSyncLibraryIndexIfEnabled() {
        if (!_state.value.playbackPreferences.autoSyncLibraryOnStart) return
        startLibraryIndexSync(auto = true)
    }

    private fun startLibraryIndexSync(auto: Boolean, clearFirst: Boolean = false) {
        val client = activeClient ?: return
        val db = database
        val index = contributorIndex
        if (db == null && index == null) return
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        if (indexSyncJob?.isActive == true) {
            if (!auto) indexSyncAuto = false
            return
        }
        val token = ++indexSyncToken
        indexSyncAuto = auto
        _state.update { it.copy(indexSyncing = true, indexSyncProgress = null) }
        indexSyncJob = scope.launch {
            val dbBufferLock = Any()
            val pendingTrackRecords = ArrayList<IndexedTrackRecord>()
            val pendingAlbumIds = ArrayList<String>()
            val flushMutex = Mutex()
            val stateLock = Any()
            var processed = 0
            var buffered = 0
            var lastProgressAt = currentEpochMillis()

            suspend fun flushDbBuffer() {
                if (db == null) return
                flushMutex.withLock {
                    val (tracksToWrite, albumsToMark) = synchronizedBlock(dbBufferLock) {
                        val tracks = pendingTrackRecords.toList()
                        val albums = pendingAlbumIds.toList()
                        pendingTrackRecords.clear()
                        pendingAlbumIds.clear()
                        tracks to albums
                    }
                    if (tracksToWrite.isEmpty() && albumsToMark.isEmpty()) return@withLock
                    val tracksWritten = if (tracksToWrite.isEmpty()) {
                        true
                    } else {
                        withContext(Dispatchers.IO) {
                            runCatching { db.upsertTracks(serverId, tracksToWrite) }.isSuccess
                        }
                    }
                    if (tracksWritten && albumsToMark.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            runCatching { db.markAlbumsIndexed(serverId, albumsToMark) }
                        }
                    }
                }
            }

            suspend fun flushIndex() {
                if (db != null) {
                    flushDbBuffer()
                } else {
                    withContext(Dispatchers.IO) {
                        runCatching { index?.flush() }
                    }
                }
            }

            try {
                if (auto) awaitInitialFrame()
                if (activeClient !== client) return@launch
                if (clearFirst) {
                    if (db != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { db.clearIndexedAlbums(serverId) }
                        }
                    } else {
                        runCatching { index?.clearIndexedAlbumIds(serverId) }
                    }
                }
                refreshIndexStatsSuspend()
                val albums = client.getAllAlbums()
                if (activeClient !== client) return@launch
                val indexedIds = withContext(Dispatchers.IO) {
                    runCatching {
                        if (db != null) {
                            db.indexStats(serverId).indexedAlbumIds
                        } else {
                            index?.stats(serverId)?.indexedAlbumIds.orEmpty()
                        }
                    }.getOrDefault(emptySet())
                }
                val pending = albums.filter { it.id !in indexedIds }
                if (pending.isEmpty()) {
                    refreshIndexStatsSuspend()
                    return@launch
                }
                _state.update { it.copy(indexSyncProgress = "0 / ${pending.size}") }
                lastProgressAt = currentEpochMillis()
                val queueLock = Any()
                var nextAlbumIndex = 0
                fun nextAlbum(): Album? = synchronizedBlock(queueLock) {
                    if (nextAlbumIndex < pending.size) pending[nextAlbumIndex++] else null
                }
                coroutineScope {
                    val workerCount = minOf(INDEX_SYNC_CONCURRENCY, pending.size)
                    repeat(workerCount) {
                        launch {
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val album = nextAlbum() ?: break
                                if (activeClient !== client) throw CancellationException("client changed")
                                val detail = try {
                                    client.getAlbum(album.id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (e.isCredentialError()) throw e
                                    null
                                }
                                currentCoroutineContext().ensureActive()
                                if (activeClient !== client) return@launch
                                var flushNow = false
                                var progressToEmit: Int? = null
                                if (detail != null) {
                                    if (db != null) {
                                        val now = currentEpochMillis()
                                        val records = detail.tracks.map { track ->
                                            track.toIndexedTrackRecord(indexedAtMillis = now)
                                        }
                                        synchronizedBlock(dbBufferLock) {
                                            pendingTrackRecords += records
                                            pendingAlbumIds += album.id
                                        }
                                    } else if (index != null) {
                                        val indexed = runCatching {
                                            index.upsertTracks(serverId, detail.tracks, persist = false)
                                        }.isSuccess
                                        if (indexed) {
                                            runCatching {
                                                index.markAlbumIndexed(serverId, album.id, persist = false)
                                            }
                                        }
                                    }
                                }
                                synchronizedBlock(stateLock) {
                                    processed++
                                    if (detail != null && db != null) {
                                        buffered++
                                        if (buffered >= INDEX_SYNC_FLUSH_BATCH) {
                                            buffered = 0
                                            flushNow = true
                                        }
                                    }
                                    val now = currentEpochMillis()
                                    if (processed == pending.size ||
                                        now - lastProgressAt >= INDEX_SYNC_PROGRESS_INTERVAL_MILLIS
                                    ) {
                                        lastProgressAt = now
                                        progressToEmit = processed
                                    }
                                }
                                if (flushNow) {
                                    if (db != null) flushDbBuffer() else flushIndex()
                                }
                                val completed = progressToEmit
                                if (
                                    completed != null &&
                                    indexSyncToken == token &&
                                    activeClient === client
                                ) {
                                    _state.update { state ->
                                        state.copy(indexSyncProgress = "$completed / ${pending.size}")
                                    }
                                }
                            }
                        }
                    }
                }
                flushIndex()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                withContext(NonCancellable) {
                    if (indexSyncToken == token) {
                        runCatching { flushIndex() }
                        if (indexSyncToken == token) {
                            if (activeClient === client) {
                                refreshIndexStatsSuspend()
                            }
                            if (indexSyncToken == token) {
                                indexSyncJob = null
                                indexSyncAuto = false
                                if (activeClient === client) {
                                    _state.update { it.copy(indexSyncing = false, indexSyncProgress = null) }
                                    refreshCachedTracks()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun cancelIndexSync() {
        cancelIndexSyncInternal(refreshStats = true)
    }

    private fun cancelIndexSyncInternal(refreshStats: Boolean) {
        indexSyncToken++
        indexSyncAuto = false
        indexSyncJob?.cancel()
        indexSyncJob = null
        _state.update { it.copy(indexSyncing = false, indexSyncProgress = null) }
        if (refreshStats) {
            scope.launch { refreshIndexStatsSuspend() }
        }
    }

    fun rebuildLibraryIndex() {
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        val db = database
        val index = contributorIndex
        if (db == null && index == null) return
        cancelIndexSyncInternal(refreshStats = false)
        startLibraryIndexSync(auto = false, clearFirst = true)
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
        if (activate) cancelPlaybackReconnect()
        _state.update {
            it.copy(
                servers = updated,
                activeServerId = if (activate) normalized.id else it.activeServerId,
            )
        }
        persistSettings()
        if (activate) {
            bindActiveClient(normalized.id, refresh = true)
            autoSyncLibraryIndexIfEnabled()
        }
        return true
    }

    fun selectServer(id: String): Boolean {
        if (_state.value.servers.none { it.id == id }) return false
        cancelPlaybackReconnect()
        _state.update { it.copy(activeServerId = id) }
        persistSettings()
        bindActiveClient(id, refresh = true)
        autoSyncLibraryIndexIfEnabled()
        return true
    }

    fun deleteServer(id: String) {
        val current = _state.value
        if (current.servers.none { it.id == id }) return
        val remaining = current.servers.filterNot { it.id == id }
        val wasActive = current.activeServerId == id
        val nextActive = if (wasActive) remaining.firstOrNull()?.id else current.activeServerId
        if (wasActive) cancelPlaybackReconnect()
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
                autoSyncLibraryIndexIfEnabled()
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
                val success = result as? ConnectionTestResult.Success
                val detectedCapabilities = success
                    ?.takeIf { candidate.id.isNotBlank() && candidate.id == state.activeServerId }
                    ?.info
                state.copy(
                    connectionTest = when (result) {
                        is ConnectionTestResult.Success -> ConnectionTestState.Success(result.info)
                        is ConnectionTestResult.Failure -> ConnectionTestState.Failure(result.message, result.code)
                    },
                    serverCapabilities = detectedCapabilities ?: state.serverCapabilities,
                )
            }
        }
    }

    fun clearConnectionTest() {
        testConnectionJob?.cancel()
        testConnectionJob = null
        _state.update { it.copy(connectionTest = ConnectionTestState.Idle) }
    }

    fun openNowPlaying() {
        if (_state.value.currentTrack == null) return
        _state.update { it.copy(nowPlayingOpen = true) }
    }

    fun closeNowPlaying() {
        _state.update {
            it.copy(
                nowPlayingOpen = false,
                nowPlayingLyricsOpen = false,
                trackActionsTrack = null,
                artistPickerTrack = null,
                addToPlaylistTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
            )
        }
    }

    fun setNowPlayingLyricsOpen(open: Boolean) {
        _state.update { it.copy(nowPlayingLyricsOpen = open) }
    }

    fun toggleNowPlayingLyrics() {
        _state.update { it.copy(nowPlayingLyricsOpen = !it.nowPlayingLyricsOpen) }
    }

    fun openCredits(track: Track) {
        _state.update { it.copy(creditsTrack = track, trackActionsTrack = null) }
    }

    fun closeCredits() {
        _state.update { it.copy(creditsTrack = null) }
    }

    fun openTrackActions(track: Track) {
        _state.update { it.copy(trackActionsTrack = track) }
    }

    fun closeTrackActions() {
        _state.update { it.copy(trackActionsTrack = null) }
    }

    fun openArtistPicker(track: Track) {
        _state.update { it.copy(artistPickerTrack = track, trackActionsTrack = null) }
    }

    fun closeArtistPicker() {
        _state.update { it.copy(artistPickerTrack = null) }
    }

    fun openAddToPlaylist(track: Track) {
        _state.update {
            it.copy(
                addToPlaylistTrack = track,
                trackActionsTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
            )
        }
        ensureLibrarySectionLoaded(LibrarySection.Playlists)
    }

    fun closeAddToPlaylist() {
        _state.update {
            it.copy(
                addToPlaylistTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
            )
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        if (playlistId.isBlank() || track.id.isBlank()) return
        val before = _state.value
        val target = before.libraryPlaylists.firstOrNull { it.id == playlistId }
            ?: before.playlistDetail?.takeIf { it.id == playlistId }
        if (target?.readonly == true) {
            _state.update {
                it.copy(
                    addToPlaylistError = "只读歌单无法修改",
                    addToPlaylistErrorIsCredential = false,
                )
            }
            return
        }
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    addToPlaylistError = "未连接服务器",
                    addToPlaylistErrorIsCredential = false,
                )
            }
            return
        }
        _state.update {
            it.copy(
                addToPlaylistSubmitting = true,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
            )
        }
        scope.launch {
            try {
                client.updatePlaylist(playlistId, songIdsToAdd = listOf(track.id))
                if (activeClient !== client) return@launch
                val addedDuration = track.durationSeconds.coerceAtLeast(0)
                _state.update { state ->
                    val updatedDetail = state.playlistDetail?.let { detail ->
                        if (detail.id == playlistId) {
                            detail.copy(
                                tracks = detail.tracks + track,
                                songCount = detail.songCount + 1,
                                durationSeconds = detail.durationSeconds + addedDuration,
                            )
                        } else {
                            detail
                        }
                    }
                    val updatedPlaylists = state.libraryPlaylists.map { existing ->
                        if (existing.id == playlistId) {
                            existing.copy(
                                songCount = existing.songCount + 1,
                                durationSeconds = existing.durationSeconds + addedDuration,
                            )
                        } else {
                            existing
                        }
                    }
                    val clearSheet = state.addToPlaylistTrack?.id == track.id
                    state.copy(
                        playlistDetail = updatedDetail,
                        libraryPlaylists = updatedPlaylists,
                        addToPlaylistTrack = if (clearSheet) null else state.addToPlaylistTrack,
                        addToPlaylistSubmitting = if (clearSheet) false else state.addToPlaylistSubmitting,
                        addToPlaylistError = if (clearSheet) null else state.addToPlaylistError,
                        addToPlaylistErrorIsCredential = if (clearSheet) false else state.addToPlaylistErrorIsCredential,
                    )
                }
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update {
                    it.copy(
                        addToPlaylistSubmitting = false,
                        addToPlaylistError = e.userMessage(),
                        addToPlaylistErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun createPlaylistAndAddTrack(name: String, track: Track) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _state.update {
                it.copy(
                    addToPlaylistError = "请输入歌单名称",
                    addToPlaylistErrorIsCredential = false,
                )
            }
            return
        }
        val client = activeClient
        if (client == null) {
            _state.update {
                it.copy(
                    addToPlaylistError = "未连接服务器",
                    addToPlaylistErrorIsCredential = false,
                )
            }
            return
        }
        _state.update {
            it.copy(
                addToPlaylistSubmitting = true,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
            )
        }
        scope.launch {
            try {
                val created = client.createPlaylist(trimmed, songIds = listOf(track.id))
                if (activeClient !== client) return@launch
                _state.update { state ->
                    val nextPlaylists = if (created != null && state.libraryPlaylists.none { it.id == created.id }) {
                        state.libraryPlaylists + created
                    } else {
                        state.libraryPlaylists
                    }
                    val clearSheet = state.addToPlaylistTrack?.id == track.id
                    state.copy(
                        libraryPlaylists = nextPlaylists,
                        addToPlaylistTrack = if (clearSheet) null else state.addToPlaylistTrack,
                        addToPlaylistSubmitting = if (clearSheet) false else state.addToPlaylistSubmitting,
                        addToPlaylistError = if (clearSheet) null else state.addToPlaylistError,
                        addToPlaylistErrorIsCredential = if (clearSheet) false else state.addToPlaylistErrorIsCredential,
                    )
                }
                refreshPlaylistsAfterMutation(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update {
                    it.copy(
                        addToPlaylistSubmitting = false,
                        addToPlaylistError = e.userMessage(),
                        addToPlaylistErrorIsCredential = e.isCredentialError(),
                    )
                }
            }
        }
    }

    fun openPlaybackSource(): Boolean {
        val current = _state.value
        val source = current.playbackSource
        val track = current.currentTrack
        if (source != null) {
            when (source.type) {
                PlaybackSourceType.Album -> {
                    val targetId = source.id.takeIf { it.isNotBlank() }
                        ?: track?.albumId?.takeIf { it.isNotBlank() }
                    if (targetId != null) {
                        jumpToAlbum(targetId)
                        return true
                    }
                }
                PlaybackSourceType.Playlist -> {
                    if (source.id.isNotBlank()) {
                        jumpToPlaylist(source.id)
                        return true
                    }
                }
                PlaybackSourceType.Artist -> {
                    val artistName = source.title.takeIf { it.isNotBlank() }
                        ?: track?.outerArtist.orEmpty()
                    if (artistName.isNotBlank()) {
                        closeOverlaysForJump()
                        openArtist(artistName, source.id.takeIf { it.isNotBlank() })
                        return true
                    }
                }
                PlaybackSourceType.Search -> {
                    albumJob?.cancel()
                    playlistJob?.cancel()
                    playlistJob = null
                    _state.update {
                        it.copy(
                            creditsTrack = null,
                            trackActionsTrack = null,
                            artistPickerTrack = null,
                            addToPlaylistTrack = null,
                            addToPlaylistSubmitting = false,
                            addToPlaylistError = null,
                            addToPlaylistErrorIsCredential = false,
                            nowPlayingOpen = false,
                            nowPlayingLyricsOpen = false,
                            queueOpen = false,
                            albumDetailId = null,
                            albumDetail = null,
                            albumDetailLoading = false,
                            albumDetailError = null,
                            albumDetailErrorIsCredential = false,
                            artistDetailName = null,
                            artistDetailId = null,
                            artistDetail = null,
                            artistDetailLoading = false,
                            artistDetailError = null,
                            artistDetailErrorIsCredential = false,
                            artistCreditWorks = emptyList(),
                            playlistDetailId = null,
                            playlistDetail = null,
                            playlistDetailLoading = false,
                            playlistDetailError = null,
                            playlistDetailErrorIsCredential = false,
                            detailBackStack = emptyList(),
                            settingsSection = null,
                            selectedTab = KaoriTab.Search,
                        )
                    }
                    if (source.title.isNotBlank() && _state.value.searchQuery != source.title) {
                        setSearchQuery(source.title)
                    }
                    return true
                }
            }
        }
        val fallbackAlbumId = track?.albumId?.takeIf { it.isNotBlank() }
        if (fallbackAlbumId != null) {
            jumpToAlbum(fallbackAlbumId)
            return true
        }
        return false
    }

    fun jumpToAlbum(albumId: String) {
        if (albumId.isBlank()) return
        closeOverlaysForJump()
        openAlbum(albumId)
    }

    fun jumpToPlaylist(playlistId: String) {
        if (playlistId.isBlank()) return
        closeOverlaysForJump()
        openPlaylist(playlistId)
    }

    private fun closeOverlaysForJump() {
        _state.update {
            it.copy(
                creditsTrack = null,
                trackActionsTrack = null,
                artistPickerTrack = null,
                addToPlaylistTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
                nowPlayingOpen = false,
                nowPlayingLyricsOpen = false,
                queueOpen = false,
            )
        }
    }

    fun searchByCreditPerson(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        albumJob?.cancel()
        playlistJob?.cancel()
        playlistJob = null
        _state.update {
            it.copy(
                creditsTrack = null,
                trackActionsTrack = null,
                artistPickerTrack = null,
                addToPlaylistTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
                nowPlayingOpen = false,
                nowPlayingLyricsOpen = false,
                queueOpen = false,
                albumDetailId = null,
                albumDetail = null,
                albumDetailLoading = false,
                albumDetailError = null,
                albumDetailErrorIsCredential = false,
                artistDetailName = null,
                artistDetailId = null,
                artistDetail = null,
                artistDetailLoading = false,
                artistDetailError = null,
                artistDetailErrorIsCredential = false,
                artistCreditWorks = emptyList(),
                playlistDetailId = null,
                playlistDetail = null,
                playlistDetailLoading = false,
                playlistDetailError = null,
                playlistDetailErrorIsCredential = false,
                detailBackStack = emptyList(),
                settingsSection = null,
                starredOpen = false,
                cachedOpen = false,
                selectedTab = KaoriTab.Search,
            )
        }
        setSearchQuery(trimmed)
    }

    fun toggleCurrentTrackStar() {
        val track = _state.value.currentTrack ?: return
        toggleTrackStar(track)
    }

    fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) {
        val previous = _state.value.playbackPreferences
        val transformed = transform(previous)
        val updated = transformed.copy(
            replayGainPreAmpDb = transformed.effectiveReplayGainPreAmpDb,
            replayGainFallbackPreAmpDb = transformed.effectiveReplayGainFallbackPreAmpDb,
            transcodeFormat = transformed.effectiveTranscodeFormat.orEmpty(),
            lyricsFontScale = transformed.resolvedLyricsFontScale.persistedValue,
            lyricsAlignment = transformed.resolvedLyricsAlignment.persistedValue,
            lyricsOffsetMillis = transformed.effectiveLyricsOffsetMillis,
            coverCacheLimitBytes = transformed.effectiveCoverCacheLimitBytes,
        )
        _state.update { it.copy(playbackPreferences = updated) }
        persistSettings()
        val autoSyncChanged = previous.autoSyncLibraryOnStart != updated.autoSyncLibraryOnStart
        if (autoSyncChanged) {
            if (updated.autoSyncLibraryOnStart) {
                autoSyncLibraryIndexIfEnabled()
            } else if (indexSyncAuto) {
                cancelIndexSync()
            }
        }
        if (previous.audioCacheLimitBytes != updated.audioCacheLimitBytes) {
            audioCacheManager?.setLimitBytes(updated.audioCacheLimitBytes)
        }
        if (previous.artworkDynamicColorEnabled != updated.artworkDynamicColorEnabled) {
            if (!updated.artworkDynamicColorEnabled) {
                artworkJob?.cancel()
                artworkJob = null
                _state.update { it.copy(artworkSeedArgb = null) }
            } else {
                _state.value.currentTrack?.let { launchArtworkColorExtraction(it) }
            }
        }
        if (!previous.scrobbleEnabled && updated.scrobbleEnabled) {
            val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
            if (serverId != null) {
                launchScrobbleFlush(activeClient, serverId)
            }
        }
        val lyricsSourcesChanged =
            previous.lrclibFallbackEnabled != updated.lrclibFallbackEnabled ||
                previous.lyricsPlusEnabled != updated.lyricsPlusEnabled ||
                previous.resolvedPreferredLyricsSources != updated.resolvedPreferredLyricsSources
        if (lyricsSourcesChanged) {
            lyricsCache.clear()
            val client = activeClient
            val track = _state.value.currentTrack
            val shouldRefetch =
                client != null &&
                    track != null &&
                    !isDemoTrack(track) &&
                    (
                        (!previous.lrclibFallbackEnabled && updated.lrclibFallbackEnabled && _state.value.richLyrics == null) ||
                            previous.resolvedPreferredLyricsSources != updated.resolvedPreferredLyricsSources ||
                            (!previous.lyricsPlusEnabled && updated.lyricsPlusEnabled && _state.value.richLyrics == null)
                        )
            if (shouldRefetch && client != null && track != null) {
                launchLyricsFetch(client, track)
            }
        }
        val activeTrack = _state.value.currentTrack
        if (activeTrack != null && currentLoadedTrackId == activeTrack.id &&
            previous.toReplayGainSettings() != updated.toReplayGainSettings()
        ) {
            applyEffectiveVolume(activeTrack, lastTrackSameAlbumTransition)
        }
    }

    private data class LyricsResolution(
        val richLyrics: RichLyrics?,
        val cacheable: Boolean,
    )

    suspend fun audioCacheStats(): CacheDirectoryStats = withContext(Dispatchers.Default) {
        val manager = audioCacheManager
        if (manager == null || manager.usesPlatformStorage) {
            val platformStats = runCatching { platformAudioCacheStats() }.getOrDefault(CacheDirectoryStats())
            if (platformStats.totalBytes > 0L || platformStats.fileCount > 0 || platformStats.path.isNotBlank()) {
                platformStats
            } else {
                manager?.stats() ?: CacheDirectoryStats()
            }
        } else {
            manager.stats()
        }
    }

    suspend fun audioCacheSizeBytes(): Long = audioCacheStats().totalBytes

    suspend fun clearAudioCache() {
        withContext(Dispatchers.Default) {
            val manager = audioCacheManager
            if (manager == null || manager.usesPlatformStorage) {
                runCatching { platformClearAudioCache() }
                manager?.clear()
            } else {
                manager.clear()
            }
        }
        _state.update { it.copy(cachedTracks = emptyList()) }
    }

    suspend fun coverCacheStats(): CacheDirectoryStats = withContext(Dispatchers.Default) {
        runCatching { platformCoverCacheStats() }.getOrDefault(CacheDirectoryStats())
    }

    suspend fun coverCacheSize(): Long = coverCacheStats().totalBytes

    suspend fun clearCoverCache() {
        withContext(Dispatchers.Default) {
            runCatching { clearPlatformCoverCache() }
        }
    }

    fun handleBack(): Boolean {
        val current = _state.value
        return when {
            current.addToPlaylistTrack != null -> {
                closeAddToPlaylist()
                true
            }
            current.trackActionsTrack != null -> {
                closeTrackActions()
                true
            }
            current.artistPickerTrack != null -> {
                closeArtistPicker()
                true
            }
            current.creditsTrack != null -> {
                closeCredits()
                true
            }
            current.queueOpen -> {
                closeQueue()
                true
            }
            current.nowPlayingLyricsOpen -> {
                setNowPlayingLyricsOpen(false)
                true
            }
            current.nowPlayingOpen -> {
                closeNowPlaying()
                true
            }
            current.detailBackStack.isNotEmpty() -> {
                when (current.detailBackStack.last()) {
                    is DetailRoute.Artist -> closeArtist()
                    is DetailRoute.Playlist -> closePlaylist()
                    is DetailRoute.Album -> closeAlbum()
                }
                true
            }
            current.artistDetailName != null -> {
                closeArtist()
                true
            }
            current.playlistDetailId != null -> {
                closePlaylist()
                true
            }
            current.albumDetailId != null -> {
                closeAlbum()
                true
            }
            current.starredOpen -> {
                closeStarred()
                true
            }
            current.cachedOpen -> {
                closeCached()
                true
            }
            current.settingsSection != null -> {
                closeSettingsSection()
                true
            }
            else -> false
        }
    }

    fun togglePlayback() = synchronizedBlock(playbackStateLock) { togglePlaybackLocked() }

    private fun togglePlaybackLocked() {
        val snapshotState = _state.value
        val track = snapshotState.currentTrack
        if (snapshotState.queue.isEmpty() || track == null) return
        val client = activeClient
        if (client == null || isDemoTrack(track)) {
            _state.update { it.copy(isPlaying = !it.isPlaying) }
            persistPlaybackSession()
            return
        }
        when (snapshotState.playback.status) {
            PlaybackStatus.Idle, PlaybackStatus.Ended, PlaybackStatus.Error -> {
                val durationMillis = effectiveDurationMillis(track, snapshotState.playback)
                val resumePosition = snapshotState.playback.positionMillis.coerceAtLeast(0L).let { pos ->
                    if (durationMillis > 0L && pos >= durationMillis) 0L else pos
                }
                startRealPlayback(
                    client = client,
                    track = track,
                    acceptRanges = true,
                    startPositionMillis = resumePosition,
                    timeOffsetSeconds = null,
                    autoPlay = true,
                    newSession = true,
                )
            }
            else -> if (snapshotState.playback.status == PlaybackStatus.Playing || snapshotState.isPlaying) {
                audioEngine.pause()
                persistPlaybackSession(positionMillis = snapshotState.playback.positionMillis)
            } else {
                audioEngine.play()
            }
        }
    }

    fun toggleQueue() {
        if (_state.value.queue.isEmpty()) return
        _state.update { it.copy(queueOpen = !it.queueOpen) }
    }

    fun closeQueue() {
        _state.update { it.copy(queueOpen = false) }
    }

    fun playNext(track: Track) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        val currentIndex = current.currentTrackIndex.coerceIn(0, current.queue.lastIndex)
        val existingIndex = current.queue.indexOfFirst { it.id == track.id }
        val nextQueue: List<Track>
        val nextCurrentIndex: Int
        if (existingIndex == currentIndex) {
            return
        } else if (existingIndex >= 0) {
            val mutable = current.queue.toMutableList()
            val item = mutable.removeAt(existingIndex)
            val adjustedCurrent = if (existingIndex < currentIndex) currentIndex - 1 else currentIndex
            val insertIndex = (adjustedCurrent + 1).coerceIn(0, mutable.size)
            mutable.add(insertIndex, item)
            nextQueue = mutable.toList()
            nextCurrentIndex = adjustedCurrent
        } else {
            val mutable = current.queue.toMutableList()
            val insertIndex = (currentIndex + 1).coerceIn(0, mutable.size)
            mutable.add(insertIndex, track)
            nextQueue = mutable.toList()
            nextCurrentIndex = currentIndex
        }
        _state.update {
            it.copy(
                queue = nextQueue,
                currentTrackIndex = nextCurrentIndex,
            )
        }
        persistPlaybackSession()
    }

    fun addToQueue(track: Track) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        val nextCurrentIndex = if (current.currentTrackIndex in current.queue.indices) {
            current.currentTrackIndex
        } else {
            0
        }
        _state.update {
            it.copy(
                queue = it.queue + track,
                currentTrackIndex = nextCurrentIndex,
            )
        }
        persistPlaybackSession()
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val nextQueue = current.queue.toMutableList().also { it.removeAt(index) }.toList()
        if (nextQueue.isEmpty()) {
            clearQueue()
            return
        }
        val currentIndex = current.currentTrackIndex.coerceIn(0, current.queue.lastIndex)
        when {
            index < currentIndex -> {
                _state.update {
                    it.copy(
                        queue = nextQueue,
                        currentTrackIndex = currentIndex - 1,
                    )
                }
                persistPlaybackSession()
            }
            index > currentIndex -> {
                _state.update {
                    it.copy(
                        queue = nextQueue,
                        currentTrackIndex = currentIndex,
                    )
                }
                persistPlaybackSession()
            }
            else -> {
                val nextIndex = if (index < nextQueue.size) index else nextQueue.lastIndex
                val shouldPlay = current.isPlaying || current.playback.status == PlaybackStatus.Playing
                _state.update {
                    it.copy(
                        queue = nextQueue,
                        currentTrackIndex = nextIndex,
                    )
                }
                playTrackAtIndex(nextIndex, autoPlay = shouldPlay)
                val track = _state.value.currentTrack
                if (track != null && (activeClient == null || isDemoTrack(track))) {
                    persistPlaybackSession(positionMillis = 0L)
                }
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val current = _state.value
        if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) {
            return
        }
        val mutable = current.queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val currentIndex = current.currentTrackIndex
        val nextCurrentIndex = when {
            currentIndex !in current.queue.indices -> currentIndex
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        _state.update {
            it.copy(
                queue = mutable.toList(),
                currentTrackIndex = nextCurrentIndex,
            )
        }
        persistPlaybackSession()
    }

    fun clearQueue() = synchronizedBlock(playbackStateLock) { clearQueueLocked() }

    private fun clearQueueLocked() {
        cancelPlaybackReconnect()
        probeJob?.cancel()
        probeJob = null
        lyricsJob?.cancel()
        lyricsJob = null
        artworkJob?.cancel()
        artworkJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        resetPlaybackSession()
        endedHandled = false
        previousLoadedAlbumId = null
        lastTrackSameAlbumTransition = false
        audioEngine.stop()
        _state.update {
            it.copy(
                queue = emptyList(),
                currentTrackIndex = -1,
                isPlaying = false,
                queueOpen = false,
                nowPlayingOpen = false,
                nowPlayingLyricsOpen = false,
                playbackSource = null,
                playback = PlaybackSnapshot(),
                currentLyrics = null,
                richLyrics = null,
                lyricsSourceUsed = null,
                lyricsSourceLoading = null,
                lyricsLoading = false,
                artworkSeedArgb = null,
                sleepTimerRemainingSeconds = null,
            )
        }
        runCatching { playbackSessionStore?.clear() }
    }

    fun playTrack(index: Int) {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        playTrackAtIndex(index.mod(queueSize), autoPlay = true)
    }

    fun playTrack(
        track: Track,
        context: List<Track> = listOf(track),
        source: PlaybackSource? = null,
    ) = synchronizedBlock(playbackStateLock) { playTrackLocked(track, context, source) }

    private fun playTrackLocked(
        track: Track,
        context: List<Track>,
        source: PlaybackSource?,
    ) {
        val queue = if (context.any { it.id == track.id }) context else listOf(track)
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        cancelPlaybackReconnect()
        _state.update {
            it.copy(
                queue = queue,
                currentTrackIndex = index,
                playbackSource = source,
            )
        }
        val client = activeClient
        if (client == null || isDemoTrack(track)) {
            resetPlaybackSession()
            endedHandled = false
            updateTrackTransition(track)
            applyEffectiveVolume(track, lastTrackSameAlbumTransition)
            resetTrackMetadata()
            launchArtworkColorExtraction(track)
            _state.update { it.copy(isPlaying = true) }
            persistPlaybackSession(positionMillis = 0L)
        } else {
            startRealPlayback(
                client = client,
                track = track,
                acceptRanges = true,
                startPositionMillis = 0L,
                timeOffsetSeconds = null,
                autoPlay = true,
                newSession = true,
                source = source,
            )
        }
    }

    fun selectTrack(index: Int) {
        val queueSize = _state.value.queue.size
        if (queueSize == 0) return
        _state.update { it.copy(currentTrackIndex = index.mod(queueSize)) }
        persistPlaybackSession(positionMillis = 0L)
    }

    fun nextTrack() = synchronizedBlock(playbackStateLock) { nextTrackLocked() }

    private fun nextTrackLocked() {
        val current = _state.value
        val queueSize = current.queue.size
        if (queueSize == 0) return
        val nextIndex = if (current.shuffleEnabled) {
            randomIndexExcluding(current.currentTrackIndex, queueSize)
        } else {
            (current.currentTrackIndex + 1).mod(queueSize)
        }
        playTrackAtIndex(nextIndex, autoPlay = true)
    }

    fun previousTrack() = synchronizedBlock(playbackStateLock) { previousTrackLocked() }

    private fun previousTrackLocked() {
        val current = _state.value
        val queueSize = current.queue.size
        if (queueSize == 0) return
        val track = current.currentTrack ?: return
        if (hasRealPlayback(track) && current.playback.positionMillis > 3_000L) {
            seekTo(0L)
            return
        }
        val previousIndex = if (current.shuffleEnabled) {
            randomIndexExcluding(current.currentTrackIndex, queueSize)
        } else {
            (current.currentTrackIndex - 1 + queueSize).mod(queueSize)
        }
        playTrackAtIndex(previousIndex, autoPlay = true)
    }

    fun seekTo(positionMillis: Long) = synchronizedBlock(playbackStateLock) { seekToLocked(positionMillis) }

    private fun seekToLocked(positionMillis: Long) {
        val current = _state.value
        val track = current.currentTrack ?: return
        val client = activeClient ?: return
        if (isDemoTrack(track)) return
        val durationMillis = effectiveDurationMillis(track, current.playback)
        val enginePlayback = audioEngine.state.value
        val usesTimeOffset = currentLoadedTrackId == track.id && enginePlayback.seekMode == SeekMode.TimeOffset
        val acceptRanges = !usesTimeOffset && streamAcceptRangesCache[track.id] != false
        val wasPlaying = enginePlayback.playWhenReady
            ?: (current.isPlaying || current.playback.status == PlaybackStatus.Playing)
        when (val action = StreamSeekStrategy.resolveSeek(positionMillis, durationMillis, acceptRanges)) {
            is SeekAction.Direct -> audioEngine.seekTo(action.positionMillis)
            is SeekAction.ReloadWithTimeOffset -> startRealPlayback(
                client = client,
                track = track,
                acceptRanges = false,
                startPositionMillis = action.displayPositionMillis,
                timeOffsetSeconds = action.offsetSeconds,
                autoPlay = wasPlaying,
                newSession = false,
            )
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(userVolume = clamped) }
        val track = _state.value.currentTrack
        if (track != null) {
            applyEffectiveVolume(track, lastTrackSameAlbumTransition)
        } else {
            audioEngine.setVolume(clamped)
        }
    }

    fun cycleRepeatMode() {
        _state.update { current ->
            val next = when (current.repeatMode) {
                RepeatMode.Off -> RepeatMode.All
                RepeatMode.All -> RepeatMode.One
                RepeatMode.One -> RepeatMode.Off
            }
            current.copy(repeatMode = next)
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSeconds = null) }
            return
        }
        val totalSeconds = (minutes * 60).coerceAtLeast(1)
        _state.update { it.copy(sleepTimerRemainingSeconds = totalSeconds) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining -= 1
                if (remaining <= 0) {
                    _state.update { it.copy(sleepTimerRemainingSeconds = null) }
                    pausePlaybackForSleepTimer()
                    return@launch
                }
                _state.update { it.copy(sleepTimerRemainingSeconds = remaining) }
            }
        }
    }

    private fun pausePlaybackForSleepTimer() {
        val current = _state.value
        val track = current.currentTrack
        if (!current.isPlaying && current.playback.status != PlaybackStatus.Playing) return
        if (track != null && hasRealPlayback(track)) {
            audioEngine.pause()
            persistPlaybackSession(positionMillis = current.playback.positionMillis)
        } else {
            _state.update { it.copy(isPlaying = false) }
        }
    }

    fun flushScrobbleQueue() {
        val client = activeClient ?: return
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        if (scrobbleQueue == null) return
        scope.launch {
            flushScrobbles(client, serverId, requireEnabled = false)
        }
    }

    fun clearPlaybackError() {
        _state.update { it.copy(playbackError = null) }
    }

    private fun onPlaybackSnapshot(snapshot: PlaybackSnapshot) {
        if (
            currentLoadedTrackId == null &&
            (snapshot.status == PlaybackStatus.Playing || snapshot.status == PlaybackStatus.Paused)
        ) {
            restorePlaybackSessionOnReconnect(snapshot)
        }
        val previousStatus = synchronizedBlock(playbackStateLock) {
            if (snapshot.status == PlaybackStatus.Ended && playSessionId.isNotEmpty() &&
                snapshot.requestId != playSessionId
            ) {
                return@synchronizedBlock null
            }
            if (snapshot.requestId != null && playSessionId.isNotEmpty() && snapshot.requestId != playSessionId) {
                return@synchronizedBlock null
            }
            if (!awaitingPlaybackReconnect && currentLoadedTrackId == null && snapshot.status != PlaybackStatus.Idle) {
                return@synchronizedBlock null
            }
            val previous = lastPlaybackStatus
            lastPlaybackStatus = snapshot.status
            val isDefaultIdle = snapshot.status == PlaybackStatus.Idle &&
                snapshot.positionMillis == 0L &&
                snapshot.durationMillis == 0L
            val preserveRestoredPlayback = restoredPlaybackPending && isDefaultIdle
            if (!preserveRestoredPlayback) {
                restoredPlaybackPending = false
            }
            _state.update { current ->
                val mirrorIsPlaying = snapshot.status != PlaybackStatus.Idle ||
                    currentLoadedTrackId != null ||
                    activeClient != null ||
                    current.queue.isEmpty()
                current.copy(
                    playback = if (preserveRestoredPlayback) current.playback else snapshot,
                    isPlaying = if (mirrorIsPlaying) snapshot.status == PlaybackStatus.Playing else current.isPlaying,
                    playbackError = if (snapshot.status == PlaybackStatus.Error) {
                        sanitizePlaybackError(snapshot.errorMessage)
                    } else {
                        current.playbackError
                    },
                )
            }
            previous
        } ?: return
        val current = _state.value
        val track = current.currentTrack
        confirmLibraryPlayback(snapshot)
        if (track != null && hasRealPlayback(track) && playSessionId.isNotEmpty()) {
            maybeEnqueueScrobble(track, snapshot)
        }
        if (snapshot.status == PlaybackStatus.Ended) {
            synchronizedBlock(playbackStateLock) {
                if (snapshot.requestId == playSessionId && !endedHandled) {
                    endedHandled = true
                    handleTrackEnded()
                }
            }
        } else {
            endedHandled = false
        }
        if (
            snapshot.status == PlaybackStatus.Paused &&
            previousStatus != PlaybackStatus.Paused &&
            current.currentTrack != null
        ) {
            persistPlaybackSession(positionMillis = snapshot.positionMillis)
        }
    }

    private fun playTrackAtIndex(index: Int, autoPlay: Boolean) =
        synchronizedBlock(playbackStateLock) { playTrackAtIndexLocked(index, autoPlay) }

    private fun playTrackAtIndexLocked(index: Int, autoPlay: Boolean) {
        val current = _state.value
        val queueSize = current.queue.size
        if (queueSize == 0) return
        val resolved = index.mod(queueSize)
        val track = current.queue[resolved]
        cancelPlaybackReconnect()
        _state.update { it.copy(currentTrackIndex = resolved) }
        val client = activeClient
        if (client == null || isDemoTrack(track)) {
            resetPlaybackSession()
            endedHandled = false
            updateTrackTransition(track)
            applyEffectiveVolume(track, lastTrackSameAlbumTransition)
            resetTrackMetadata()
            launchArtworkColorExtraction(track)
            _state.update { it.copy(isPlaying = autoPlay) }
        } else {
            startRealPlayback(
                client = client,
                track = track,
                acceptRanges = true,
                startPositionMillis = 0L,
                timeOffsetSeconds = null,
                autoPlay = autoPlay,
                newSession = true,
            )
        }
    }

    private fun startRealPlayback(
        client: OpenSubsonicClient,
        track: Track,
        acceptRanges: Boolean,
        startPositionMillis: Long,
        timeOffsetSeconds: Int?,
        autoPlay: Boolean,
        newSession: Boolean,
        source: PlaybackSource? = null,
    ) {
        cancelPlaybackReconnect()
        val previousPlayback = loadedPlayback.value?.takeIf { it.trackId == track.id }
        if (newSession) {
            restoredPlaybackPending = false
            playSessionId = generatePlaySessionId()
            val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() }
            pendingLibraryPlayback.value = if (
                autoPlay && serverId != null && source != null &&
                source.isCatalogEntry && source.type != PlaybackSourceType.Search && source.id.isNotBlank()
            ) {
                PendingLibraryPlayback(playSessionId, serverId, PlaybackSourceKey(source.type, source.id))
            } else {
                null
            }
            scrobbledSessionId = null
            if (previousPlayback == null) updateTrackTransition(track)
            _state.update { it.copy(playbackError = null) }
        }
        val effectiveVolume = previousPlayback?.volume ?: computeEffectiveVolume(track, lastTrackSameAlbumTransition)
        loadedPlayback.value = LoadedPlayback(track.id, effectiveVolume)
        val url = streamUrlFor(client, track.id, timeOffsetSeconds)
        audioEngine.load(
            PlaybackRequest(
                track = track,
                streamUrl = url,
                acceptRanges = acceptRanges,
                startPositionMillis = startPositionMillis,
                timeOffsetSeconds = timeOffsetSeconds ?: 0,
                initialVolume = effectiveVolume,
                requestId = playSessionId.takeIf { it.isNotEmpty() },
            ),
            autoPlay = autoPlay,
        )
        if (newSession) {
            persistPlaybackSession(positionMillis = startPositionMillis)
            recordPlayHistory(track)
            reportNowPlaying(client, track, startPositionMillis)
            launchStreamProbe(client, track)
            launchLyricsFetch(client, track)
            launchArtworkColorExtraction(track)
        }
    }

    private fun launchStreamProbe(client: OpenSubsonicClient, track: Track) {
        probeJob?.cancel()
        probeJob = scope.launch {
            try {
                val prefs = _state.value.playbackPreferences
                val maxBitRate = prefs.effectiveTranscodeMaxBitRate
                val format = if (maxBitRate != null) prefs.effectiveTranscodeFormat else null
                val info = client.probeStream(track.id, maxBitRate = maxBitRate, format = format)
                if (activeClient === client) {
                    streamAcceptRangesCache[track.id] = info.acceptRanges
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SubsonicException) {
                if (activeClient === client && currentLoadedTrackId == track.id && e.isCredentialProbeError()) {
                    _state.update { it.copy(playbackError = e.userMessage()) }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun reportNowPlaying(client: OpenSubsonicClient, track: Track, positionMillis: Long) {
        scope.launch {
            try {
                client.reportPlayback(
                    id = track.id,
                    positionMillis = positionMillis.coerceAtLeast(0L),
                    state = "playing",
                    ignoreScrobble = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient === client && currentLoadedTrackId == track.id && e.isCredentialError()) {
                    _state.update { it.copy(playbackError = e.userMessage()) }
                }
            }
        }
    }

    private fun maybeEnqueueScrobble(track: Track, snapshot: PlaybackSnapshot) {
        val queue = scrobbleQueue ?: return
        val current = _state.value
        if (!current.playbackPreferences.scrobbleEnabled) return
        val serverId = current.activeServerId ?: return
        if (playSessionId.isEmpty() || scrobbledSessionId == playSessionId) return
        val duration = effectiveDurationMillis(track, snapshot)
        if (!shouldScrobble(snapshot.positionMillis, duration)) return
        scrobbledSessionId = playSessionId
        queue.enqueue(
            serverId = serverId,
            trackId = track.id,
            playSessionId = playSessionId,
            playedAtMillis = currentEpochMillis(),
        )
        refreshScrobblePendingCount()
        launchScrobbleFlush(activeClient, serverId)
    }

    private fun refreshScrobblePendingCount() {
        val count = scrobbleQueue?.pending?.size ?: 0
        _state.update { if (it.scrobblePendingCount == count) it else it.copy(scrobblePendingCount = count) }
    }

    private fun launchScrobbleFlush(client: OpenSubsonicClient?, serverId: String) {
        if (client == null || scrobbleQueue == null) return
        if (serverId.isBlank()) return
        if (!_state.value.playbackPreferences.scrobbleEnabled) return
        scope.launch {
            flushScrobbles(client, serverId, requireEnabled = true)
        }
    }

    private suspend fun flushScrobbles(
        client: OpenSubsonicClient,
        serverId: String,
        requireEnabled: Boolean = true,
    ) {
        val queue = scrobbleQueue ?: return
        try {
            queue.flush(serverId) { pending ->
                if (requireEnabled && !_state.value.playbackPreferences.scrobbleEnabled) {
                    throw IllegalStateException("scrobble disabled")
                }
                if (activeClient !== client) throw CancellationException("client changed")
                client.scrobble(
                    id = pending.trackId,
                    submission = true,
                    timeMillis = pending.playedAtMillis,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            refreshScrobblePendingCount()
        }
    }

    private fun handleTrackEnded() {
        val current = _state.value
        val queue = current.queue
        val track = current.currentTrack ?: return
        val client = activeClient ?: return
        if (queue.isEmpty() || isDemoTrack(track)) return
        when (current.repeatMode) {
            RepeatMode.One -> startRealPlayback(
                client = client,
                track = track,
                acceptRanges = true,
                startPositionMillis = 0L,
                timeOffsetSeconds = null,
                autoPlay = true,
                newSession = true,
            )
            RepeatMode.All -> {
                val nextIndex = if (current.shuffleEnabled) {
                    randomIndexExcluding(current.currentTrackIndex, queue.size)
                } else {
                    (current.currentTrackIndex + 1).mod(queue.size)
                }
                playTrackAtIndex(nextIndex, autoPlay = true)
            }
            RepeatMode.Off -> {
                if (current.shuffleEnabled) {
                    playTrackAtIndex(
                        randomIndexExcluding(current.currentTrackIndex, queue.size),
                        autoPlay = true,
                    )
                } else if (current.currentTrackIndex < queue.lastIndex) {
                    playTrackAtIndex(current.currentTrackIndex + 1, autoPlay = true)
                } else {
                    _state.update { it.copy(isPlaying = false) }
                    resetPlaybackSession()
                    audioEngine.stop()
                }
            }
        }
    }

    private fun isDemoTrack(track: Track): Boolean =
        KaoriDemoData.tracks.any { it.id == track.id }

    private fun hasRealPlayback(track: Track): Boolean =
        activeClient != null && !isDemoTrack(track)

    private fun streamUrlFor(
        client: OpenSubsonicClient,
        trackId: String,
        timeOffsetSeconds: Int?,
    ): String {
        val prefs = _state.value.playbackPreferences
        val maxBitRate = prefs.effectiveTranscodeMaxBitRate
        val format = if (maxBitRate != null) prefs.effectiveTranscodeFormat else null
        return if (timeOffsetSeconds != null) {
            client.streamUrl(
                id = trackId,
                timeOffsetSeconds = timeOffsetSeconds,
                maxBitRate = maxBitRate,
                format = format,
            )
        } else {
            client.streamUrl(id = trackId, maxBitRate = maxBitRate, format = format)
        }
    }

    private fun effectiveDurationMillis(track: Track, playback: PlaybackSnapshot): Long {
        val playbackDuration = playback.durationMillis
        if (playbackDuration > 0L) return playbackDuration
        return track.durationSeconds.coerceAtLeast(0) * 1000L
    }

    private fun generatePlaySessionId(): String =
        "play-${Random.nextLong().toString().replace("-", "")}"

    private fun randomIndexExcluding(currentIndex: Int, size: Int): Int {
        if (size <= 1) return 0
        val current = currentIndex.coerceIn(0, size - 1)
        val pick = Random.nextInt(size - 1)
        return if (pick >= current) pick + 1 else pick
    }

    private fun resetPlaybackSession() {
        probeJob?.cancel()
        probeJob = null
        synchronizedBlock(playbackStateLock) {
            playSessionId = ""
            pendingLibraryPlayback.value = null
            loadedPlayback.value = null
            scrobbledSessionId = null
            restoredPlaybackPending = false
        }
    }

    private fun cancelPlaybackReconnect() = synchronizedBlock(playbackStateLock) {
        awaitingPlaybackReconnect = false
    }

    private fun updateTrackTransition(track: Track) {
        val nextAlbumId = track.albumId?.takeIf { it.isNotBlank() }
        lastTrackSameAlbumTransition = previousLoadedAlbumId != null &&
            nextAlbumId != null &&
            previousLoadedAlbumId == nextAlbumId
        previousLoadedAlbumId = nextAlbumId
    }

    private fun computeEffectiveVolume(track: Track, isSameAlbumTransition: Boolean): Float {
        val current = _state.value
        val result = ReplayGainCalculator.calculate(
            info = track.replayGain,
            settings = current.playbackPreferences.toReplayGainSettings(),
            isSameAlbumTransition = isSameAlbumTransition,
        )
        return (current.userVolume * result.linearMultiplier).coerceIn(0f, 1f)
    }

    private fun applyEffectiveVolume(track: Track, isSameAlbumTransition: Boolean) =
        synchronizedBlock(playbackStateLock) { applyEffectiveVolumeLocked(track, isSameAlbumTransition) }

    private fun applyEffectiveVolumeLocked(track: Track, isSameAlbumTransition: Boolean) {
        val currentPlayback = loadedPlayback.value
        val volume = computeEffectiveVolume(track, isSameAlbumTransition)
        if (currentPlayback != null) {
            if (currentPlayback.trackId != track.id) return
            if (!loadedPlayback.compareAndSet(currentPlayback, currentPlayback.copy(volume = volume))) return
        }
        audioEngine.setVolume(volume)
    }

    private data class LoadedPlayback(val trackId: String, val volume: Float)

    private fun resetTrackMetadata() {
        lyricsJob?.cancel()
        lyricsJob = null
        _state.update {
            it.copy(
                currentLyrics = null,
                richLyrics = null,
                lyricsSourceUsed = null,
                lyricsSourceLoading = null,
                lyricsLoading = false,
            )
        }
    }

    private fun lyricsCacheKey(track: Track): LyricsCacheKey = LyricsCacheKey(
        trackId = track.id,
        artist = track.artist,
        displayArtist = track.displayArtist,
        title = track.title,
        album = track.album,
        durationSeconds = track.durationSeconds,
        performers = track.contributors
            .filter { it.role.equals("performer", ignoreCase = true) }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() },
    )

    fun selectLyricsSource(source: LyricsSourceKind) {
        val track = _state.value.currentTrack ?: return
        val client = activeClient
        if (source == LyricsSourceKind.Server && client == null) return
        if (isDemoTrack(track) && source == LyricsSourceKind.Server) return
        lyricsJob?.cancel()
        val cacheKey = lyricsCacheKey(track)
        val sourceCacheKey = cacheKey to source
        if (sourceLyricsCache.containsKey(sourceCacheKey)) {
            val cached = sourceLyricsCache[sourceCacheKey]
            lyricsCache[cacheKey] = cached
            _state.update {
                it.copy(
                    currentLyrics = cached?.toLyrics(),
                    richLyrics = cached,
                    lyricsSourceUsed = cached?.source,
                    lyricsSourceLoading = null,
                    lyricsLoading = false,
                )
            }
            return
        }
        val keepExisting = _state.value.richLyrics != null
        _state.update {
            it.copy(
                lyricsSourceLoading = source,
                lyricsLoading = !keepExisting,
            )
        }
        lyricsJob = scope.launch {
            val resolution = try {
                when (source) {
                    LyricsSourceKind.Server -> {
                        val active = client ?: return@launch
                        val serverCheck = fetchServerLyricsGuarded(active, track)
                        if (serverCheck.blocked) {
                            LyricsResolution(richLyrics = null, cacheable = false)
                        } else {
                            LyricsResolution(richLyrics = serverCheck.lyrics, cacheable = true)
                        }
                    }
                    else -> {
                        val resolver = createLyricsResolver(serverLyrics = null)
                        val fetched = resolver.fetchFromSource(track, source)
                            ?.takeIf { it.lines.isNotEmpty() }
                        LyricsResolution(richLyrics = fetched, cacheable = fetched != null)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                LyricsResolution(richLyrics = null, cacheable = false)
            }
            val currentTrack = _state.value.currentTrack
            if (activeClient !== client || currentTrack == null || lyricsCacheKey(currentTrack) != cacheKey) return@launch
            if (resolution.cacheable) {
                sourceLyricsCache[sourceCacheKey] = resolution.richLyrics
                lyricsCache[cacheKey] = resolution.richLyrics
            }
            _state.update {
                it.copy(
                    currentLyrics = resolution.richLyrics?.toLyrics(),
                    richLyrics = resolution.richLyrics,
                    lyricsSourceUsed = resolution.richLyrics?.source,
                    lyricsSourceLoading = null,
                    lyricsLoading = false,
                )
            }
        }
    }

    private fun launchLyricsFetch(client: OpenSubsonicClient, track: Track) {
        lyricsJob?.cancel()
        val cacheKey = lyricsCacheKey(track)
        if (lyricsCache.containsKey(cacheKey)) {
            val cached = lyricsCache[cacheKey]
            _state.update {
                it.copy(
                    currentLyrics = cached?.toLyrics(),
                    richLyrics = cached,
                    lyricsSourceUsed = cached?.source,
                    lyricsSourceLoading = null,
                    lyricsLoading = false,
                )
            }
            return
        }
        _state.update {
            it.copy(
                currentLyrics = null,
                richLyrics = null,
                lyricsSourceUsed = null,
                lyricsSourceLoading = null,
                lyricsLoading = true,
            )
        }
        lyricsJob = scope.launch {
            val resolution = try {
                resolveTrackLyrics(client, track, cacheKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SubsonicException) {
                if (e.isCredentialError) {
                    val currentTrack = _state.value.currentTrack
                    if (activeClient === client && currentTrack != null && lyricsCacheKey(currentTrack) == cacheKey) {
                        _state.update {
                            it.copy(
                                currentLyrics = null,
                                richLyrics = null,
                                lyricsSourceUsed = null,
                                lyricsSourceLoading = null,
                                lyricsLoading = false,
                            )
                        }
                    }
                    return@launch
                }
                LyricsResolution(richLyrics = null, cacheable = false)
            } catch (_: Exception) {
                LyricsResolution(richLyrics = null, cacheable = false)
            }
            val currentTrack = _state.value.currentTrack
            if (activeClient !== client || currentTrack == null || lyricsCacheKey(currentTrack) != cacheKey) return@launch
            if (resolution.cacheable) {
                lyricsCache[cacheKey] = resolution.richLyrics
                resolution.richLyrics?.let { rich ->
                    sourceLyricsCache[cacheKey to rich.source] = rich
                }
            }
            _state.update {
                it.copy(
                    currentLyrics = resolution.richLyrics?.toLyrics(),
                    richLyrics = resolution.richLyrics,
                    lyricsSourceUsed = resolution.richLyrics?.source,
                    lyricsSourceLoading = null,
                    lyricsLoading = false,
                )
            }
        }
    }

    private data class ServerLyricsCheck(
        val lyrics: RichLyrics?,
        val blocked: Boolean,
    )

    private suspend fun fetchServerLyricsGuarded(
        client: OpenSubsonicClient,
        track: Track,
    ): ServerLyricsCheck {
        val serverLyrics = try {
            client.getLyricsBySongId(
                songId = track.id,
                artist = track.outerArtist,
                title = track.title,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubsonicApiException) {
            if (e.isCredentialError) throw e
            return if (e.code == SubsonicErrorCodes.NOT_FOUND) {
                ServerLyricsCheck(lyrics = null, blocked = false)
            } else {
                ServerLyricsCheck(lyrics = null, blocked = true)
            }
        } catch (e: SubsonicHttpException) {
            return when (e.statusCode) {
                404 -> ServerLyricsCheck(lyrics = null, blocked = false)
                else -> ServerLyricsCheck(lyrics = null, blocked = true)
            }
        } catch (_: Exception) {
            return ServerLyricsCheck(lyrics = null, blocked = true)
        }
        val rich = serverLyrics
            ?.takeIf { it.lines.isNotEmpty() }
            ?.toRichLyrics(LyricsSourceKind.Server)
        return ServerLyricsCheck(lyrics = rich, blocked = false)
    }

    private fun createLyricsResolver(serverLyrics: RichLyrics?): MultiSourceLyricsResolver =
        MultiSourceLyricsResolver(
            serverLyricsLoader = { serverLyrics?.toLyrics() },
            neteaseClient = neteaseLyricsClient,
            lrclibClient = lrclibClient,
            lyricsPlusClient = lyricsPlusClient,
        )

    private suspend fun resolveTrackLyrics(
        client: OpenSubsonicClient,
        track: Track,
        cacheKey: LyricsCacheKey,
    ): LyricsResolution {
        val prefs = _state.value.playbackPreferences
        val effectivePriority = prefs.effectiveLyricsSources
        val serverCheck = fetchServerLyricsGuarded(client, track)
        if (serverCheck.blocked) {
            return LyricsResolution(richLyrics = null, cacheable = false)
        }
        val serverRich = serverCheck.lyrics
        sourceLyricsCache[cacheKey to LyricsSourceKind.Server] = serverRich

        val priorityToTry = if (prefs.lrclibFallbackEnabled) {
            effectivePriority
        } else {
            effectivePriority.filter { it == LyricsSourceKind.Server }
        }
        if (priorityToTry.isEmpty()) {
            return LyricsResolution(richLyrics = null, cacheable = true)
        }

        val resolver = createLyricsResolver(serverRich)
        for (source in priorityToTry) {
            val found = if (source == LyricsSourceKind.Server) {
                serverRich
            } else {
                resolver.fetchFromSource(track, source)?.takeIf { it.lines.isNotEmpty() }
            }
            if (found != null && found.lines.isNotEmpty()) {
                return LyricsResolution(richLyrics = found, cacheable = true)
            }
        }
        return LyricsResolution(richLyrics = null, cacheable = true)
    }

    suspend fun resolveArtworkSeedColor(
        coverArtId: String?,
        artworkUrl: String?,
    ): Int? {
        val url = artworkUrl?.takeIf { it.isNotBlank() } ?: return null
        val cacheKey = coverArtId?.trim()?.takeIf { it.isNotBlank() }
        if (cacheKey != null) {
            val cached = synchronizedBlock(artworkSeedLock) {
                if (artworkSeedCache.containsKey(cacheKey)) {
                    true to artworkSeedCache[cacheKey]
                } else {
                    false to null
                }
            }
            if (cached.first) {
                return cached.second
            }
        }
        return withContext(Dispatchers.Default) {
            try {
                val bytes = fetchArtworkBytes(url)
                if (bytes == null || bytes.isEmpty()) return@withContext null
                val pixels = decodeCoverPixelsForPalette(bytes, maxDim = 48) ?: return@withContext null
                val seed = extractSeedColor(pixels)
                if (cacheKey != null) {
                    synchronizedBlock(artworkSeedLock) {
                        artworkSeedCache[cacheKey] = seed
                    }
                }
                seed
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun launchArtworkColorExtraction(track: Track) {
        artworkJob?.cancel()
        artworkJob = null
        val enabled = _state.value.playbackPreferences.artworkDynamicColorEnabled
        val artworkUrl = track.artworkUrl?.takeIf { it.isNotBlank() }
        if (!enabled || artworkUrl == null) {
            _state.update { it.copy(artworkSeedArgb = null) }
            return
        }
        val cacheKey = track.coverArtId?.takeIf { it.isNotBlank() }
        if (cacheKey != null) {
            val cached = synchronizedBlock(artworkSeedLock) {
                if (artworkSeedCache.containsKey(cacheKey)) {
                    true to artworkSeedCache[cacheKey]
                } else {
                    false to null
                }
            }
            if (cached.first) {
                _state.update { it.copy(artworkSeedArgb = cached.second) }
                return
            }
        }
        _state.update { it.copy(artworkSeedArgb = null) }
        artworkJob = scope.launch(Dispatchers.Default) {
            try {
                val bytes = fetchArtworkBytes(artworkUrl)
                if (_state.value.currentTrack?.id != track.id ||
                    !_state.value.playbackPreferences.artworkDynamicColorEnabled
                ) {
                    return@launch
                }
                if (bytes == null || bytes.isEmpty()) {
                    _state.update { it.copy(artworkSeedArgb = null) }
                    return@launch
                }
                val pixels = decodeCoverPixelsForPalette(bytes, maxDim = 48)
                val seed = pixels?.let { extractSeedColor(it) }
                if (pixels != null && cacheKey != null) {
                    synchronizedBlock(artworkSeedLock) {
                        artworkSeedCache[cacheKey] = seed
                    }
                }
                if (_state.value.currentTrack?.id == track.id &&
                    _state.value.playbackPreferences.artworkDynamicColorEnabled
                ) {
                    _state.update { it.copy(artworkSeedArgb = seed) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (_state.value.currentTrack?.id == track.id) {
                    _state.update { it.copy(artworkSeedArgb = null) }
                }
            }
        }
    }

    private suspend fun fetchArtworkBytes(url: String): ByteArray? {
        val custom = artworkBytesFetcher
        if (custom != null) return custom(url)
        val cached = runCatching { readPlatformCoverCacheBytes(url) }.getOrNull()
        if (cached != null && cached.isNotEmpty()) return cached
        val http = ownedArtworkHttpClient ?: createKaoriHttpClient().also { ownedArtworkHttpClient = it }
        val response = http.get(url)
        if (!response.status.isSuccess()) return null
        return response.bodyAsBytes()
    }

    private fun sanitizePlaybackError(message: String?): String {
        val text = message?.trim().orEmpty()
        if (text.isEmpty()) return "播放失败"
        if (
            text.contains("://", ignoreCase = true) ||
            text.contains("?u=", ignoreCase = true) ||
            text.contains("&t=", ignoreCase = true) ||
            text.contains("apikey=", ignoreCase = true)
        ) {
            return "播放失败"
        }
        return text
    }

    private fun SubsonicException.isCredentialProbeError(): Boolean =
        isCredentialError || (this is SubsonicHttpException && (statusCode == 401 || statusCode == 403))

    private fun ensureLibrarySectionLoaded(section: LibrarySection, force: Boolean = false) {
        if (section == LibrarySection.All) {
            section.contentSections.forEach { ensureLibrarySectionLoaded(it, force) }
            return
        }
        val client = activeClient ?: return
        val current = _state.value
        val serverId = current.activeServerId ?: return
        if (!force && (section in current.loadedLibrarySections || section in current.loadingLibrarySections)) {
            return
        }
        libraryJobs[section]?.cancel()
        _state.update {
            if (it.activeServerId != serverId || activeClient !== client) return@update it
            it.copy(
                loadingLibrarySections = it.loadingLibrarySections + section,
                libraryLoadErrors = it.libraryLoadErrors - section,
                libraryError = null,
                libraryErrorIsCredential = false,
            )
        }
        libraryJobs[section] = scope.launch(Dispatchers.IO) {
            try {
                when (section) {
                    LibrarySection.All -> Unit
                    LibrarySection.Albums -> {
                        val items = client.getAllAlbums()
                        applyLibrarySuccess(client, serverId, section) { it.copy(libraryAlbums = items) }
                        saveCatalogSection(client, section, items, serverId)
                    }
                    LibrarySection.Artists -> {
                        val items = client.getArtists()
                        applyLibrarySuccess(client, serverId, section) { it.copy(libraryArtists = items) }
                        saveCatalogSection(client, section, items, serverId)
                    }
                    LibrarySection.Playlists -> {
                        val items = client.getPlaylists()
                        if (activeClient !== client) return@launch
                        applyLibrarySuccess(client, serverId, section) { it.copy(libraryPlaylists = items) }
                        saveCatalogSection(client, section, items, serverId)
                        if (activeClient === client) indexTracks(serverId, items.flatMap { it.tracks })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeClient !== client) return@launch
                _state.update {
                    if (it.activeServerId != serverId || activeClient !== client) return@update it
                    it.copy(
                        loadingLibrarySections = it.loadingLibrarySections - section,
                        libraryLoadErrors = it.libraryLoadErrors + (section to LibraryLoadError(e.userMessage(), e.isCredentialError())),
                    )
                }
            }
        }
    }

    private suspend fun saveCatalogSection(
        client: OpenSubsonicClient,
        section: LibrarySection,
        items: List<*>,
        serverId: String? = _state.value.activeServerId,
    ) {
        val resolvedServerId = serverId?.takeIf { it.isNotBlank() } ?: return
        withContext(Dispatchers.IO) {
            libraryCatalogMutex.withLock {
                val current = _state.value
                if (activeClient !== client || current.activeServerId != resolvedServerId) return@withLock
                writeCatalogSection(resolvedServerId, current, section, items)
            }
        }
    }

    private fun writeCatalogSection(serverId: String, state: KaoriUiState, section: LibrarySection, items: List<*>) {
        val db = database
        if (db != null) {
            val loaded = state.loadedLibrarySections
            runCatching {
                val existing = db.loadCatalog(serverId)
                val albums = when {
                    section == LibrarySection.Albums -> items.filterIsInstance<Album>()
                    LibrarySection.Albums in loaded -> state.libraryAlbums
                    else -> state.libraryAlbums.ifEmpty { existing.albums }
                }
                val artists = when {
                    section == LibrarySection.Artists -> items.filterIsInstance<Artist>()
                    LibrarySection.Artists in loaded -> state.libraryArtists
                    else -> state.libraryArtists.ifEmpty { existing.artists }
                }
                val playlists = when {
                    section == LibrarySection.Playlists -> items.filterIsInstance<Playlist>()
                    LibrarySection.Playlists in loaded -> state.libraryPlaylists
                    else -> state.libraryPlaylists.ifEmpty { existing.playlists }
                }
                db.saveCatalog(
                    serverId = serverId,
                    albums = albums,
                    artists = artists,
                    playlists = playlists,
                    genres = state.libraryGenres.ifEmpty { existing.genres },
                )
            }
            return
        }
        val store = libraryCatalogStore ?: return
        runCatching {
            when (section) {
                LibrarySection.All -> Unit
                LibrarySection.Albums -> store.saveAlbums(serverId, items.filterIsInstance<Album>())
                LibrarySection.Artists -> store.saveArtists(serverId, items.filterIsInstance<Artist>())
                LibrarySection.Playlists -> store.savePlaylists(serverId, items.filterIsInstance<Playlist>())
            }
        }
    }

    private fun applyLibrarySuccess(
        client: OpenSubsonicClient,
        serverId: String,
        section: LibrarySection,
        transform: (KaoriUiState) -> KaoriUiState,
    ) {
        _state.update { state ->
            if (state.activeServerId != serverId || activeClient !== client) return@update state
            val updated = transform(state)
            updated.copy(
                loadedLibrarySections = state.loadedLibrarySections + section,
                loadingLibrarySections = state.loadingLibrarySections - section,
                libraryLoadErrors = state.libraryLoadErrors - section,
            ).withLocalSearchCatalogMatches()
        }
    }

    private fun bindActiveClient(serverId: String?, refresh: Boolean) {
        cancelDataJobs()
        val hadLoadedPlayback = currentLoadedTrackId != null
        if (hadLoadedPlayback) {
            audioEngine.stop()
        }
        resetPlaybackSession()
        lyricsJob?.cancel()
        lyricsJob = null
        artworkJob?.cancel()
        artworkJob = null
        endedHandled = false
        streamAcceptRangesCache.clear()
        lyricsCache.clear()
        sourceLyricsCache.clear()
        synchronizedBlock(artworkSeedLock) {
            artworkSeedCache.clear()
        }
        previousLoadedAlbumId = null
        lastTrackSameAlbumTransition = false
        lastPlaybackStatus = PlaybackStatus.Idle
        val config = _state.value.servers.firstOrNull { it.id == serverId }
        activeClient = config?.let { clientFactory.create(it) }
        contributorIndex?.updateCoverUrlProvider { id, size -> activeClient?.coverArtUrl(id, size) }
        val boundClient = activeClient
        val restoredSession = if (!asyncStartupHydration && config != null && boundClient != null) {
            loadStoredSession(config.id)
        } else {
            null
        }
        restoredPlaybackPending = restoredSession != null
        val db = database
        val cachedCatalog: LibraryCatalog? = if (!asyncStartupHydration && config != null && boundClient != null) {
            if (db != null) {
                runCatching {
                    KaoriDatabaseMigrator.migrateIfNeeded(
                        database = db,
                        serverId = config.id,
                        libraryCatalogStore = libraryCatalogStore,
                        contributorIndex = contributorIndex,
                    )
                }
                runCatching {
                    val snapshot = db.loadCatalog(config.id) { id, size -> boundClient.coverArtUrl(id, size) }
                    LibraryCatalog(
                        albums = snapshot.albums,
                        artists = snapshot.artists,
                        playlists = snapshot.playlists,
                        genres = snapshot.genres,
                    ).takeUnless { it.isEmpty }
                }.getOrNull()
            } else {
                runCatching {
                    libraryCatalogStore?.load(config.id) { id, size -> boundClient.coverArtUrl(id, size) }
                }.getOrNull()
            }
        } else {
            null
        }
        val initialSearchHistory = if (!asyncStartupHydration && db != null && config != null) {
            runCatching { db.getSearchHistory(config.id) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val initialRecentPlayed = if (!asyncStartupHydration && db != null && config != null && boundClient != null) {
            loadRecentPlayedTracks(db, config.id, boundClient)
        } else {
            emptyList()
        }
        val initialLastPlayedSources = if (!asyncStartupHydration && db != null && config != null) {
            runCatching { db.getLastPlayedLibrarySources(config.id) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val initialLibrarySort = if (!asyncStartupHydration && db != null) {
            loadLibrarySortFromDb(db)
        } else {
            null
        }
        _state.update { state ->
            val restoredQueue = restoredSession?.queue.orEmpty()
            val clearDemoQueue = config != null &&
                state.queue.isNotEmpty() &&
                state.queue.all { track -> KaoriDemoData.tracks.any { it.id == track.id } }
            val queue = when {
                restoredQueue.isNotEmpty() -> restoredQueue
                clearDemoQueue -> emptyList()
                else -> state.queue
            }
            val currentTrackIndex = when {
                queue.isEmpty() -> -1
                restoredQueue.isNotEmpty() -> {
                    restoredSession?.currentTrackIndex?.coerceIn(0, queue.lastIndex) ?: 0
                }
                state.currentTrackIndex !in queue.indices -> 0
                else -> state.currentTrackIndex
            }
            val restoredTrack = restoredSession?.queue?.getOrNull(currentTrackIndex)
            val restoredPosition = restoredSession?.positionMillis?.coerceAtLeast(0L) ?: 0L
            val restoredDuration = restoredTrack
                ?.durationSeconds
                ?.coerceAtLeast(0)
                ?.toLong()
                ?.times(1000L) ?: 0L
            state.copy(
                activeServerId = config?.id,
                queue = queue,
                currentTrackIndex = currentTrackIndex,
                playbackSource = when {
                    restoredQueue.isNotEmpty() -> restoredSession?.playbackSource
                    queue.isEmpty() -> null
                    else -> state.playbackSource
                },
                isPlaying = if (queue.isEmpty() || hadLoadedPlayback || restoredQueue.isNotEmpty()) {
                    false
                } else {
                    state.isPlaying
                },
                queueOpen = if (clearDemoQueue || queue.isEmpty()) false else state.queueOpen,
                connectionTest = ConnectionTestState.Idle,
                homeFeed = HomeFeed(),
                homeLoading = false,
                homeError = null,
                homeErrorIsCredential = false,
                libraryAlbums = cachedCatalog?.albums.orEmpty(),
                libraryArtists = cachedCatalog?.artists.orEmpty(),
                libraryPlaylists = cachedCatalog?.playlists.orEmpty(),
                libraryGenres = cachedCatalog?.genres.orEmpty(),
                librarySort = initialLibrarySort ?: state.librarySort,
                loadedLibrarySections = emptySet(),
                loadingLibrarySections = emptySet(),
                libraryLoadErrors = emptyMap(),
                libraryError = null,
                libraryErrorIsCredential = false,
                searchHistory = initialSearchHistory,
                recentPlayedTracks = initialRecentPlayed,
                lastPlayedLibrarySources = initialLastPlayedSources,
                starredTracks = emptyList(),
                starredLoading = false,
                starredOpen = false,
                cachedTracks = emptyList(),
                cachedOpen = false,
                albumDetailId = null,
                albumDetail = null,
                albumDetailLoading = false,
                albumDetailError = null,
                albumDetailErrorIsCredential = false,
                artistDetailName = null,
                artistDetailId = null,
                artistDetail = null,
                artistDetailLoading = false,
                artistDetailError = null,
                artistDetailErrorIsCredential = false,
                artistCreditWorks = emptyList(),
                playlistDetailId = null,
                playlistDetail = null,
                playlistDetailLoading = false,
                playlistDetailError = null,
                playlistDetailErrorIsCredential = false,
                detailBackStack = emptyList(),
                settingsSection = null,
                searchResult = SearchResult(),
                creditSearchMatches = emptyList(),
                searchAlbumMatches = emptyList(),
                searchArtistMatches = emptyList(),
                searchPlaylistMatches = emptyList(),
                searchSuggestions = emptyList(),
                searchLoading = false,
                searchError = null,
                searchErrorIsCredential = false,
                indexStats = ContributorIndexStats(),
                indexSyncing = false,
                indexSyncProgress = null,
                playback = PlaybackSnapshot(
                    positionMillis = if (restoredQueue.isNotEmpty()) restoredPosition else 0L,
                    durationMillis = if (restoredQueue.isNotEmpty()) restoredDuration else 0L,
                ),
                playbackError = null,
                nowPlayingOpen = false,
                creditsTrack = null,
                trackActionsTrack = null,
                artistPickerTrack = null,
                addToPlaylistTrack = null,
                addToPlaylistSubmitting = false,
                addToPlaylistError = null,
                addToPlaylistErrorIsCredential = false,
                currentLyrics = null,
                richLyrics = null,
                lyricsSourceUsed = null,
                lyricsSourceLoading = null,
                lyricsLoading = false,
                artworkSeedArgb = null,
                serverCapabilities = null,
            )
        }
        if (config != null && boundClient != null) {
            if (asyncStartupHydration) {
                hydrationJob = scope.launch(Dispatchers.IO) {
                    awaitInitialFrame()
                    scrobbleQueue?.reload()
                    if (activeClient !== boundClient) return@launch
                    refreshScrobblePendingCount()
                    launchScrobbleFlush(boundClient, config.id)

                    val asyncSession = loadStoredSession(config.id)
                    if (activeClient !== boundClient) return@launch
                    if (asyncSession != null) {
                        var appliedSession = false
                        _state.update { state ->
                            if (state.queue.isNotEmpty() || currentLoadedTrackId != null) {
                                return@update state
                            }
                            appliedSession = true
                            val index = asyncSession.currentTrackIndex.coerceIn(0, asyncSession.queue.lastIndex)
                            val restoredTrack = asyncSession.queue.getOrNull(index)
                            val restoredDuration = restoredTrack
                                ?.durationSeconds
                                ?.coerceAtLeast(0)
                                ?.toLong()
                                ?.times(1000L) ?: 0L
                            state.copy(
                                queue = asyncSession.queue,
                                currentTrackIndex = index,
                                playbackSource = asyncSession.playbackSource,
                                isPlaying = false,
                                playback = PlaybackSnapshot(
                                    positionMillis = asyncSession.positionMillis.coerceAtLeast(0L),
                                    durationMillis = restoredDuration,
                                ),
                            )
                        }
                        if (appliedSession && currentLoadedTrackId == null && lastPlaybackStatus == PlaybackStatus.Idle) {
                            restoredPlaybackPending = true
                        }
                    }

                    val asyncDb = database
                    if (asyncDb != null) {
                        runCatching {
                            KaoriDatabaseMigrator.migrateIfNeeded(
                                database = asyncDb,
                                serverId = config.id,
                                libraryCatalogStore = libraryCatalogStore,
                                contributorIndex = contributorIndex,
                            )
                        }
                        if (activeClient !== boundClient) return@launch
                    }

                    val asyncCatalog = if (asyncDb != null) {
                        runCatching {
                            val snapshot = asyncDb.loadCatalog(config.id) { id, size ->
                                boundClient.coverArtUrl(id, size)
                            }
                            LibraryCatalog(
                                albums = snapshot.albums,
                                artists = snapshot.artists,
                                playlists = snapshot.playlists,
                                genres = snapshot.genres,
                            ).takeUnless { it.isEmpty }
                        }.getOrNull()
                    } else {
                        runCatching {
                            libraryCatalogStore?.load(config.id) { id, size -> boundClient.coverArtUrl(id, size) }
                        }.getOrNull()
                    }
                    if (activeClient !== boundClient) return@launch
                    if (asyncCatalog != null) {
                        _state.update { state ->
                            if (state.activeServerId != config.id || activeClient !== boundClient) return@update state
                            state.copy(
                                libraryAlbums = if (LibrarySection.Albums !in state.loadedLibrarySections && state.libraryAlbums.isEmpty()) {
                                    asyncCatalog.albums
                                } else {
                                    state.libraryAlbums
                                },
                                libraryArtists = if (LibrarySection.Artists !in state.loadedLibrarySections && state.libraryArtists.isEmpty()) {
                                    asyncCatalog.artists
                                } else {
                                    state.libraryArtists
                                },
                                libraryPlaylists = if (LibrarySection.Playlists !in state.loadedLibrarySections && state.libraryPlaylists.isEmpty()) {
                                    asyncCatalog.playlists
                                } else {
                                    state.libraryPlaylists
                                },
                                libraryGenres = if (state.libraryGenres.isEmpty()) {
                                    asyncCatalog.genres
                                } else {
                                    state.libraryGenres
                                },
                            ).withLocalSearchCatalogMatches()
                        }
                    }

                    if (asyncDb != null) {
                        val savedSort = loadLibrarySortFromDb(asyncDb)
                        val history = runCatching { asyncDb.getSearchHistory(config.id) }.getOrDefault(emptyList())
                        val recentPlayed = loadRecentPlayedTracks(asyncDb, config.id, boundClient)
                        val lastPlayedSources = runCatching {
                            asyncDb.getLastPlayedLibrarySources(config.id)
                        }.getOrDefault(emptyMap())
                        if (activeClient !== boundClient) return@launch
                        _state.update { state ->
                            if (state.activeServerId != config.id || activeClient !== boundClient) return@update state
                            state.copy(
                                librarySort = savedSort ?: state.librarySort,
                                searchHistory = history,
                                recentPlayedTracks = recentPlayed,
                                lastPlayedLibrarySources = lastPlayedSources + state.lastPlayedLibrarySources,
                            ).withSearchSuggestions(state.searchQuery.trim())
                        }
                    }

                    val stats = readIndexStats(config.id)
                    if (activeClient !== boundClient) return@launch
                    if (stats != null) {
                        _state.update { it.copy(indexStats = stats) }
                    }
                    refreshCachedTracks()
                }
            } else {
                refreshIndexStats()
                refreshCachedTracks()
                launchScrobbleFlush(boundClient, config.id)
            }
            serverCapabilitiesJob = scope.launch {
                val result = try {
                    boundClient.testConnection()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (activeClient === boundClient && result is ConnectionTestResult.Success) {
                    _state.update { it.copy(serverCapabilities = result.info) }
                }
            }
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
        hydrationJob?.cancel()
        hydrationJob = null
        homeJob?.cancel()
        homeJob = null
        libraryJobs.values.forEach { it.cancel() }
        libraryJobs.clear()
        albumJob?.cancel()
        albumJob = null
        artistJob?.cancel()
        artistJob = null
        playlistJob?.cancel()
        playlistJob = null
        searchToken++
        searchJob?.cancel()
        searchJob = null
        starredJob?.cancel()
        starredJob = null
        cachedTracksJob?.cancel()
        cachedTracksJob = null
        indexSyncToken++
        indexSyncAuto = false
        indexSyncJob?.cancel()
        indexSyncJob = null
        testConnectionJob?.cancel()
        testConnectionJob = null
        serverCapabilitiesJob?.cancel()
        serverCapabilitiesJob = null
    }

    private fun loadStoredSession(serverId: String): PlaybackSession? {
        val store = playbackSessionStore ?: return null
        val client = activeClient
        store.updateCoverUrlProvider { id, size -> client?.coverArtUrl(id, size) }
        val session = runCatching { store.load(serverId) }.getOrNull() ?: return null
        if (session.queue.isEmpty()) return null
        return session.copy(
            currentTrackIndex = session.currentTrackIndex.coerceIn(0, session.queue.lastIndex),
        )
    }

    private fun persistPlaybackSession(positionMillis: Long? = null) {
        val store = playbackSessionStore ?: return
        val state = _state.value
        val serverId = state.activeServerId?.takeIf { it.isNotBlank() } ?: return
        if (state.queue.isEmpty()) return
        val index = state.currentTrackIndex
        if (index !in state.queue.indices) return
        val session = PlaybackSession(
            activeServerId = serverId,
            queue = state.queue,
            currentTrackIndex = index,
            playbackSource = state.playbackSource,
            positionMillis = positionMillis ?: state.playback.positionMillis,
        )
        runCatching { store.save(session) }
    }

    private fun restorePlaybackSessionOnReconnect(snapshot: PlaybackSnapshot) {
        if (snapshot.status != PlaybackStatus.Playing && snapshot.status != PlaybackStatus.Paused) return
        if (!synchronizedBlock(playbackStateLock) { awaitingPlaybackReconnect && currentLoadedTrackId == null }) return
        val current = _state.value
        val provider = audioEngine as? ReconnectedMediaProvider
        val media = provider?.reconnectedMedia?.value
        if (media == null && (provider != null || current.currentTrack != null)) return
        val serverId = current.activeServerId?.takeIf { it.isNotBlank() }
        val session = serverId?.let { loadStoredSession(it) }
        val savedIndex = session?.let { saved ->
            when {
                media == null || saved.queue[saved.currentTrackIndex].id == media.mediaId -> saved.currentTrackIndex
                else -> saved.queue.indexOfFirst { it.id == media.mediaId }
            }
        } ?: -1
        val savedTrack = session?.queue?.getOrNull(savedIndex)
        val track = savedTrack ?: media?.takeIf { it.mediaId.isNotBlank() }?.let { active ->
            Track(
                id = active.mediaId,
                title = active.title?.trim()?.takeIf { it.isNotEmpty() } ?: "未命名曲目",
                artist = active.artist?.trim().orEmpty(),
                album = active.albumTitle?.trim().orEmpty(),
                durationSeconds = (active.durationMillis.coerceAtLeast(0L) / 1000L).toInt(),
                artworkUrl = active.artworkUri?.trim()?.takeIf { it.isNotEmpty() },
            )
        } ?: return
        val durationMillis = snapshot.durationMillis.takeIf { it > 0L }
            ?: media?.durationMillis?.takeIf { it > 0L }
            ?: track.durationSeconds.coerceAtLeast(0) * 1000L
        val positionMillis = snapshot.positionMillis.coerceAtLeast(0L).let { pos ->
            if (durationMillis > 0L) pos.coerceAtMost(durationMillis) else pos
        }
        val reconnected = LoadedPlayback(track.id, snapshot.volume.coerceIn(0f, 1f))
        synchronizedBlock(playbackStateLock) {
            if (!awaitingPlaybackReconnect || !loadedPlayback.compareAndSet(null, reconnected)) return@synchronizedBlock
            awaitingPlaybackReconnect = false
            previousLoadedAlbumId = track.albumId?.takeIf { it.isNotBlank() }
            _state.update { state ->
                state.copy(
                    queue = session?.queue?.takeIf { savedTrack != null } ?: listOf(track),
                    currentTrackIndex = savedIndex.coerceAtLeast(0),
                    playbackSource = session?.playbackSource?.takeIf { savedTrack != null },
                    playback = snapshot.copy(
                        positionMillis = positionMillis,
                        durationMillis = durationMillis,
                    ),
                    isPlaying = snapshot.status == PlaybackStatus.Playing,
                )
            }
        }
    }

    private fun albumMatchesArtist(album: Album, name: String, id: String?): Boolean {
        if (!id.isNullOrBlank() && (album.artistId == id || album.artists.any { it.id == id })) {
            return true
        }
        val normalized = name.trim().lowercase()
        if (normalized.isEmpty()) return false
        fun matches(value: String?): Boolean {
            val raw = value?.trim().orEmpty()
            if (raw.isEmpty()) return false
            if (raw.lowercase() == normalized) return true
            return raw.split('•', '·', '、').any { it.trim().lowercase() == normalized }
        }
        return matches(album.artist) ||
            matches(album.displayArtist) ||
            album.artists.any { matches(it.name) }
    }

    private fun mergeArtistAlbums(primary: List<Album>, fallback: List<Album>): List<Album> {
        val seen = HashSet<String>()
        val merged = ArrayList<Album>(primary.size + fallback.size)
        (primary + fallback).forEach { album ->
            val key = album.id.takeIf { it.isNotBlank() }
                ?: "name:${album.name.lowercase()}:${album.artist.lowercase()}"
            if (seen.add(key)) merged += album
        }
        return merged
    }

    private fun loadArtistCreditWorks(serverId: String?, name: String): List<CreditMatch> {
        val resolvedServerId = serverId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val client = activeClient
        val db = database
        val raw = if (db != null) {
            runCatching {
                db.findByPerson(resolvedServerId, name)
            }.getOrDefault(emptyList())
                .mapNotNull { hit -> hit.toCreditMatch(client) }
        } else {
            val index = contributorIndex ?: return emptyList()
            runCatching {
                index.findCreditMatchesByPerson(resolvedServerId, name)
            }.getOrDefault(emptyList())
        }
        if (raw.isEmpty()) return emptyList()
        val libraryAlbumCovers = _state.value.libraryAlbums
            .mapNotNull { album ->
                album.artworkUrl?.takeIf { it.isNotBlank() }?.let { album.id to it }
            }
            .toMap()
        val seen = HashSet<String>()
        val result = ArrayList<CreditMatch>(raw.size)
        raw.forEach { match ->
            val track = match.track
            if (track.id.isBlank() || !seen.add(track.id)) return@forEach
            val coverId = track.coverArtId?.takeIf { it.isNotBlank() }
            val artworkUrl = track.artworkUrl?.takeIf { it.isNotBlank() }
                ?: coverId?.let { client?.coverArtUrl(it, 200) }
                ?: track.albumId?.let { libraryAlbumCovers[it] }
            val highResArtworkUrl = track.highResArtworkUrl?.takeIf { it.isNotBlank() }
                ?: coverId?.let { client?.coverArtUrl(it, 1000) }
            val enrichedTrack = if (
                artworkUrl != track.artworkUrl ||
                highResArtworkUrl != track.highResArtworkUrl
            ) {
                track.copy(
                    artworkUrl = artworkUrl,
                    highResArtworkUrl = highResArtworkUrl,
                )
            } else {
                track
            }
            result += match.copy(track = enrichedTrack)
        }
        return result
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
                searchAlbumMatches = state.searchAlbumMatches.map {
                    if (it.id == albumId) it.copy(starred = starred) else it
                },
                albumDetail = state.albumDetail?.let { if (it.id == albumId) it.copy(starred = starred) else it },
            )
        }
    }

    private fun updateTrackStarred(trackId: String, starred: Boolean) {
        _state.update { state ->
            state.copy(
                queue = state.queue.map {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                creditsTrack = state.creditsTrack?.let {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                trackActionsTrack = state.trackActionsTrack?.let {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                artistPickerTrack = state.artistPickerTrack?.let {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                addToPlaylistTrack = state.addToPlaylistTrack?.let {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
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
                playlistDetail = state.playlistDetail?.let { playlist ->
                    playlist.copy(
                        tracks = playlist.tracks.map {
                            if (it.id == trackId) it.copy(starred = starred) else it
                        },
                    )
                },
                creditSearchMatches = state.creditSearchMatches.map { match ->
                    if (match.track.id == trackId) {
                        match.copy(track = match.track.copy(starred = starred))
                    } else {
                        match
                    }
                },
                recentPlayedTracks = state.recentPlayedTracks.map {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                cachedTracks = state.cachedTracks.map {
                    if (it.id == trackId) it.copy(starred = starred) else it
                },
                starredTracks = if (starred) {
                    state.starredTracks.map {
                        if (it.id == trackId) it.copy(starred = true) else it
                    }
                } else {
                    state.starredTracks.filterNot { it.id == trackId }
                },
            )
        }
    }

    private fun findAlbum(albumId: String): Album? {
        val state = _state.value
        return state.albumDetail?.takeIf { it.id == albumId }
            ?: state.homeFeed.recentlyAdded.firstOrNull { it.id == albumId }
            ?: state.homeFeed.frequentlyPlayed.firstOrNull { it.id == albumId }
            ?: state.homeFeed.random.firstOrNull { it.id == albumId }
            ?: state.libraryAlbums.firstOrNull { it.id == albumId }
            ?: state.searchResult.albums.firstOrNull { it.id == albumId }
            ?: state.artistDetail?.albums?.firstOrNull { it.id == albumId }
    }

    private fun findPlaylist(playlistId: String): Playlist? {
        val state = _state.value
        return state.libraryPlaylists.firstOrNull { it.id == playlistId }
            ?: state.playlistDetail?.takeIf { it.id == playlistId }
    }

    private fun readIndexStats(serverId: String): ContributorIndexStats? {
        val db = database
        if (db != null) {
            return runCatching {
                val stats = db.indexStats(serverId)
                ContributorIndexStats(
                    trackCount = stats.trackCount,
                    personCount = stats.personCount,
                    indexedAlbumIds = stats.indexedAlbumIds,
                )
            }.getOrNull()
        }
        val index = contributorIndex ?: return null
        return runCatching { index.stats(serverId) }.getOrNull()
    }

    private fun refreshIndexStats() {
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        val stats = readIndexStats(serverId) ?: return
        _state.update { it.copy(indexStats = stats) }
    }

    private data class PendingLibraryPlayback(
        val requestId: String,
        val serverId: String,
        val source: PlaybackSourceKey,
    )

    private fun confirmLibraryPlayback(snapshot: PlaybackSnapshot) {
        val pending = pendingLibraryPlayback.value ?: return
        if (snapshot.requestId != pending.requestId) return
        if (snapshot.status == PlaybackStatus.Error) {
            pendingLibraryPlayback.compareAndSet(pending, null)
            return
        }
        if (snapshot.status != PlaybackStatus.Playing || !pendingLibraryPlayback.compareAndSet(pending, null)) return
        val playedAt = currentEpochMillis()
        _state.update { state ->
            if (state.activeServerId != pending.serverId) return@update state
            val previous = state.lastPlayedLibrarySources[pending.source] ?: playedAt
            state.copy(
                lastPlayedLibrarySources = state.lastPlayedLibrarySources + (pending.source to maxOf(playedAt, previous)),
            )
        }
        database?.let { db ->
            scope.launch(Dispatchers.IO) {
                runCatching { db.recordLibraryPlayback(pending.serverId, pending.source, playedAt) }
            }
        }
    }

    private suspend fun refreshIndexStatsSuspend() {
        indexStatsMutex.withLock {
            refreshIndexStatsSuspendLocked()
        }
    }

    private suspend fun refreshIndexStatsSuspendLocked() {
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        val stats = readIndexStatsSuspend(serverId) ?: return
        if (_state.value.activeServerId != serverId) return
        _state.update { it.copy(indexStats = stats) }
    }

    private suspend fun readIndexStatsSuspend(serverId: String): ContributorIndexStats? {
        val db = database
        if (db != null) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val stats = db.indexStats(serverId)
                    ContributorIndexStats(
                        trackCount = stats.trackCount,
                        personCount = stats.personCount,
                        indexedAlbumIds = stats.indexedAlbumIds,
                    )
                }.getOrNull()
            }
        }
        val index = contributorIndex ?: return null
        return runCatching { index.stats(serverId) }.getOrNull()
    }

    private fun recordPlayHistory(track: Track) {
        val db = database ?: return
        val serverId = _state.value.activeServerId?.takeIf { it.isNotBlank() } ?: return
        if (track.id.isBlank() || isDemoTrack(track)) return
        val playedAt = currentEpochMillis()
        val trackJson = encodeSanitizedTrackJson(track)
        val client = activeClient
        if (asyncStartupHydration) {
            scope.launch {
                runCatching {
                    db.recordPlayHistory(
                        serverId = serverId,
                        trackJson = trackJson,
                        trackId = track.id,
                        albumId = track.albumId,
                        playedAtMillis = playedAt,
                    )
                }
                if (_state.value.activeServerId != serverId) return@launch
                val recentTracks = loadRecentPlayedTracks(db, serverId, client)
                _state.update {
                    it.copy(
                        recentPlayedTracks = recentTracks,
                    )
                }
            }
        } else {
            runCatching {
                db.recordPlayHistory(
                    serverId = serverId,
                    trackJson = trackJson,
                    trackId = track.id,
                    albumId = track.albumId,
                    playedAtMillis = playedAt,
                )
            }
            val recentTracks = loadRecentPlayedTracks(db, serverId, client)
            _state.update {
                it.copy(
                    recentPlayedTracks = recentTracks,
                )
            }
        }
    }

    private fun loadRecentPlayedTracks(
        db: KaoriDatabase,
        serverId: String,
        client: OpenSubsonicClient?,
    ): List<Track> {
        val rows = runCatching {
            db.getRecentPlayed(serverId, limit = RECENT_PLAYED_FETCH_LIMIT)
        }.getOrDefault(emptyList())
        val seen = HashSet<String>()
        val result = ArrayList<Track>(RECENT_PLAYED_LIMIT)
        for (row in rows) {
            if (!seen.add(row.trackId)) continue
            val decoded = decodeSanitizedTrackJson(row.trackJson) { id, size ->
                client?.coverArtUrl(id, size)
            } ?: continue
            result += decoded
            if (result.size >= RECENT_PLAYED_LIMIT) break
        }
        return result
    }

    private fun loadLibrarySortFromDb(db: KaoriDatabase): LibrarySort? {
        val raw = runCatching { db.getMeta(META_LIBRARY_SORT) }.getOrNull() ?: return null
        return LibrarySort.entries.firstOrNull { it.name == raw }
    }

    private suspend fun refreshPlaylistsAfterMutation(client: OpenSubsonicClient) {
        try {
            val items = client.getPlaylists()
            if (activeClient !== client) return
            indexTracks(_state.value.activeServerId, items.flatMap { it.tracks })
            val updated = _state.updateAndGet { state ->
                if (activeClient !== client) return@updateAndGet state
                val next = if (items.isEmpty() && state.libraryPlaylists.isNotEmpty()) {
                    state.libraryPlaylists
                } else {
                    items
                }
                state.copy(
                    libraryPlaylists = next,
                    loadedLibrarySections = state.loadedLibrarySections + LibrarySection.Playlists,
                    loadingLibrarySections = state.loadingLibrarySections - LibrarySection.Playlists,
                    libraryLoadErrors = state.libraryLoadErrors - LibrarySection.Playlists,
                    libraryError = null,
                    libraryErrorIsCredential = false,
                )
            }
            saveCatalogSection(client, LibrarySection.Playlists, updated.libraryPlaylists)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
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

    private fun isCurrentSearch(
        token: Long,
        query: String,
        client: OpenSubsonicClient,
        serverId: String?,
    ): Boolean = searchToken == token &&
        activeClient === client &&
        _state.value.activeServerId == serverId &&
        _state.value.searchQuery == query

    private fun isCurrentSearch(
        state: KaoriUiState,
        token: Long,
        query: String,
        client: OpenSubsonicClient,
        serverId: String?,
    ): Boolean = searchToken == token &&
        activeClient === client &&
        state.activeServerId == serverId &&
        state.searchQuery == query

    private suspend fun loadLocalTrackMatches(
        serverId: String?,
        query: String,
        client: OpenSubsonicClient,
    ): List<CreditMatch> {
        val resolvedServerId = serverId ?: return emptyList()
        val db = database
        val rawCredits = if (db != null) {
            withContext(Dispatchers.IO) {
                db.searchCredits(resolvedServerId, query, limit = SEARCH_LOCAL_TRACK_LIMIT)
            }.mapNotNull { hit -> hit.toCreditMatch(client) }
        } else {
            contributorIndex?.searchByQuery(resolvedServerId, query).orEmpty()
        }
        val seenIds = HashSet<String>()
        return rawCredits.asSequence()
            .map { match -> match.withClientArtwork(client) }
            .filter { match -> match.track.id.isNotBlank() && seenIds.add(match.track.id) }
            .take(SEARCH_LOCAL_TRACK_LIMIT)
            .toList()
    }

    private fun KaoriUiState.withLocalSearchCatalogMatches(): KaoriUiState {
        val query = searchQuery.trim()
        if (query.isEmpty()) return this
        val remoteAlbumIds = searchResult.albums.mapTo(HashSet()) { it.id }
        val remoteArtistIds = searchResult.artists.mapTo(HashSet()) { it.id }
        return copy(
            searchAlbumMatches = matchSearchAlbums(libraryAlbums, query, SEARCH_LOCAL_ENTITY_LIMIT)
                .filterNot { it.id in remoteAlbumIds },
            searchArtistMatches = matchSearchArtists(libraryArtists, query, SEARCH_LOCAL_ENTITY_LIMIT)
                .filterNot { it.id in remoteArtistIds },
            searchPlaylistMatches = matchSearchPlaylists(libraryPlaylists, query, SEARCH_LOCAL_ENTITY_LIMIT),
        ).withSearchSuggestions(query)
    }

    private fun KaoriUiState.withSearchSuggestions(query: String): KaoriUiState {
        if (query.isEmpty()) return this
        return copy(
            searchSuggestions = buildSearchSuggestions(
                query = query,
                history = searchHistory,
                artists = searchArtistMatches + searchResult.artists,
                albums = searchAlbumMatches + searchResult.albums,
                tracks = searchResult.tracks + creditSearchMatches.map { it.track },
            ),
        )
    }

    private fun CreditMatch.withClientArtwork(client: OpenSubsonicClient): CreditMatch {
        val coverId = track.coverArtId?.takeIf { it.isNotBlank() } ?: return this
        val artworkUrl = client.coverArtUrl(coverId, 200) ?: track.artworkUrl
        val highResArtworkUrl = client.coverArtUrl(coverId, 1000) ?: track.highResArtworkUrl
        if (artworkUrl == track.artworkUrl && highResArtworkUrl == track.highResArtworkUrl) return this
        return copy(
            track = track.copy(
                artworkUrl = artworkUrl,
                highResArtworkUrl = highResArtworkUrl,
            ),
        )
    }

    private fun matchSearchAlbums(albums: List<Album>, query: String, limit: Int): List<Album> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val matches = ArrayList<Album>(minOf(limit, albums.size))
        for (album in albums) {
            if (matches.size >= limit) break
            val matched = album.name.contains(needle, ignoreCase = true) ||
                album.artist.contains(needle, ignoreCase = true) ||
                album.displayArtist?.contains(needle, ignoreCase = true) == true ||
                album.artists.any { it.name.contains(needle, ignoreCase = true) }
            if (matched) matches += album
        }
        return matches
    }

    private fun matchSearchArtists(artists: List<Artist>, query: String, limit: Int): List<Artist> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val matches = ArrayList<Artist>(minOf(limit, artists.size))
        for (artist in artists) {
            if (matches.size >= limit) break
            if (artist.name.contains(needle, ignoreCase = true)) {
                matches += artist
            }
        }
        return matches
    }

    private fun matchSearchPlaylists(playlists: List<Playlist>, query: String, limit: Int): List<Playlist> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val matches = ArrayList<Playlist>(minOf(limit, playlists.size))
        for (playlist in playlists) {
            if (matches.size >= limit) break
            val matched = playlist.name.contains(needle, ignoreCase = true) ||
                playlist.owner?.contains(needle, ignoreCase = true) == true
            if (matched) matches += playlist
        }
        return matches
    }

    private fun buildSearchSuggestions(
        query: String,
        history: List<SearchHistoryEntry>,
        artists: List<Artist>,
        albums: List<Album>,
        tracks: List<Track>,
    ): List<SearchSuggestion> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<SearchSuggestion>(6)

        fun add(raw: String, fromHistory: Boolean) {
            if (result.size >= 6) return
            val text = raw.trim()
            if (text.isEmpty()) return
            if (seen.add(text.lowercase())) {
                result += SearchSuggestion(text = text, fromHistory = fromHistory)
            }
        }

        for (entry in history) {
            if (result.size >= 6) break
            if (entry.query.contains(trimmed, ignoreCase = true)) {
                add(entry.query, fromHistory = true)
            }
        }
        for (artist in artists) {
            if (result.size >= 6) break
            if (artist.name.contains(trimmed, ignoreCase = true)) {
                add(artist.name, fromHistory = false)
            }
        }
        for (album in albums) {
            if (result.size >= 6) break
            if (album.name.contains(trimmed, ignoreCase = true)) {
                add(album.name, fromHistory = false)
            }
        }
        for (track in tracks) {
            if (result.size >= 6) break
            if (track.title.contains(trimmed, ignoreCase = true)) {
                add(track.title, fromHistory = false)
            }
        }
        return result
    }

    private fun persistSettings() {
        val repository = settingsRepository ?: return
        synchronizedBlock(settingsPersistenceLock) {
            val state = _state.value
            repository.save(
                state.playbackPreferences.applyTo(
                    PersistedSettings(
                        appearance = state.appearance.toPersisted(),
                        servers = state.servers,
                        activeServerId = state.activeServerId,
                        libraryGridView = state.libraryGridView,
                    ),
                ),
            )
        }
    }

    private suspend fun indexTracks(serverId: String?, tracks: List<Track>, albumId: String? = null) {
        val resolvedServerId = serverId?.takeIf { it.isNotBlank() } ?: return
        if (tracks.isEmpty()) return
        indexStatsMutex.withLock {
            val db = database
            if (db != null) {
                val now = currentEpochMillis()
                val records = tracks.map { it.toIndexedTrackRecord(indexedAtMillis = now) }
                val upserted = withContext(Dispatchers.IO) {
                    runCatching { db.upsertTracks(resolvedServerId, records) }.isSuccess
                }
                if (upserted && !albumId.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        runCatching { db.markAlbumsIndexed(resolvedServerId, listOf(albumId)) }
                    }
                }
            } else {
                val index = contributorIndex
                if (index != null) {
                    withContext(Dispatchers.IO) {
                        val upserted = runCatching { index.upsertTracks(resolvedServerId, tracks) }.isSuccess
                        if (upserted && !albumId.isNullOrBlank()) {
                            runCatching { index.markAlbumIndexed(resolvedServerId, albumId) }
                        }
                    }
                }
            }
            refreshIndexStatsSuspendLocked()
        }
    }

    private fun generateServerId(): String =
        "srv-${Random.nextLong().toString().replace("-", "")}"

    private fun Throwable.isCredentialError(): Boolean = (this as? SubsonicException)?.isCredentialError == true

    private fun Throwable.userMessage(): String = when (this) {
        is SubsonicException -> message ?: "请求失败"
        else -> message?.takeIf { it.isNotBlank() } ?: "请求失败"
    }

    private companion object {
        const val INDEX_SYNC_CONCURRENCY = 6
        const val INDEX_SYNC_FLUSH_BATCH = 25
        const val INDEX_SYNC_PROGRESS_INTERVAL_MILLIS = 750L
        const val SEARCH_REMOTE_DEBOUNCE_MILLIS = 350L
        const val SEARCH_LOCAL_TRACK_LIMIT = 80
        const val SEARCH_LOCAL_ENTITY_LIMIT = 20
        const val META_LIBRARY_SORT = "library_sort"
        const val RECENT_PLAYED_LIMIT = 40
        const val RECENT_PLAYED_FETCH_LIMIT = 80
    }
}

private fun CreditHitRecord.toCreditMatch(client: OpenSubsonicClient?): CreditMatch? {
    val track = decodeSanitizedTrackJson(json) { id, size ->
        client?.coverArtUrl(id, size)
    } ?: return null
    return CreditMatch(
        track = track,
        matchedRoles = matchedRoles,
    )
}

private fun List<SearchHistoryEntry>.withPrepended(entry: SearchHistoryEntry): List<SearchHistoryEntry> {
    val filtered = filterNot {
        it.query == entry.query && it.itemType == entry.itemType && it.itemId == entry.itemId
    }
    return (listOf(entry) + filtered).take(KaoriDatabase.MAX_SEARCH_HISTORY_PER_SERVER)
}

private fun streamCacheServerId(baseUrl: String): String? {
    val parsed = runCatching { URLBuilder(baseUrl.trim()).build() }.getOrNull() ?: return null
    val scheme = parsed.protocol.name.lowercase()
    if (scheme != "http" && scheme != "https") return null
    val host = parsed.host.lowercase().takeIf { it.isNotBlank() } ?: return null
    val defaultPort = parsed.protocol.defaultPort
    val portSuffix = if (parsed.port != defaultPort) ":${parsed.port}" else ""
    val basePath = parsed.encodedPath.trimEnd('/')
    return "$scheme://$host$portSuffix$basePath/rest/stream"
}
