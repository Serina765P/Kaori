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
}
