package com.kaori.shared.core.data

import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.core.settings.PlaybackPreferences
import com.kaori.shared.core.settings.toPlaybackPreferences
import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsRepositoryTest {
    @Test
    fun settingsRoundTripPersistsAppearanceServersAndActiveServer() {
        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)
        val server = ServerConfig(
            id = "srv-1",
            name = "Home Navidrome",
            baseUrl = "https://music.example.com/",
            authMode = AuthMode.Password,
            username = "demo",
            password = "secret-password",
        )
        val apiKeyServer = ServerConfig(
            id = "srv-2",
            name = "API Key Server",
            baseUrl = "https://api.example.com",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_secret_key",
        )
        val persisted = PersistedSettings(
            appearance = PersistedAppearance(
                themeMode = ThemeMode.Dark.name,
                paletteId = KaoriPaletteId.Sakura.name,
                dynamicColorEnabled = true,
                amoledPureBlack = true,
                glassBottomBarEnabled = false,
                glassPanelsEnabled = false,
            ),
            servers = listOf(server, apiKeyServer),
            activeServerId = "srv-2",
        )

        assertTrue(repository.save(persisted))
        val loaded = repository.load()

        assertEquals(ThemeMode.Dark.name, loaded.appearance.themeMode)
        assertEquals(KaoriPaletteId.Sakura.name, loaded.appearance.paletteId)
        val appearance = loaded.appearance.toAppearance()
        assertEquals(ThemeMode.Dark, appearance.themeMode)
        assertEquals(KaoriPaletteId.Sakura, appearance.paletteId)
        assertTrue(appearance.dynamicColorEnabled)
        assertTrue(appearance.amoledPureBlack)
        assertFalse(appearance.glassBottomBarEnabled)
        assertFalse(appearance.glassPanelsEnabled)

        assertEquals(listOf(server, apiKeyServer), loaded.servers)
        assertEquals("srv-2", loaded.activeServerId)
        assertTrue(storage.read().orEmpty().contains("nds_secret_key"))
        assertFalse(loaded.servers.first().toString().contains("secret-password"))
        assertFalse(loaded.servers.last().toString().contains("nds_secret_key"))
    }

    @Test
    fun corruptStoredJsonFallsBackToDefaults() {
        val storage = InMemorySettingsStorage("{not valid json")
        val loaded = KaoriSettingsRepository(storage).load()

        assertEquals(PersistedSettings(), loaded)
        assertEquals(ThemeMode.System, loaded.appearance.toAppearance().themeMode)
        assertEquals(KaoriPaletteId.Periwinkle, loaded.appearance.toAppearance().paletteId)
        assertTrue(loaded.servers.isEmpty())
    }

    @Test
    fun unknownAppearanceEnumsFallBackSafely() {
        val appearance = PersistedAppearance(
            themeMode = "FutureMode",
            paletteId = "FuturePalette",
            glassBottomBarEnabled = false,
        ).toAppearance()

        assertEquals(ThemeMode.System, appearance.themeMode)
        assertEquals(KaoriPaletteId.Periwinkle, appearance.paletteId)
        assertFalse(appearance.glassBottomBarEnabled)
    }

    @Test
    fun legacySettingsJsonWithoutPlaybackFieldsFallsBackToDefaults() {
        val legacyJson = """
            {
              "appearance": {
                "themeMode": "Dark",
                "paletteId": "Sakura",
                "dynamicColorEnabled": true,
                "amoledPureBlack": false,
                "glassBottomBarEnabled": true,
                "glassPanelsEnabled": false
              },
              "servers": [],
              "activeServerId": null
            }
        """.trimIndent()

        val loaded = KaoriSettingsRepository(InMemorySettingsStorage(legacyJson)).load()

        assertEquals("Dark", loaded.appearance.themeMode)
        assertEquals("Sakura", loaded.appearance.paletteId)
        assertEquals(ReplayGainMode.Smart.name, loaded.replayGainMode)
        assertEquals(0.0, loaded.replayGainPreAmpDb)
        assertTrue(loaded.replayGainPreventClipping)
        assertEquals(0L, loaded.audioCacheLimitBytes)
        assertTrue(loaded.artworkDynamicColorEnabled)
        assertEquals(0, loaded.transcodeMaxBitRate)

        val preferences = loaded.toPlaybackPreferences()
        assertEquals(ReplayGainMode.Smart, preferences.replayGainMode)
        assertEquals(0.0, preferences.replayGainPreAmpDb)
        assertTrue(preferences.replayGainPreventClipping)
        assertEquals(0L, preferences.audioCacheLimitBytes)
        assertTrue(preferences.artworkDynamicColorEnabled)
        assertEquals(null, preferences.effectiveTranscodeMaxBitRate)
        assertTrue(preferences.toReplayGainSettings().preventClipping)
    }

    @Test
    fun wave4bSettingsRoundTripAndLegacyJsonFallBackToDefaults() {
        val legacyJson = """
            {
              "appearance": {
                "themeMode": "System",
                "paletteId": "Periwinkle",
                "dynamicColorEnabled": false,
                "amoledPureBlack": false,
                "glassBottomBarEnabled": true,
                "glassPanelsEnabled": true
              },
              "servers": [],
              "activeServerId": null
            }
        """.trimIndent()
        val legacyLoaded = KaoriSettingsRepository(InMemorySettingsStorage(legacyJson)).load()
        assertEquals(0.0, legacyLoaded.replayGainFallbackPreAmpDb)
        assertEquals("", legacyLoaded.transcodeFormat)
        assertTrue(legacyLoaded.scrobbleEnabled)
        assertTrue(legacyLoaded.showLyricsTranslation)
        assertEquals("Standard", legacyLoaded.lyricsFontScale)
        assertEquals("Start", legacyLoaded.lyricsAlignment)
        assertEquals(0L, legacyLoaded.lyricsOffsetMillis)
        assertTrue(legacyLoaded.lrclibFallbackEnabled)
        assertTrue(legacyLoaded.japaneseFuriganaEnabled)
        assertFalse(legacyLoaded.lyricsPlusEnabled)
        assertEquals(listOf("Server", "Netease", "Lrclib"), legacyLoaded.preferredLyricsSources)
        assertEquals(256L * 1024 * 1024, legacyLoaded.coverCacheLimitBytes)
        assertTrue(legacyLoaded.autoSyncLibraryOnStart)
        assertEquals(0.8f, legacyLoaded.appearance.toAppearance().glassBottomBarWidthFraction)

        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)
        val preferences = PlaybackPreferences(
            replayGainMode = ReplayGainMode.Track,
            replayGainPreAmpDb = 20.0,
            replayGainFallbackPreAmpDb = -9.0,
            transcodeMaxBitRate = 256,
            transcodeFormat = "OPUS",
            scrobbleEnabled = false,
            showLyricsTranslation = false,
            lyricsFontScale = "Large",
            lyricsAlignment = "Center",
            lyricsOffsetMillis = 3_500L,
            lrclibFallbackEnabled = false,
            japaneseFuriganaEnabled = false,
            lyricsPlusEnabled = true,
            preferredLyricsSources = listOf("Netease", "Server", "LyricsPlus"),
            coverCacheLimitBytes = 512L * 1024 * 1024,
            autoSyncLibraryOnStart = true,
        )
        val persisted = preferences.applyTo(
            PersistedSettings(
                appearance = AppearanceSettings(glassBottomBarWidthFraction = 1.5f).toPersisted(),
            ),
        )
        assertTrue(repository.save(persisted))
        val loaded = repository.load()

        assertEquals(12.0, loaded.replayGainPreAmpDb)
        assertEquals(-6.0, loaded.replayGainFallbackPreAmpDb)
        assertEquals("opus", loaded.transcodeFormat)
        assertFalse(loaded.scrobbleEnabled)
        assertFalse(loaded.showLyricsTranslation)
        assertEquals("Large", loaded.lyricsFontScale)
        assertEquals("Center", loaded.lyricsAlignment)
        assertEquals(2_000L, loaded.lyricsOffsetMillis)
        assertFalse(loaded.lrclibFallbackEnabled)
        assertFalse(loaded.japaneseFuriganaEnabled)
        assertTrue(loaded.lyricsPlusEnabled)
        assertEquals(listOf("Netease", "Server", "LyricsPlus"), loaded.preferredLyricsSources)
        assertEquals(512L * 1024 * 1024, loaded.coverCacheLimitBytes)
        assertTrue(loaded.autoSyncLibraryOnStart)
        assertEquals(1f, loaded.appearance.glassBottomBarWidthFraction)
        assertEquals(1f, loaded.appearance.toAppearance().glassBottomBarWidthFraction)

        val restored = loaded.toPlaybackPreferences()
        assertEquals(ReplayGainMode.Track, restored.replayGainMode)
        assertEquals(12.0, restored.effectiveReplayGainPreAmpDb)
        assertEquals(-6.0, restored.effectiveReplayGainFallbackPreAmpDb)
        assertEquals("opus", restored.effectiveTranscodeFormat)
        assertFalse(restored.japaneseFuriganaEnabled)
        assertTrue(restored.lyricsPlusEnabled)
        assertEquals(listOf("Netease", "Server", "LyricsPlus"), restored.preferredLyricsSources)
        assertEquals(512L * 1024 * 1024, restored.effectiveCoverCacheLimitBytes)
        val gainSettings = restored.toReplayGainSettings()
        assertEquals(12.0, gainSettings.preAmpDb)
        assertEquals(-6.0, gainSettings.fallbackPreAmpDb)
    }

    @Test
    fun autoSyncDefaultsToEnabledButExplicitFalseIsRespected() {
        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)

        assertTrue(repository.load().autoSyncLibraryOnStart)
        assertTrue(PlaybackPreferences().autoSyncLibraryOnStart)

        val legacy = """{"servers":[],"activeServerId":null}"""
        assertTrue(
            KaoriSettingsRepository(InMemorySettingsStorage(legacy)).load().autoSyncLibraryOnStart,
        )

        assertTrue(repository.save(PersistedSettings(autoSyncLibraryOnStart = false)))
        assertFalse(repository.load().autoSyncLibraryOnStart)
        assertFalse(repository.load().toPlaybackPreferences().autoSyncLibraryOnStart)
    }

    @Test
    fun playbackPreferencesRoundTripAndInvalidModesFallBackSafely() {
        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)
        val preferences = PlaybackPreferences(
            replayGainMode = ReplayGainMode.Album,
            replayGainPreAmpDb = -2.5,
            replayGainPreventClipping = false,
            audioCacheLimitBytes = 2L * 1024 * 1024 * 1024,
            artworkDynamicColorEnabled = false,
            transcodeMaxBitRate = 256,
        )

        assertTrue(repository.save(preferences.applyTo(PersistedSettings())))
        val loaded = repository.load()

        assertEquals("Album", loaded.replayGainMode)
        assertEquals(-2.5, loaded.replayGainPreAmpDb)
        assertFalse(loaded.replayGainPreventClipping)
        assertEquals(2L * 1024 * 1024 * 1024, loaded.audioCacheLimitBytes)
        assertFalse(loaded.artworkDynamicColorEnabled)
        assertEquals(256, loaded.transcodeMaxBitRate)

        val restored = loaded.toPlaybackPreferences()
        assertEquals(ReplayGainMode.Album, restored.replayGainMode)
        assertEquals(256, restored.effectiveTranscodeMaxBitRate)
        val replayGainSettings = restored.toReplayGainSettings(fallbackPreAmpDb = 1.0)
        assertEquals(ReplayGainMode.Album, replayGainSettings.mode)
        assertEquals(-2.5, replayGainSettings.preAmpDb)
        assertEquals(1.0, replayGainSettings.fallbackPreAmpDb)
        assertFalse(replayGainSettings.preventClipping)

        assertEquals(
            ReplayGainMode.Smart,
            PersistedSettings(replayGainMode = "FutureMode").toPlaybackPreferences().replayGainMode,
        )
        assertEquals(
            null,
            PersistedSettings(transcodeMaxBitRate = 999).toPlaybackPreferences().effectiveTranscodeMaxBitRate,
        )
    }
}
