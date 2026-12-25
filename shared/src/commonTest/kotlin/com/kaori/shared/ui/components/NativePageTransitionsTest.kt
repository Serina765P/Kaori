package com.kaori.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativePageTransitionsTest {
    @Test
    fun fadeForwardsMovesBetweenOffsetStartAndRestState() {
        val start = computeFadeForwardsForeground(0f, 1000f)
        assertTrue(start.translationX > 0f)
        assertEquals(0f, start.alpha)

        val mid = computeFadeForwardsForeground(0.5f, 1000f)
        assertTrue(mid.translationX > 0f)
        assertTrue(mid.translationX < start.translationX)

        val end = computeFadeForwardsForeground(1f, 1000f)
        assertEquals(0f, end.translationX)
        assertEquals(1f, end.alpha)

        val backgroundStart = computeFadeForwardsBackground(0f, 1000f, false)
        assertTrue(backgroundStart.translationX == 0f)
        assertEquals(0f, backgroundStart.scrimAlpha)
        val backgroundEnd = computeFadeForwardsBackground(1f, 1000f, false)
        assertTrue(backgroundEnd.translationX < 0f)
        assertTrue(backgroundEnd.scrimAlpha > 0f)
    }

    @Test
    fun predictiveBackCommitContinuesExactlyFromReleaseSnapshots() {
        for (startDrag in listOf(0.15f, 0.42f, 0.85f)) {
            val drag = computePredictiveBackForegroundDrag(
                dragProgress = startDrag,
                swipeEdge = KaoriSwipeEdgeLeft,
                touchDeltaY = 80f,
                widthPx = 420f,
                heightPx = 900f,
                marginPx = 8f,
                maxCornerRadiusPx = 32f,
            )
            val commitStart = computePredictiveBackForegroundCommit(
                commitProgress = 0f,
                startDragProgress = startDrag,
                swipeEdge = KaoriSwipeEdgeLeft,
                startTouchDeltaY = 80f,
                widthPx = 420f,
                heightPx = 900f,
                marginPx = 8f,
                maxCornerRadiusPx = 32f,
            )
            assertEquals(drag, commitStart)

            val backgroundDrag = computePredictiveBackBackgroundDrag(startDrag)
            assertEquals(
                backgroundDrag,
                computePredictiveBackBackgroundCommit(
                    commitProgress = 0f,
                    startDragProgress = startDrag,
                ),
            )
        }

        val commitEnd = computePredictiveBackForegroundCommit(
            commitProgress = 1f,
            startDragProgress = 0.42f,
            swipeEdge = KaoriSwipeEdgeLeft,
            startTouchDeltaY = 80f,
            widthPx = 420f,
            heightPx = 900f,
            marginPx = 8f,
            maxCornerRadiusPx = 32f,
        )
        assertEquals(0f, commitEnd.alpha)
        assertEquals(1f, commitEnd.scale)
        assertEquals(0f, commitEnd.cornerRadiusPx)

        val backgroundEnd = computePredictiveBackBackgroundCommit(1f, 0.42f)
        assertEquals(1f, backgroundEnd.scale)
        assertEquals(0f, backgroundEnd.scrimAlpha)
    }

    @Test
    fun predictiveBackDragKeepsEdgeSymmetryAndCancelContinuity() {
        val left = computePredictiveBackForegroundDrag(0.5f, KaoriSwipeEdgeLeft, 0f, 800f, 600f, 8f, 32f)
        val right = computePredictiveBackForegroundDrag(0.5f, KaoriSwipeEdgeRight, 0f, 800f, 600f, 8f, 32f)
        assertEquals(left.translationX, -right.translationX)
        assertEquals(left.scale, right.scale)
        assertEquals(left.cornerRadiusPx, right.cornerRadiusPx)

        val cancelled = computePredictiveBackForegroundDrag(0f, KaoriSwipeEdgeLeft, 0f, 800f, 600f, 8f, 32f)
        assertEquals(0f, cancelled.translationX)
        assertEquals(0f, cancelled.translationY)
        assertEquals(1f, cancelled.scale)
        assertEquals(0f, cancelled.cornerRadiusPx)
    }
}
