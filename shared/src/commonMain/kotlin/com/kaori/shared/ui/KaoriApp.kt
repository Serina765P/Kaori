package com.kaori.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.compose.LocalPlatformContext
import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.DEFAULT_COVER_DISK_CACHE_BYTES
import com.kaori.shared.core.cache.FALLBACK_AUDIO_CACHE_LIMIT_BYTES
import com.kaori.shared.core.cache.buildKaoriImageLoader
import com.kaori.shared.core.cache.createPlatformAudioCacheFileSystem
import com.kaori.shared.core.data.createPlatformSettingsRepository
import com.kaori.shared.core.data.createScrobbleQueueStorage
import com.kaori.shared.core.db.createPlatformKaoriDatabase
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.index.createContributorIndexStorage
import com.kaori.shared.core.index.createLibraryCatalogStorage
import com.kaori.shared.core.lyrics.LyricsPlusClient
import com.kaori.shared.core.lyrics.NeteaseLyricsClient
import com.kaori.shared.core.network.LrclibClient
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.ScrobbleQueue
import com.kaori.shared.core.playback.createPlaybackSessionStorage
import com.kaori.shared.core.playback.createPlatformAudioPlayerEngine
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.NaviGlassTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

@OptIn(DelicateCoilApi::class)
@Composable
fun KaoriApp(
    initialState: KaoriUiState = KaoriUiState(),
    onResolvedDarkThemeChanged: (Boolean) -> Unit = {},
) {
    val startupFrame = remember { CompletableDeferred<Unit>() }
    LaunchedEffect(startupFrame) {
        withFrameNanos { }
        withFrameNanos { }
        startupFrame.complete(Unit)
    }
    val settingsRepository = remember { createPlatformSettingsRepository() }
    val preloadedSettings = remember(settingsRepository) { settingsRepository.load() }
    val initialCoverCacheLimitBytes = preloadedSettings.coverCacheLimitBytes
        .takeIf { it > 0L } ?: DEFAULT_COVER_DISK_CACHE_BYTES
    remember(initialCoverCacheLimitBytes) {
        runCatching {
            SingletonImageLoader.setSafe { context ->
                buildKaoriImageLoader(context, maxDiskCacheBytes = initialCoverCacheLimitBytes)
            }
        }
    }
    val contributorIndex = remember { ContributorIndex(createContributorIndexStorage()) }
    val libraryCatalogStore = remember { LibraryCatalogStore(createLibraryCatalogStorage()) }
    val database = remember { createPlatformKaoriDatabase() }
    val playbackSessionStore = remember { PlaybackSessionStore(createPlaybackSessionStorage()) }
    val audioEngine = remember { createPlatformAudioPlayerEngine() }
    val scrobbleQueue = remember { ScrobbleQueue(createScrobbleQueueStorage(), loadOnInit = false) }
    val neteaseLyricsClient = remember { NeteaseLyricsClient() }
    val lrclibClient = remember { LrclibClient() }
    val lyricsPlusClient = remember { LyricsPlusClient() }
    val audioCacheManager = remember {
        AudioCacheManager(
            fileSystem = createPlatformAudioCacheFileSystem(),
            maxBytes = FALLBACK_AUDIO_CACHE_LIMIT_BYTES,
            loadOnInit = false,
        )
    }
    val controller = remember(
        initialState,
        settingsRepository,
        preloadedSettings,
        audioEngine,
        scrobbleQueue,
        contributorIndex,
        audioCacheManager,
        libraryCatalogStore,
        database,
        playbackSessionStore,
        neteaseLyricsClient,
        lrclibClient,
        lyricsPlusClient,
    ) {
        KaoriAppController(
            initialState = initialState,
            settingsRepository = settingsRepository,
            audioEngine = audioEngine,
            scrobbleQueue = scrobbleQueue,
            contributorIndex = contributorIndex,
            audioCacheManager = audioCacheManager,
            libraryCatalogStore = libraryCatalogStore,
            playbackSessionStore = playbackSessionStore,
            lrclibClient = lrclibClient,
            preloadedSettings = preloadedSettings,
            database = database,
            neteaseLyricsClient = neteaseLyricsClient,
            lyricsPlusClient = lyricsPlusClient,
            awaitInitialFrame = { startupFrame.await() },
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    DisposableEffect(database) {
        onDispose { database?.close() }
    }
    val state by controller.state.collectAsState()
    val platformContext = LocalPlatformContext.current
    val coverCacheLimitBytes = state.playbackPreferences.effectiveCoverCacheLimitBytes
    LaunchedEffect(coverCacheLimitBytes) {
        startupFrame.await()
        val current = runCatching { SingletonImageLoader.get(platformContext) }.getOrNull()
            ?: return@LaunchedEffect
        val currentLimit = withContext(Dispatchers.IO) { current.diskCache?.maxSize }
        if (currentLimit == coverCacheLimitBytes) return@LaunchedEffect
        runCatching {
            val updated = buildKaoriImageLoader(
                context = platformContext,
                maxDiskCacheBytes = coverCacheLimitBytes,
            )
            current.shutdown()
            SingletonImageLoader.setUnsafe(updated)
        }
    }

    NaviGlassTheme(appearance = state.appearance) {
        val resolved = LocalKaoriResolvedTheme.current
        LaunchedEffect(resolved.darkTheme) {
            onResolvedDarkThemeChanged(resolved.darkTheme)
        }
        KaoriShell(state = state, controller = controller)
    }
}
