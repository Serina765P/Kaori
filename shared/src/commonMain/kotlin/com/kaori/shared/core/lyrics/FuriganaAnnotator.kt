package com.kaori.shared.core.lyrics

data class RubySegment(
    val text: String,
    val furigana: String? = null,
)

fun containsKanji(text: String): Boolean = text.any(::isKanjiChar)

fun katakanaToHiragana(text: String): String = buildString(text.length) {
    for (ch in text) {
        append(toHiraganaChar(ch))
    }
}

fun alignKanjiFurigana(surface: String, hiraganaReading: String): List<RubySegment> {
    if (surface.isEmpty()) return emptyList()
    val normalizedReading = katakanaToHiragana(hiraganaReading.trim())
    if (!containsKanji(surface) || normalizedReading.isEmpty() || normalizedReading == "*") {
        return listOf(RubySegment(text = surface))
    }

    var sStart = 0
    var sEnd = surface.length
    var rStart = 0
    var rEnd = normalizedReading.length

    while (
        sStart < sEnd &&
        rStart < rEnd &&
        !isKanjiChar(surface[sStart]) &&
        isKanaChar(surface[sStart]) &&
        toHiraganaChar(surface[sStart]) == normalizedReading[rStart]
    ) {
        sStart++
        rStart++
    }

    while (
        sEnd > sStart &&
        rEnd > rStart &&
        !isKanjiChar(surface[sEnd - 1]) &&
        isKanaChar(surface[sEnd - 1]) &&
        toHiraganaChar(surface[sEnd - 1]) == normalizedReading[rEnd - 1]
    ) {
        sEnd--
        rEnd--
    }

    val stemSurface = surface.substring(sStart, sEnd)
    val stemReading = normalizedReading.substring(rStart, rEnd)
    if (stemSurface.isEmpty() || stemReading.isEmpty() || !containsKanji(stemSurface)) {
        return listOf(RubySegment(text = surface))
    }

    return buildList {
        if (sStart > 0) add(RubySegment(text = surface.substring(0, sStart)))
        add(RubySegment(text = stemSurface, furigana = stemReading))
        if (sEnd < surface.length) add(RubySegment(text = surface.substring(sEnd)))
    }
}

expect fun annotateJapaneseFurigana(text: String): List<RubySegment>

fun resolveJapaneseFuriganaLines(
    lineTexts: List<String>,
    segmentsByText: Map<String, List<RubySegment>>,
    enabled: Boolean,
    repeat: Boolean,
): List<List<RubySegment>?> {
    if (!enabled) return List(lineTexts.size) { null }
    val seenKeys = mutableSetOf<Pair<String, String>>()
    val resolved = ArrayList<List<RubySegment>?>(lineTexts.size)
    for (text in lineTexts) {
        val rawSegments = segmentsByText[text]
        if (rawSegments == null || rawSegments.isEmpty()) {
            resolved += null
            continue
        }
        if (repeat) {
            resolved += rawSegments
            continue
        }
        resolved += rawSegments.map { segment ->
            val reading = segment.furigana
            if (reading.isNullOrEmpty()) {
                segment
            } else {
                val key = segment.text to katakanaToHiragana(reading.trim())
                if (seenKeys.add(key)) segment else RubySegment(text = segment.text)
            }
        }
    }
    return resolved
}

private fun isKanjiChar(ch: Char): Boolean =
    ch.code in 0x4E00..0x9FFF ||
        ch.code in 0x3400..0x4DBF ||
        ch == '々'

private fun isKanaChar(ch: Char): Boolean =
    ch.code in 0x3041..0x3096 ||
        ch.code in 0x30A1..0x30F6 ||
        ch == 'ー'

private fun toHiraganaChar(ch: Char): Char =
    if (ch.code in 0x30A1..0x30F6) (ch.code - 0x60).toChar() else ch
