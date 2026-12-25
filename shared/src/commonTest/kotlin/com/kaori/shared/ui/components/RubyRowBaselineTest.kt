package com.kaori.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RubyRowBaselineTest {
    @Test
    fun mixedMetricsShareBaselineAndStayInsideRow() {
        assertRowAligned(
            listOf(
                RubyRowItemMetrics(height = 20, baseline = 15),
                RubyRowItemMetrics(height = 40, baseline = 36),
                RubyRowItemMetrics(height = 24, baseline = 17),
            ),
        )
    }

    @Test
    fun tallRubyBlockAndPlainTextShareBaseline() {
        assertRowAligned(
            listOf(
                RubyRowItemMetrics(height = 50, baseline = 44),
                RubyRowItemMetrics(height = 20, baseline = 15),
            ),
        )
    }

    @Test
    fun sameHeightItemsWithDifferentBaselineShareBaselineAndStayInsideRow() {
        assertRowAligned(
            listOf(
                RubyRowItemMetrics(height = 24, baseline = 18),
                RubyRowItemMetrics(height = 24, baseline = 21),
            ),
        )
    }

    @Test
    fun emptyInputReturnsEmptyRow() {
        val row = computeRubyRowVerticalLayout(emptyList())
        assertEquals(0, row.height)
        assertTrue(row.offsets.isEmpty())
    }

    private fun assertRowAligned(items: List<RubyRowItemMetrics>) {
        val row = computeRubyRowVerticalLayout(items)
        assertEquals(items.size, row.offsets.size)
        val sharedBaseline = items.first().baseline + row.offsets.first()
        items.forEachIndexed { index, item ->
            val offset = row.offsets[index]
            assertEquals(sharedBaseline, offset + item.baseline)
            assertTrue(offset >= 0)
            assertTrue(offset + item.height <= row.height)
        }
    }
}
