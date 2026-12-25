package com.kaori.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsFocusMathTest {
    @Test
    fun centeredDeltaAlignsMeasuredTallItemCenterWithViewportCenter() {
        assertEquals(
            -40f,
            centeredLyricScrollDelta(
                itemOffset = 100,
                itemSize = 120,
                viewportStartOffset = -50,
                viewportEndOffset = 450,
            ),
        )
        assertEquals(
            0f,
            centeredLyricScrollDelta(
                itemOffset = 140,
                itemSize = 120,
                viewportStartOffset = 0,
                viewportEndOffset = 400,
            ),
        )
    }

    @Test
    fun centeredDeltaWorksForItemsAboveAndBelowViewportCenter() {
        assertEquals(
            -150f,
            centeredLyricScrollDelta(
                itemOffset = 20,
                itemSize = 60,
                viewportStartOffset = 0,
                viewportEndOffset = 400,
            ),
        )
        assertEquals(
            180f,
            centeredLyricScrollDelta(
                itemOffset = 300,
                itemSize = 160,
                viewportStartOffset = 0,
                viewportEndOffset = 400,
            ),
        )
    }

    @Test
    fun flipOffsetsPreserveVisualPositionAcrossCommitAndRapidRedirects() {
        val accumulator = LyricLineFlipAccumulator()

        accumulator.issueScroll(120f)
        assertEquals(120f, accumulator.visualOffset(4))
        accumulator.fold(setOf(3, 4, 5))
        assertEquals(0f, accumulator.pendingDisplacement)
        assertEquals(120f, accumulator.visualOffset(4))
        assertEquals(120f, accumulator.residual(5))

        accumulator.setResidual(4, 40f)
        accumulator.issueScroll(80f)
        assertEquals(120f, accumulator.visualOffset(4))
        accumulator.fold(setOf(4, 5, 6))
        assertEquals(0f, accumulator.pendingDisplacement)
        assertEquals(120f, accumulator.residual(4))
        assertEquals(200f, accumulator.residual(5))
        assertEquals(80f, accumulator.residual(6))

        accumulator.reset()
        assertEquals(0f, accumulator.visualOffset(4))
        assertEquals(0f, accumulator.visualOffset(5))
        assertEquals(0f, accumulator.visualOffset(6))
    }

    @Test
    fun followSnapsForInitialOffscreenOrLongJumpsButFlipsNearVisibleTargets() {
        assertTrue(shouldSnapLyricLineFollow(5, null, true, 40f, 800f))
        assertTrue(shouldSnapLyricLineFollow(5, 2, false, 40f, 800f))
        assertTrue(shouldSnapLyricLineFollow(6, 2, true, 40f, 800f))
        assertTrue(shouldSnapLyricLineFollow(3, 2, true, 900f, 800f))
        assertFalse(shouldSnapLyricLineFollow(3, 2, true, 120f, 800f))
        assertTrue(shouldSnapLyricLineFollow(3, 2, true, 120f, 800f, existingResidualPx = 690f))
        assertFalse(shouldSnapLyricLineFollow(3, 2, true, 120f, 800f, existingResidualPx = 200f))
    }

    @Test
    fun trailingRowsLagMonotonicallyAndNeverDelayTargetOrPriorRows() {
        assertEquals(0L, lyricLineFollowLagMillis(3, 3))
        assertEquals(0L, lyricLineFollowLagMillis(2, 3))
        assertTrue(lyricLineFollowLagMillis(5, 3) > lyricLineFollowLagMillis(4, 3))
        assertEquals(lyricLineFollowLagMillis(20, 3), lyricLineFollowLagMillis(30, 3))
    }
}
