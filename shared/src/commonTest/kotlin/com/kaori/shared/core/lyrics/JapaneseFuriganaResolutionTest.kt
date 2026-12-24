package com.kaori.shared.core.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JapaneseFuriganaResolutionTest {
    @Test
    fun repeatEnabledKeepsEveryOccurrenceForRepeatedSegmentsAndIdenticalLines() {
        val raw = listOf(RubySegment("言葉", "ことば"), RubySegment("言葉", "ことば"))
        val resolved = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉言葉", "言葉言葉"),
            segmentsByText = mapOf("言葉言葉" to raw),
            enabled = true,
            repeat = true,
        )
        assertEquals(listOf(raw, raw), resolved)
    }

    @Test
    fun repeatDisabledKeepsOnlyFirstMatchingSurfaceAndReadingInSong() {
        val raw = listOf(RubySegment("言葉", "ことば"), RubySegment("言葉", "ことば"))
        val resolved = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉言葉", "言葉言葉"),
            segmentsByText = mapOf("言葉言葉" to raw),
            enabled = true,
            repeat = false,
        )
        assertEquals(
            listOf(
                listOf(RubySegment("言葉", "ことば"), RubySegment("言葉", null)),
                listOf(RubySegment("言葉", null), RubySegment("言葉", null)),
            ),
            resolved,
        )
    }

    @Test
    fun repeatDisabledPreservesDifferentReadingsForSameSurface() {
        val segmentsByText = mapOf(
            "明日" to listOf(RubySegment("明日", "あした")),
            "明日へ" to listOf(RubySegment("明日", "あす"), RubySegment("へ", null)),
            "明日へ行く" to listOf(
                RubySegment("明日", "あした"),
                RubySegment("へ", null),
                RubySegment("行く", "いく"),
            ),
        )
        val resolved = resolveJapaneseFuriganaLines(
            lineTexts = listOf("明日", "明日へ", "明日へ行く"),
            segmentsByText = segmentsByText,
            enabled = true,
            repeat = false,
        )
        assertEquals(segmentsByText["明日"], resolved[0])
        assertEquals(segmentsByText["明日へ"], resolved[1])
        assertEquals(
            listOf(RubySegment("明日", null), RubySegment("へ", null), RubySegment("行く", "いく")),
            resolved[2],
        )
    }

    @Test
    fun repeatDisabledDoesNotInventReadingsMissingFromDictionary() {
        val raw = listOf(RubySegment("謎", null), RubySegment("の", null))
        val resolved = resolveJapaneseFuriganaLines(
            lineTexts = listOf("謎の", "謎の"),
            segmentsByText = mapOf("謎の" to raw),
            enabled = true,
            repeat = false,
        )
        assertEquals(listOf(raw, raw), resolved)
        assertTrue(resolved.filterNotNull().flatten().all { it.furigana == null })
    }

    @Test
    fun disabledAndUncachedLinesStayPlain() {
        val resolved = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉", "かな"),
            segmentsByText = mapOf("言葉" to listOf(RubySegment("言葉", "ことば"))),
            enabled = false,
            repeat = true,
        )
        assertEquals(listOf(null, null), resolved)

        val uncached = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉", "かな"),
            segmentsByText = mapOf("言葉" to listOf(RubySegment("言葉", "ことば"))),
            enabled = true,
            repeat = false,
        )
        assertEquals(listOf(listOf(RubySegment("言葉", "ことば")), null), uncached)
    }
}
