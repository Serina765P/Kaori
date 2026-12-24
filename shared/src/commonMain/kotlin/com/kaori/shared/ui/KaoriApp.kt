package com.kaori.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import coil3.SingletonImageLoader
import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.buildKaoriImageLoader
import com.kaori.shared.core.cache.createPlatformAudioCacheFileSystem
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.createPlatformSettingsStorage
import com.kaori.shared.core.data.createScrobbleQueueStorage
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.index.createContributorIndexStorage
import com.kaori.shared.core.index.createLibraryCatalogStorage
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.ScrobbleQueue
import com.kaori.shared.core.playback.createPlaybackSessionStorage
import com.kaori.shared.core.playback.createPlatformAudioPlayerEngine
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.NaviGlassTheme

@Composable
fun KaoriApp(
    initialState: KaoriUiState = KaoriUiState(),
    onResolvedDarkThemeChanged: (Boolean) -> Unit = {},
) {
    remember {
        runCatching {
            SingletonImageLoader.setSafe { context -> buildKaoriImageLoader(context) }
        }
    }
    val settingsRepository = remember { KaoriSettingsRepository(createPlatformSettingsStorage()) }
    val contributorIndex = remember { ContributorIndex(createContributorIndexStorage()) }
    val libraryCatalogStore = remember { LibraryCatalogStore(createLibraryCatalogStorage()) }
    val playbackSessionStore = remember { PlaybackSessionStore(createPlaybackSessionStorage()) }
    val audioEngine = remember { createPlatformAudioPlayerEngine() }
    val scrobbleQueue = remember { ScrobbleQueue(createScrobbleQueueStorage()) }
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
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    val state by controller.state.collectAsState()

    NaviGlassTheme(appearance = state.appearance) {
        val resolved = LocalKaoriResolvedTheme.current
        LaunchedEffect(resolved.darkTheme) {
            onResolvedDarkThemeChanged(resolved.darkTheme)
        }
        KaoriShell(state = state, controller = controller)
    }
}
