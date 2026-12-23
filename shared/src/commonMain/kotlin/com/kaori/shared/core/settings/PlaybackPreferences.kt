package com.kaori.shared.core.settings

import com.kaori.shared.core.data.PersistedAppearance
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.core.playback.ReplayGainSettings

data class PlaybackPreferences(
    val replayGainMode: ReplayGainMode = ReplayGainMode.Smart,
    val replayGainPreAmpDb: Double = 0.0,
    val replayGainPreventClipping: Boolean = true,
    val audioCacheLimitBytes: Long = 0L,
    val artworkDynamicColorEnabled: Boolean = true,
    val transcodeMaxBitRate: Int = 0,
) {
    val effectiveTranscodeMaxBitRate: Int?
        get() = transcodeMaxBitRate.takeIf { it in SUPPORTED_TRANSCODE_BIT_RATES }

    fun toReplayGainSettings(fallbackPreAmpDb: Double = 0.0): ReplayGainSettings =
        ReplayGainSettings(
            mode = replayGainMode,
            preAmpDb = replayGainPreAmpDb,
            fallbackPreAmpDb = fallbackPreAmpDb,
            preventClipping = replayGainPreventClipping,
        )

    fun applyTo(settings: PersistedSettings): PersistedSettings = settings.copy(
        replayGainMode = replayGainMode.name,
        replayGainPreAmpDb = replayGainPreAmpDb,
        replayGainPreventClipping = replayGainPreventClipping,
        audioCacheLimitBytes = audioCacheLimitBytes,
        artworkDynamicColorEnabled = artworkDynamicColorEnabled,
        transcodeMaxBitRate = transcodeMaxBitRate,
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
    replayGainPreventClipping = replayGainPreventClipping,
    audioCacheLimitBytes = audioCacheLimitBytes,
    artworkDynamicColorEnabled = artworkDynamicColorEnabled,
    transcodeMaxBitRate = transcodeMaxBitRate,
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
    replayGainPreAmpDb = replayGainPreAmpDb,
    replayGainPreventClipping = replayGainPreventClipping,
    audioCacheLimitBytes = audioCacheLimitBytes,
    artworkDynamicColorEnabled = artworkDynamicColorEnabled,
    transcodeMaxBitRate = transcodeMaxBitRate,
)
