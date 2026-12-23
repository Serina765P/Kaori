package com.kaori.shared.core.playback

import com.kaori.shared.core.model.ReplayGainInfo
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

enum class ReplayGainMode {
    Off,
    Track,
    Album,
    Smart,
}

data class ReplayGainSettings(
    val mode: ReplayGainMode = ReplayGainMode.Smart,
    val preAmpDb: Double = 0.0,
    val fallbackPreAmpDb: Double = 0.0,
    val preventClipping: Boolean = true,
)

data class ReplayGainResult(
    val gainDb: Double,
    val linearMultiplier: Float,
    val clippedLimited: Boolean,
)

object ReplayGainCalculator {
    private const val MAX_LINEAR_MULTIPLIER = 1.5

    fun calculate(
        info: ReplayGainInfo?,
        settings: ReplayGainSettings,
        isSameAlbumTransition: Boolean,
    ): ReplayGainResult {
        if (settings.mode == ReplayGainMode.Off) {
            return ReplayGainResult(
                gainDb = 0.0,
                linearMultiplier = 1f,
                clippedLimited = false,
            )
        }

        val candidates = when (settings.mode) {
            ReplayGainMode.Track -> listOf(
                GainCandidate(info?.trackGain, info?.trackPeak),
                GainCandidate(info?.albumGain, info?.albumPeak),
            )
            ReplayGainMode.Album -> listOf(
                GainCandidate(info?.albumGain, info?.albumPeak),
                GainCandidate(info?.trackGain, info?.trackPeak),
            )
            ReplayGainMode.Smart -> if (isSameAlbumTransition) {
                listOf(
                    GainCandidate(info?.albumGain, info?.albumPeak),
                    GainCandidate(info?.trackGain, info?.trackPeak),
                )
            } else {
                listOf(
                    GainCandidate(info?.trackGain, info?.trackPeak),
                    GainCandidate(info?.albumGain, info?.albumPeak),
                )
            }
            ReplayGainMode.Off -> emptyList()
        }

        val selected = candidates.firstOrNull { it.gain != null }
        val selectedGain = selected?.gain
        val fallbackGain = info?.fallbackGain
        var gainDb: Double
        val peak: Double?
        if (selectedGain != null) {
            gainDb = selectedGain + settings.preAmpDb
            peak = selected.peak
        } else if (fallbackGain != null) {
            gainDb = fallbackGain + settings.fallbackPreAmpDb
            peak = null
        } else {
            gainDb = settings.fallbackPreAmpDb
            peak = null
        }

        var clippedLimited = false
        if (settings.preventClipping && peak != null && peak > 0.0) {
            val effectivePeak = peak * 10.0.pow(gainDb / 20.0)
            if (effectivePeak > 1.0) {
                gainDb = min(gainDb, -20.0 * log10(peak))
                clippedLimited = true
            }
        }

        val linearMultiplier = 10.0
            .pow(gainDb / 20.0)
            .coerceIn(0.0, MAX_LINEAR_MULTIPLIER)
            .toFloat()

        return ReplayGainResult(
            gainDb = gainDb,
            linearMultiplier = linearMultiplier,
            clippedLimited = clippedLimited,
        )
    }

    private data class GainCandidate(
        val gain: Double?,
        val peak: Double?,
    )
}
