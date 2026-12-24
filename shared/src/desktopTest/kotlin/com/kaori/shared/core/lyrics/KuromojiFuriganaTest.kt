package com.kaori.shared.core.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KuromojiFuriganaTest {
    @Test
    fun annotatesJapaneseSentenceWithKanjiOnlyFurigana() {
        val sentence = "言葉にならない願いを"
        val segments = annotateJapaneseFurigana(sentence)

        assertEquals(sentence, segments.joinToString("") { it.text })
        assertTrue(
            segments.any { it.text == "言葉" && it.furigana == "ことば" },
            "Expected 言葉 -> ことば in $segments",
        )
        assertTrue(
            segments.any { it.text == "願" && it.furigana == "ねが" },
            "Expected 願 -> ねが in $segments",
        )
        val kanaSegments = segments.filter { !containsKanji(it.text) }
        assertTrue(kanaSegments.isNotEmpty(), "Expected kana segments in $segments")
        assertTrue(
            kanaSegments.all { it.furigana == null },
            "Kana segments should not carry furigana: $kanaSegments",
        )
        assertFalse(
            segments.any { it.text == "願い" && it.furigana != null },
            "Trailing okurigana い should be split from 願: $segments",
        )
    }

    @Test
    fun repeatPolicyUsesDictionarySegmentsForIdenticalLines() {
        val raw = annotateJapaneseFurigana("言葉")
        val repeated = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉", "言葉"),
            segmentsByText = mapOf("言葉" to raw),
            enabled = true,
            repeat = true,
        )
        assertEquals(repeated[0], repeated[1])
        assertTrue(repeated.all { line -> line.orEmpty().any { it.text == "言葉" && it.furigana == "ことば" } })

        val deduplicated = resolveJapaneseFuriganaLines(
            lineTexts = listOf("言葉", "言葉"),
            segmentsByText = mapOf("言葉" to raw),
            enabled = true,
            repeat = false,
        )
        assertTrue(deduplicated[0].orEmpty().any { it.text == "言葉" && it.furigana == "ことば" })
        assertTrue(deduplicated[1].orEmpty().all { it.furigana.isNullOrEmpty() })
        assertEquals(raw.joinToString("") { it.text }, deduplicated[1].orEmpty().joinToString("") { it.text })
    }
}
