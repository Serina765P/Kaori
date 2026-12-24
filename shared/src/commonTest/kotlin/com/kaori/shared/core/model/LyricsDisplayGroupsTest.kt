package com.kaori.shared.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsDisplayGroupsTest {
    @Test
    fun bilingualSameTimestampLinesMergeIntoOneGroupAndHighlightMatches() {
        val lyrics = Lyrics(
            synced = true,
            lines = listOf(
                LyricLine(startMillis = 12_340L, endMillis = 15_000L, text = "焦がれていたいの"),
                LyricLine(startMillis = 12_340L, endMillis = 15_000L, text = "想要一直憧憬着"),
                LyricLine(startMillis = 15_200L, endMillis = 18_000L, text = "届かない声でも"),
                LyricLine(startMillis = 15_200L, endMillis = 18_000L, text = "就算声音无法传达"),
            ),
        )

        val groups = lyrics.displayGroups()

        assertEquals(2, groups.size)
        assertEquals(12_340L, groups[0].startMillis)
        assertEquals(15_000L, groups[0].endMillis)
        assertEquals("焦がれていたいの", groups[0].primaryText)
        assertEquals("想要一直憧憬着", groups[0].secondaryText)
        assertEquals(listOf(0, 1), groups[0].lineIndexes)
        assertEquals(15_200L, groups[1].startMillis)
        assertEquals("届かない声でも", groups[1].primaryText)
        assertEquals("就算声音无法传达", groups[1].secondaryText)
        assertEquals(listOf(2, 3), groups[1].lineIndexes)

        assertEquals(-1, groups.activeGroupIndexAt(12_000L))
        assertEquals(0, groups.activeGroupIndexAt(12_340L))
        assertEquals(0, groups.activeGroupIndexAt(14_999L))
        assertEquals(1, groups.activeGroupIndexAt(15_200L))
        assertEquals(1, groups.activeGroupIndexAt(17_000L))
        assertEquals(0, groups.activeGroupIndexAt(12_000L, offsetMillis = 400L))
        assertEquals(1, groups.activeGroupIndexAt(14_900L, offsetMillis = 400L))
    }

    @Test
    fun toleranceMergesNearbyTimestampsAndSeparatesLargerGaps() {
        val lyrics = Lyrics(
            synced = true,
            lines = listOf(
                LyricLine(startMillis = 1_000L, text = "原文 A"),
                LyricLine(startMillis = 1_250L, text = "翻译 A"),
                LyricLine(startMillis = 1_600L, text = "原文 B"),
                LyricLine(startMillis = 1_900L, text = "原文 C"),
            ),
        )

        val groups = lyrics.displayGroups()
        assertEquals(3, groups.size)
        assertEquals("原文 A", groups[0].primaryText)
        assertEquals("翻译 A", groups[0].secondaryText)
        assertEquals(listOf(0, 1), groups[0].lineIndexes)
        assertEquals("原文 B", groups[1].primaryText)
        assertNull(groups[1].secondaryText)
        assertEquals("原文 C", groups[2].primaryText)

        val strictGroups = lyrics.displayGroups(sameTimeToleranceMillis = 100L)
        assertEquals(4, strictGroups.size)
        assertEquals("翻译 A", strictGroups[1].primaryText)
        assertNull(strictGroups[1].secondaryText)
    }

    @Test
    fun threeOrMoreSameTimestampLinesJoinExtraLinesIntoSecondaryText() {
        val lyrics = Lyrics(
            synced = true,
            lines = listOf(
                LyricLine(startMillis = 5_000L, text = "原文"),
                LyricLine(startMillis = 5_000L, text = "译文一"),
                LyricLine(startMillis = 5_000L, text = "译文二"),
            ),
        )

        val groups = lyrics.displayGroups()

        val group = groups.single()
        assertEquals(5_000L, group.startMillis)
        assertEquals("原文", group.primaryText)
        assertEquals("译文一\n译文二", group.secondaryText)
        assertEquals(listOf(0, 1, 2), group.lineIndexes)
        assertEquals(0, groups.activeGroupIndexAt(5_000L))
    }

    @Test
    fun unsyncedLyricsKeepEachLineAsIndependentGroup() {
        val lyrics = Lyrics(
            synced = false,
            lines = listOf(
                LyricLine(text = "第一行"),
                LyricLine(text = "第二行"),
                LyricLine(text = "第三行"),
            ),
        )

        val groups = lyrics.displayGroups()

        assertEquals(3, groups.size)
        assertEquals(listOf(0, 1, 2), groups.map { it.lineIndexes.single() })
        assertEquals(listOf("第一行", "第二行", "第三行"), groups.map { it.primaryText })
        assertEquals(listOf(null, null, null), groups.map { it.secondaryText })
        assertEquals(-1, groups.activeGroupIndexAt(1_000L))
    }
}
