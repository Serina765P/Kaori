package com.kaori.shared.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class StreamSeekStrategyTest {
    @Test
    fun rangeModeSeeksDirectly() {
        assertEquals(
            SeekAction.Direct(60_000L),
            StreamSeekStrategy.resolveSeek(
                targetMillis = 60_000L,
                durationMillis = 180_000L,
                acceptRanges = true,
            ),
        )
    }

    @Test
    fun timeOffsetModeConvertsToWholeSeconds() {
        assertEquals(
            SeekAction.ReloadWithTimeOffset(
                offsetSeconds = 125,
                displayPositionMillis = 125_999L,
            ),
            StreamSeekStrategy.resolveSeek(
                targetMillis = 125_999L,
                durationMillis = 180_000L,
                acceptRanges = false,
            ),
        )
    }

    @Test
    fun negativeAndOverflowTargetsAreClamped() {
        assertEquals(
            SeekAction.Direct(0L),
            StreamSeekStrategy.resolveSeek(-500L, 180_000L, true),
        )
        assertEquals(
            SeekAction.Direct(180_000L),
            StreamSeekStrategy.resolveSeek(999_000L, 180_000L, true),
        )
        assertEquals(
            SeekAction.ReloadWithTimeOffset(offsetSeconds = 180, displayPositionMillis = 180_000L),
            StreamSeekStrategy.resolveSeek(999_000L, 180_000L, false),
        )
    }

    @Test
    fun unknownDurationKeepsPositiveTarget() {
        assertEquals(
            SeekAction.Direct(5_000L),
            StreamSeekStrategy.resolveSeek(5_000L, 0L, true),
        )
    }
}
