package com.kaori.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class NowPlayingPullTest {
    @Test
    fun dismissesAfterTheDistanceThresholdAtEitherDensity() {
        assertFalse(shouldDismissNowPlaying(143f, 0f, 800f, 1f))
        assertTrue(shouldDismissNowPlaying(144f, 0f, 800f, 1f))
        assertTrue(shouldDismissNowPlaying(288f, 0f, 1600f, 2f))
    }

    @Test
    fun dismissesAfterADownwardFlingWithEnoughTravel() {
        assertFalse(shouldDismissNowPlaying(21f, 1500f, 800f, 1f))
        assertFalse(shouldDismissNowPlaying(70f, -1500f, 800f, 1f))
        assertTrue(shouldDismissNowPlaying(22f, 1000f, 800f, 1f))
    }

    @Test
    fun leavesUpwardRemainderForThePlayerListAfterUndoingThePull() = runTest {
        val pull = NowPlayingPull(this)

        assertEquals(48f, pull.dragBy(48f, 800f))
        assertEquals(-48f, pull.dragBy(-60f, 800f))
        assertEquals(0f, pull.offsetPx)
    }
}
