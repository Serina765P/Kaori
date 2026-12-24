package com.kaori.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.compose.LocalPlatformContext
import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.DEFAULT_COVER_DISK_CACHE_BYTES
import com.kaori.shared.core.cache.buildKaoriImageLoader
import com.kaori.shared.core.cache.createPlatformAudioCacheFileSystem
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.createPlatformSettingsStorage
import com.kaori.shared.core.data.createScrobbleQueueStorage
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.index.createContributorIndexStorage
import com.kaori.shared.core.index.createLibraryCatalogStorage
import com.kaori.shared.core.network.LrclibClient
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.ScrobbleQueue
import com.kaori.shared.core.playback.createPlaybackSessionStorage
import com.kaori.shared.core.playback.createPlatformAudioPlayerEngine
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.NaviGlassTheme

@OptIn(DelicateCoilApi::class)
@Composable
fun KaoriApp(
    initialState: KaoriUiState = KaoriUiState(),
    onResolvedDarkThemeChanged: (Boolean) -> Unit = {},
) {
    val settingsRepository = remember { KaoriSettingsRepository(createPlatformSettingsStorage()) }
    val initialCoverCacheLimitBytes = remember(settingsRepository) {
        settingsRepository.load().coverCacheLimitBytes.takeIf { it > 0L } ?: DEFAULT_COVER_DISK_CACHE_BYTES
    }
    remember(initialCoverCacheLimitBytes) {
        runCatching {
            SingletonImageLoader.setSafe { context ->
                buildKaoriImageLoader(context, maxDiskCacheBytes = initialCoverCacheLimitBytes)
            }
        }
    }
    val contributorIndex = remember { ContributorIndex(createContributorIndexStorage()) }
    val libraryCatalogStore = remember { LibraryCatalogStore(createLibraryCatalogStorage()) }
    val playbackSessionStore = remember { PlaybackSessionStore(createPlaybackSessionStorage()) }
    val audioEngine = remember { createPlatformAudioPlayerEngine() }
    val scrobbleQueue = remember { ScrobbleQueue(createScrobbleQueueStorage()) }
    val lrclibClient = remember { LrclibClient() }
    val audioCacheManager = remember {
        AudioCacheManager(
            fileSystem = createPlatformAudioCacheFileSystem(),
        )
    }
    val controller = remember(
        initialState,
        audioEngine,
        scrobbleQueue,
        contributorIndex,
        audioCacheManager,
        libraryCatalogStore,
        playbackSessionStore,
        lrclibClient,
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
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    val state by controller.state.collectAsState()
    val platformContext = LocalPlatformContext.current
    val coverCacheLimitBytes = state.playbackPreferences.effectiveCoverCacheLimitBytes
    LaunchedEffect(coverCacheLimitBytes) {
        val current = runCatching { SingletonImageLoader.get(platformContext) }.getOrNull()
            ?: return@LaunchedEffect
        if (current.diskCache?.maxSize == coverCacheLimitBytes) return@LaunchedEffect
        runCatching {
            current.shutdown()
            val updated = buildKaoriImageLoader(
                context = platformContext,
                maxDiskCacheBytes = coverCacheLimitBytes,
            )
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
