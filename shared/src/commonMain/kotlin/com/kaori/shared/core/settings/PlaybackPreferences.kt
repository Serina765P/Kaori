package com.kaori.shared.core.settings

import com.kaori.shared.core.data.PersistedAppearance
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.lyrics.LyricsSourceKind
import com.kaori.shared.core.lyrics.parseLyricsSources
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.core.playback.ReplayGainSettings

const val DEFAULT_COVER_CACHE_LIMIT_BYTES: Long = 256L * 1024 * 1024
const val MIN_REPLAY_GAIN_PREAMP_DB: Double = -12.0
const val MAX_REPLAY_GAIN_PREAMP_DB: Double = 12.0
const val MIN_REPLAY_GAIN_FALLBACK_PREAMP_DB: Double = -6.0
const val MAX_REPLAY_GAIN_FALLBACK_PREAMP_DB: Double = 6.0
const val MIN_LYRICS_OFFSET_MILLIS: Long = -2_000L
const val MAX_LYRICS_OFFSET_MILLIS: Long = 2_000L
const val DEFAULT_TRANSCODE_FORMAT: String = ""
val SUPPORTED_TRANSCODE_FORMATS: List<String> = listOf("opus", "mp3", "aac")
val DEFAULT_LYRICS_SOURCES: List<String> = listOf("Server", "Netease", "Lrclib")

enum class LyricsFontScale(
    val persistedValue: String,
    val label: String,
    val fontScale: Float,
) {
    Compact("Compact", "紧凑", 0.88f),
    Standard("Standard", "标准", 1f),
    Large("Large", "大号", 1.18f),
    ;

    companion object {
        fun from(raw: String): LyricsFontScale =
            entries.firstOrNull { it.persistedValue.equals(raw.trim(), ignoreCase = true) }
                ?: Standard
    }
}

enum class LyricsAlignment(
    val persistedValue: String,
    val label: String,
) {
    Start("Start", "左对齐"),
    Center("Center", "居中"),
    ;

    companion object {
        fun from(raw: String): LyricsAlignment =
            entries.firstOrNull { it.persistedValue.equals(raw.trim(), ignoreCase = true) }
                ?: Start
    }
}

data class PlaybackPreferences(
    val replayGainMode: ReplayGainMode = ReplayGainMode.Smart,
    val replayGainPreAmpDb: Double = 0.0,
    val replayGainFallbackPreAmpDb: Double = 0.0,
    val replayGainPreventClipping: Boolean = true,
    val audioCacheLimitBytes: Long = 0L,
    val artworkDynamicColorEnabled: Boolean = true,
    val transcodeMaxBitRate: Int = 0,
    val transcodeFormat: String = DEFAULT_TRANSCODE_FORMAT,
    val scrobbleEnabled: Boolean = true,
    val showLyricsTranslation: Boolean = true,
    val lyricsFontScale: String = LyricsFontScale.Standard.persistedValue,
    val lyricsAlignment: String = LyricsAlignment.Start.persistedValue,
    val lyricsOffsetMillis: Long = 0L,
    val lrclibFallbackEnabled: Boolean = true,
    val japaneseFuriganaEnabled: Boolean = true,
    val repeatJapaneseFurigana: Boolean = true,
    val lyricsPlusEnabled: Boolean = false,
    val preferredLyricsSources: List<String> = DEFAULT_LYRICS_SOURCES,
    val coverCacheLimitBytes: Long = DEFAULT_COVER_CACHE_LIMIT_BYTES,
    val autoSyncLibraryOnStart: Boolean = false,
) {
    val effectiveTranscodeMaxBitRate: Int?
        get() = transcodeMaxBitRate.takeIf { it in SUPPORTED_TRANSCODE_BIT_RATES }

    val effectiveReplayGainPreAmpDb: Double
        get() = replayGainPreAmpDb.coerceIn(MIN_REPLAY_GAIN_PREAMP_DB, MAX_REPLAY_GAIN_PREAMP_DB)

    val effectiveReplayGainFallbackPreAmpDb: Double
        get() = replayGainFallbackPreAmpDb.coerceIn(
            MIN_REPLAY_GAIN_FALLBACK_PREAMP_DB,
            MAX_REPLAY_GAIN_FALLBACK_PREAMP_DB,
        )

    val effectiveTranscodeFormat: String?
        get() = transcodeFormat.trim().lowercase().takeIf { it in SUPPORTED_TRANSCODE_FORMATS }

    val effectiveLyricsOffsetMillis: Long
        get() = lyricsOffsetMillis.coerceIn(MIN_LYRICS_OFFSET_MILLIS, MAX_LYRICS_OFFSET_MILLIS)

    val resolvedLyricsFontScale: LyricsFontScale
        get() = LyricsFontScale.from(lyricsFontScale)

    val resolvedLyricsAlignment: LyricsAlignment
        get() = LyricsAlignment.from(lyricsAlignment)

    val effectiveCoverCacheLimitBytes: Long
        get() = coverCacheLimitBytes.takeIf { it > 0L } ?: DEFAULT_COVER_CACHE_LIMIT_BYTES

    val resolvedPreferredLyricsSources: List<LyricsSourceKind>
        get() = parseLyricsSources(preferredLyricsSources)

    val effectiveLyricsSources: List<LyricsSourceKind>
        get() {
            val base = resolvedPreferredLyricsSources.filter {
                lyricsPlusEnabled || it != LyricsSourceKind.LyricsPlus
            }
            return if (lyricsPlusEnabled && LyricsSourceKind.LyricsPlus !in base) {
                base + LyricsSourceKind.LyricsPlus
            } else {
                base
            }
        }

    fun toReplayGainSettings(
        fallbackPreAmpDb: Double = effectiveReplayGainFallbackPreAmpDb,
    ): ReplayGainSettings = ReplayGainSettings(
        mode = replayGainMode,
        preAmpDb = effectiveReplayGainPreAmpDb,
        fallbackPreAmpDb = fallbackPreAmpDb.coerceIn(
            MIN_REPLAY_GAIN_FALLBACK_PREAMP_DB,
            MAX_REPLAY_GAIN_FALLBACK_PREAMP_DB,
        ),
        preventClipping = replayGainPreventClipping,
    )

    fun applyTo(settings: PersistedSettings): PersistedSettings = settings.copy(
        replayGainMode = replayGainMode.name,
        replayGainPreAmpDb = effectiveReplayGainPreAmpDb,
        replayGainFallbackPreAmpDb = effectiveReplayGainFallbackPreAmpDb,
        replayGainPreventClipping = replayGainPreventClipping,
        audioCacheLimitBytes = audioCacheLimitBytes,
        artworkDynamicColorEnabled = artworkDynamicColorEnabled,
        transcodeMaxBitRate = transcodeMaxBitRate,
        transcodeFormat = effectiveTranscodeFormat.orEmpty(),
        scrobbleEnabled = scrobbleEnabled,
        showLyricsTranslation = showLyricsTranslation,
        lyricsFontScale = resolvedLyricsFontScale.persistedValue,
        lyricsAlignment = resolvedLyricsAlignment.persistedValue,
        lyricsOffsetMillis = effectiveLyricsOffsetMillis,
        lrclibFallbackEnabled = lrclibFallbackEnabled,
        japaneseFuriganaEnabled = japaneseFuriganaEnabled,
        repeatJapaneseFurigana = repeatJapaneseFurigana,
        lyricsPlusEnabled = lyricsPlusEnabled,
        preferredLyricsSources = resolvedPreferredLyricsSources.map { it.name },
        coverCacheLimitBytes = effectiveCoverCacheLimitBytes,
        autoSyncLibraryOnStart = autoSyncLibraryOnStart,
    )

    companion object {
        const val ORIGINAL_TRANSCODE_BIT_RATE = 0
        val SUPPORTED_TRANSCODE_BIT_RATES = setOf(128, 192, 256, 320)

        fun resolveReplayGainMode(raw: String): ReplayGainMode =
            runCatching { ReplayGainMode.valueOf(raw) }.getOrDefault(ReplayGainMode.Smart)
    }
}

fun PersistedSettings.toPlaybackPreferences(): PlaybackPreferences = PlaybackPreferences(
    replayGainMode = PlaybackPreferences.resolveReplayGainMode(replayGainMode),
    replayGainPreAmpDb = replayGainPreAmpDb,
    replayGainFallbackPreAmpDb = replayGainFallbackPreAmpDb,
    replayGainPreventClipping = replayGainPreventClipping,
    audioCacheLimitBytes = audioCacheLimitBytes,
    artworkDynamicColorEnabled = artworkDynamicColorEnabled,
    transcodeMaxBitRate = transcodeMaxBitRate,
    transcodeFormat = transcodeFormat,
    scrobbleEnabled = scrobbleEnabled,
    showLyricsTranslation = showLyricsTranslation,
    lyricsFontScale = lyricsFontScale,
    lyricsAlignment = lyricsAlignment,
    lyricsOffsetMillis = lyricsOffsetMillis,
    lrclibFallbackEnabled = lrclibFallbackEnabled,
    japaneseFuriganaEnabled = japaneseFuriganaEnabled,
    repeatJapaneseFurigana = repeatJapaneseFurigana,
    lyricsPlusEnabled = lyricsPlusEnabled,
    preferredLyricsSources = parseLyricsSources(preferredLyricsSources).map { it.name },
    coverCacheLimitBytes = coverCacheLimitBytes,
    autoSyncLibraryOnStart = autoSyncLibraryOnStart,
)

fun PlaybackPreferences.toPersistedSettings(
    appearance: PersistedAppearance = PersistedAppearance(),
    servers: List<ServerConfig> = emptyList(),
    activeServerId: String? = null,
): PersistedSettings = PersistedSettings(
    appearance = appearance,
    servers = servers,
    activeServerId = activeServerId,
    replayGainMode = replayGainMode.name,
    replayGainPreAmpDb = effectiveReplayGainPreAmpDb,
    replayGainFallbackPreAmpDb = effectiveReplayGainFallbackPreAmpDb,
    replayGainPreventClipping = replayGainPreventClipping,
    audioCacheLimitBytes = audioCacheLimitBytes,
    artworkDynamicColorEnabled = artworkDynamicColorEnabled,
    transcodeMaxBitRate = transcodeMaxBitRate,
    transcodeFormat = effectiveTranscodeFormat.orEmpty(),
    scrobbleEnabled = scrobbleEnabled,
    showLyricsTranslation = showLyricsTranslation,
    lyricsFontScale = resolvedLyricsFontScale.persistedValue,
    lyricsAlignment = resolvedLyricsAlignment.persistedValue,
    lyricsOffsetMillis = effectiveLyricsOffsetMillis,
    lrclibFallbackEnabled = lrclibFallbackEnabled,
    japaneseFuriganaEnabled = japaneseFuriganaEnabled,
    repeatJapaneseFurigana = repeatJapaneseFurigana,
    lyricsPlusEnabled = lyricsPlusEnabled,
    preferredLyricsSources = resolvedPreferredLyricsSources.map { it.name },
    coverCacheLimitBytes = effectiveCoverCacheLimitBytes,
    autoSyncLibraryOnStart = autoSyncLibraryOnStart,
)
