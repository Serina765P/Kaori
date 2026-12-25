package com.kaori.shared.ui.components

import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioInfoSheetTest {
    @Test
    fun buildsOnlyVerifiableSourceFieldsAndTrackAlbumGains() {
        val track = Track(
            id = "t1",
            title = "Track",
            artist = "Artist",
            suffix = " flac ",
            bitRate = 880,
            sampleRate = 96000,
            bitDepth = 24,
            replayGain = ReplayGainInfo(
                trackGain = -7.2,
                albumGain = -8.5,
                trackPeak = 1.061983,
                baseGain = -18.0,
                fallbackGain = -6.25,
            ),
        )

        assertEquals(
            listOf(
                AudioInfoRowData("格式", "FLAC"),
                AudioInfoRowData("码率", "880 kbps"),
                AudioInfoRowData("采样率", "96 kHz"),
                AudioInfoRowData("位深", "24-bit"),
                AudioInfoRowData("回放增益", "曲目 -7.2 dB · 专辑 -8.5 dB"),
            ),
            buildAudioInfoRows(track),
        )
    }

    @Test
    fun omitsMissingFieldsAndUnapprovedReplayGainValues() {
        val track = Track(
            id = "t2",
            title = "Track",
            artist = "Artist",
            suffix = " ",
            bitRate = 0,
            sampleRate = 44100,
            bitDepth = 0,
            replayGain = ReplayGainInfo(baseGain = -18.0, fallbackGain = -6.25),
        )

        assertEquals(
            listOf(AudioInfoRowData("采样率", "44.1 kHz")),
            buildAudioInfoRows(track),
        )
    }

    @Test
    fun hidesReplayGainFieldWhenNoTrackOrAlbumGainExists() {
        val rows = buildAudioInfoRows(
            Track(
                id = "t3",
                title = "Track",
                artist = "Artist",
                replayGain = ReplayGainInfo(trackPeak = 1.2, albumPeak = 0.9),
            ),
        )

        assertTrue(rows.isEmpty())
    }
}
