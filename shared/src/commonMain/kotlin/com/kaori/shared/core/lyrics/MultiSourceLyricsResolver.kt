package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.LrclibClient
import kotlinx.coroutines.CancellationException

class MultiSourceLyricsResolver(
    private val serverLyricsLoader: (suspend (Track) -> Lyrics?)? = null,
    private val neteaseClient: NeteaseLyricsClient? = NeteaseLyricsClient(),
    private val lrclibClient: LrclibClient? = LrclibClient(),
    private val lyricsPlusClient: LyricsPlusClient? = null,
) {
    suspend fun resolve(
        track: Track,
        priority: List<LyricsSourceKind> = DEFAULT_PRIORITY,
    ): RichLyrics? {
        for (source in priority.distinct()) {
            val result = fetchFromSource(track, source)
            if (result != null && result.lines.isNotEmpty()) {
                return result
            }
        }
        return null
    }

    suspend fun fetchFromSource(
        track: Track,
        source: LyricsSourceKind,
    ): RichLyrics? = try {
        when (source) {
            LyricsSourceKind.Server -> serverLyricsLoader?.invoke(track)?.toRichLyrics(LyricsSourceKind.Server)
            LyricsSourceKind.Netease -> neteaseClient?.fetchLyrics(track)
            LyricsSourceKind.Lrclib -> lrclibClient?.fetchLyrics(track)?.toRichLyrics(LyricsSourceKind.Lrclib)
            LyricsSourceKind.LyricsPlus -> lyricsPlusClient?.fetchLyrics(track)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        val DEFAULT_PRIORITY: List<LyricsSourceKind> = listOf(
            LyricsSourceKind.Server,
            LyricsSourceKind.Netease,
            LyricsSourceKind.Lrclib,
        )
    }
}
