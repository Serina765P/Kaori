package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.LyricLine
import com.kaori.shared.core.model.Lyrics

enum class LyricsSourceKind(val label: String, val shortLabel: String) {
    Server("服务器", "服务器"),
    Netease("网易云音乐", "网易云"),
    Lrclib("LRCLIB", "LRCLIB"),
    LyricsPlus("LyricsPlus", "LyricsPlus"),
    ;

    companion object {
        fun fromName(raw: String): LyricsSourceKind? =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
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

fun RichLyrics.toLyrics(): Lyrics = Lyrics(
    lines = buildList {
        for (line in lines) {
            add(
                LyricLine(
                    startMillis = line.startMillis,
                    endMillis = line.endMillis,
                    text = line.text,
                ),
            )
            if (synced && line.startMillis != null && !line.translation.isNullOrBlank()) {
                add(
                    LyricLine(
                        startMillis = line.startMillis,
                        endMillis = line.endMillis,
                        text = line.translation,
                    ),
                )
            }
        }
    },
    synced = synced,
    language = language,
    offsetMillis = offsetMillis,
)

fun parseLyricsSources(raw: List<String>): List<LyricsSourceKind> {
    val parsed = raw.mapNotNull(LyricsSourceKind::fromName).distinct()
    return parsed.ifEmpty { MultiSourceLyricsResolver.DEFAULT_PRIORITY }
}
