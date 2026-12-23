package com.kaori.shared.core.playback

import com.kaori.shared.core.model.ReplayGainInfo
import kotlin.math.log10
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReplayGainCalculatorTest {
    private val fullInfo = ReplayGainInfo(
        trackGain = -6.0,
        albumGain = -8.0,
        trackPeak = 0.9,
        albumPeak = 0.85,
    )

    @Test
    fun offModeReturnsUnityGainEvenWithReplayGainInfo() {
        val result = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(
                mode = ReplayGainMode.Off,
                preAmpDb = 5.0,
                fallbackPreAmpDb = 3.0,
            ),
            isSameAlbumTransition = false,
        )

        assertEquals(0.0, result.gainDb)
        assertEquals(1f, result.linearMultiplier)
        assertFalse(result.clippedLimited)
    }

    @Test
    fun trackAndAlbumModesSelectTheirOwnGainAndPeak() {
        val track = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(mode = ReplayGainMode.Track),
            isSameAlbumTransition = true,
        )
        assertEquals(-6.0, track.gainDb, 1e-9)
        assertEquals(10.0.pow(-6.0 / 20.0).toFloat(), track.linearMultiplier, 1e-6f)
        assertFalse(track.clippedLimited)

        val album = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(mode = ReplayGainMode.Album),
            isSameAlbumTransition = false,
        )
        assertEquals(-8.0, album.gainDb, 1e-9)
        assertEquals(10.0.pow(-8.0 / 20.0).toFloat(), album.linearMultiplier, 1e-6f)
        assertFalse(album.clippedLimited)
    }

    @Test
    fun smartModeUsesAlbumGainForSameAlbumAndTrackGainAcrossAlbums() {
        val sameAlbum = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(),
            isSameAlbumTransition = true,
        )
        assertEquals(-8.0, sameAlbum.gainDb, 1e-9)

        val crossAlbum = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(),
            isSameAlbumTransition = false,
        )
        assertEquals(-6.0, crossAlbum.gainDb, 1e-9)
    }

    @Test
    fun availableGroupIsUsedWhenPreferredGroupIsMissing() {
        val albumOnly = fullInfo.copy(trackGain = null, trackPeak = null)
        val trackOnly = fullInfo.copy(albumGain = null, albumPeak = null)

        assertEquals(
            -8.0,
            ReplayGainCalculator.calculate(
                albumOnly,
                ReplayGainSettings(mode = ReplayGainMode.Smart),
                isSameAlbumTransition = false,
            ).gainDb,
            1e-9,
        )
        assertEquals(
            -6.0,
            ReplayGainCalculator.calculate(
                trackOnly,
                ReplayGainSettings(mode = ReplayGainMode.Smart),
                isSameAlbumTransition = true,
            ).gainDb,
            1e-9,
        )
        assertEquals(
            -8.0,
            ReplayGainCalculator.calculate(
                albumOnly,
                ReplayGainSettings(mode = ReplayGainMode.Track),
                isSameAlbumTransition = false,
            ).gainDb,
            1e-9,
        )
        assertEquals(
            -6.0,
            ReplayGainCalculator.calculate(
                trackOnly,
                ReplayGainSettings(mode = ReplayGainMode.Album),
                isSameAlbumTransition = true,
            ).gainDb,
            1e-9,
        )
    }

    @Test
    fun missingGainFallsBackToFallbackGainThenFallbackPreAmp() {
        val fallback = ReplayGainCalculator.calculate(
            ReplayGainInfo(fallbackGain = -4.5),
            ReplayGainSettings(
                mode = ReplayGainMode.Track,
                preAmpDb = 2.0,
                fallbackPreAmpDb = 1.0,
            ),
            isSameAlbumTransition = false,
        )
        assertEquals(-3.5, fallback.gainDb, 1e-9)
        assertFalse(fallback.clippedLimited)

        val emptyInfo = ReplayGainCalculator.calculate(
            ReplayGainInfo(),
            ReplayGainSettings(
                mode = ReplayGainMode.Smart,
                preAmpDb = 5.0,
                fallbackPreAmpDb = 2.5,
                preventClipping = false,
            ),
            isSameAlbumTransition = false,
        )
        assertEquals(2.5, emptyInfo.gainDb, 1e-9)

        val noInfo = ReplayGainCalculator.calculate(
            null,
            ReplayGainSettings(mode = ReplayGainMode.Album, fallbackPreAmpDb = -1.25),
            isSameAlbumTransition = true,
        )
        assertEquals(-1.25, noInfo.gainDb, 1e-9)
        assertEquals(10.0.pow(-1.25 / 20.0).toFloat(), noInfo.linearMultiplier, 1e-6f)
    }

    @Test
    fun preAmpIsAddedToSelectedGainBeforeClipping() {
        val result = ReplayGainCalculator.calculate(
            info = fullInfo,
            settings = ReplayGainSettings(mode = ReplayGainMode.Track, preAmpDb = 1.5),
            isSameAlbumTransition = false,
        )

        assertEquals(-4.5, result.gainDb, 1e-9)
        assertEquals(10.0.pow(-4.5 / 20.0).toFloat(), result.linearMultiplier, 1e-6f)
        assertFalse(result.clippedLimited)
    }

    @Test
    fun preventClippingLimitsUnityExceedingPeak() {
        val peak = 1.061983
        val result = ReplayGainCalculator.calculate(
            info = ReplayGainInfo(trackGain = 0.0, trackPeak = peak),
            settings = ReplayGainSettings(mode = ReplayGainMode.Track, preventClipping = true),
            isSameAlbumTransition = false,
        )
        val expectedGain = -20.0 * log10(peak)

        assertEquals(expectedGain, result.gainDb, 1e-9)
        assertTrue(result.clippedLimited)
        assertEquals(10.0.pow(expectedGain / 20.0).toFloat(), result.linearMultiplier, 1e-6f)
        assertTrue(peak * result.linearMultiplier <= 1.001f)
    }

    @Test
    fun preventClippingAccountsForPositivePreAmpAndCanBeDisabled() {
        val peak = 1.061983
        val info = ReplayGainInfo(trackGain = -2.0, trackPeak = peak)

        val limited = ReplayGainCalculator.calculate(
            info = info,
            settings = ReplayGainSettings(
                mode = ReplayGainMode.Track,
                preAmpDb = 4.0,
                preventClipping = true,
            ),
            isSameAlbumTransition = false,
        )
        assertEquals(-20.0 * log10(peak), limited.gainDb, 1e-9)
        assertTrue(limited.clippedLimited)

        val unlimited = ReplayGainCalculator.calculate(
            info = info,
            settings = ReplayGainSettings(
                mode = ReplayGainMode.Track,
                preAmpDb = 4.0,
                preventClipping = false,
            ),
            isSameAlbumTransition = false,
        )
        assertEquals(2.0, unlimited.gainDb, 1e-9)
        assertFalse(unlimited.clippedLimited)
        assertEquals(10.0.pow(2.0 / 20.0).toFloat(), unlimited.linearMultiplier, 1e-6f)
    }

    @Test
    fun preventClippingUsesThePeakPairedWithSmartSelectedGain() {
        val peak = 1.061983
        val info = ReplayGainInfo(
            trackGain = -6.0,
            albumGain = 0.0,
            trackPeak = 0.2,
            albumPeak = peak,
        )

        val sameAlbum = ReplayGainCalculator.calculate(
            info = info,
            settings = ReplayGainSettings(),
            isSameAlbumTransition = true,
        )
        assertEquals(-20.0 * log10(peak), sameAlbum.gainDb, 1e-9)
        assertTrue(sameAlbum.clippedLimited)

        val crossAlbum = ReplayGainCalculator.calculate(
            info = info,
            settings = ReplayGainSettings(),
            isSameAlbumTransition = false,
        )
        assertEquals(-6.0, crossAlbum.gainDb, 1e-9)
        assertFalse(crossAlbum.clippedLimited)
    }

    @Test
    fun clippingIsSkippedWhenPeakIsMissingNonPositiveOrGainAlreadySafe() {
        val noPeak = ReplayGainCalculator.calculate(
            ReplayGainInfo(trackGain = 1.0),
            ReplayGainSettings(mode = ReplayGainMode.Track),
            isSameAlbumTransition = false,
        )
        assertEquals(1.0, noPeak.gainDb, 1e-9)
        assertFalse(noPeak.clippedLimited)

        val safe = ReplayGainCalculator.calculate(
            ReplayGainInfo(trackGain = -5.0, trackPeak = 1.061983),
            ReplayGainSettings(mode = ReplayGainMode.Track),
            isSameAlbumTransition = false,
        )
        assertEquals(-5.0, safe.gainDb, 1e-9)
        assertFalse(safe.clippedLimited)

        val zeroPeak = ReplayGainCalculator.calculate(
            ReplayGainInfo(trackGain = 2.0, trackPeak = 0.0),
            ReplayGainSettings(mode = ReplayGainMode.Track),
            isSameAlbumTransition = false,
        )
        assertEquals(2.0, zeroPeak.gainDb, 1e-9)
        assertFalse(zeroPeak.clippedLimited)
    }

    @Test
    fun linearMultiplierIsClampedToSupportedRange() {
        val boosted = ReplayGainCalculator.calculate(
            ReplayGainInfo(trackGain = 12.0),
            ReplayGainSettings(mode = ReplayGainMode.Track, preventClipping = false),
            isSameAlbumTransition = false,
        )
        assertEquals(1.5f, boosted.linearMultiplier)

        val heavilyCut = ReplayGainCalculator.calculate(
            ReplayGainInfo(trackGain = -1000.0),
            ReplayGainSettings(mode = ReplayGainMode.Track, preventClipping = false),
            isSameAlbumTransition = false,
        )
        assertTrue(heavilyCut.linearMultiplier in 0f..1.5f)
        assertEquals(0f, heavilyCut.linearMultiplier)
    }
}
