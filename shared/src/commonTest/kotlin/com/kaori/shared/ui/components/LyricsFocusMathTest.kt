package com.kaori.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
