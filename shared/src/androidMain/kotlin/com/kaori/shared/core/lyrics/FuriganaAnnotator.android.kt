package com.kaori.shared.core.lyrics

import com.atilika.kuromoji.ipadic.Tokenizer

private object AndroidKuromojiHolder {
    private val lock = Any()

    @Volatile
    private var tokenizer: Tokenizer? = null

    @Volatile
    private var failed: Boolean = false

    fun getOrNull(): Tokenizer? {
        tokenizer?.let { return it }
        if (failed) return null
        return synchronized(lock) {
            tokenizer?.let { return it }
            if (failed) return null
            try {
                Tokenizer().also { tokenizer = it }
            } catch (_: Throwable) {
                failed = true
                null
            }
        }
    }
}

actual fun annotateJapaneseFurigana(text: String): List<RubySegment> {
    if (text.isEmpty()) return emptyList()
    if (!containsKanji(text)) return listOf(RubySegment(text))
    val tokenizer = AndroidKuromojiHolder.getOrNull() ?: return listOf(RubySegment(text))
    return try {
        val tokens = tokenizer.tokenize(text)
        if (tokens.isEmpty()) return listOf(RubySegment(text))
        buildList {
            for (token in tokens) {
                val surface = token.surface ?: continue
                if (surface.isEmpty()) continue
                val reading = token.reading
                if (!containsKanji(surface) || reading.isNullOrBlank() || reading == "*") {
                    add(RubySegment(surface))
                } else {
                    addAll(alignKanjiFurigana(surface, katakanaToHiragana(reading)))
                }
            }
        }.ifEmpty { listOf(RubySegment(text)) }
    } catch (_: Throwable) {
        listOf(RubySegment(text))
    }
}
