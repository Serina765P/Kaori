package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.Lyrics

enum class LyricsSourceKind(val label: String) {
    Server("服务器"),
    Netease("网易云音乐"),
    Lrclib("LRCLIB"),
    LyricsPlus("LyricsPlus"),
}

data class LyricWord(
    val startMillis: Long,
    val endMillis: Long,
    val text: String,
)

data class RichLyricLine(
    val startMillis: Long?,
    val endMillis: Long?,
    val text: String,
    val translation: String? = null,
    val romaji: String? = null,
    val words: List<LyricWord> = emptyList(),
)

data class RichLyrics(
    val source: LyricsSourceKind,
    val lines: List<RichLyricLine>,
    val synced: Boolean,
    val wordSynced: Boolean = false,
    val offsetMillis: Long = 0L,
    val language: String? = null,
)

fun Lyrics.toRichLyrics(source: LyricsSourceKind = LyricsSourceKind.Server): RichLyrics {
    val groups = displayGroups()
    return RichLyrics(
        source = source,
        lines = groups.map { group ->
            RichLyricLine(
                startMillis = group.startMillis,
                endMillis = group.endMillis,
                text = group.primaryText,
                translation = group.secondaryText,
            )
        },
        synced = synced,
        wordSynced = false,
        offsetMillis = offsetMillis,
        language = language,
    )
}
