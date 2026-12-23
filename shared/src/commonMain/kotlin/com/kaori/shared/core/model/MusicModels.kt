package com.kaori.shared.core.model

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val album: String = "",
    val albumId: String? = null,
    val durationSeconds: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val coverArtId: String? = null,
    val artworkUrl: String? = null,
    val suffix: String? = null,
    val bitRate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val sizeBytes: Long? = null,
    val starred: Boolean = false,
    val contentType: String? = null,
) {
    val durationLabel: String
        get() {
            val safe = durationSeconds.coerceAtLeast(0)
            return "${safe / 60}:${(safe % 60).toString().padStart(2, '0')}"
        }

    val subtitle: String
        get() = when {
            artist.isBlank() && album.isBlank() -> ""
            album.isBlank() -> artist
            artist.isBlank() -> album
            else -> "$artist · $album"
        }
}

data class Album(
    val id: String,
    val name: String,
    val artist: String = "",
    val artistId: String? = null,
    val coverArtId: String? = null,
    val artworkUrl: String? = null,
    val songCount: Int = 0,
    val durationSeconds: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val starred: Boolean = false,
    val playCount: Long? = null,
    val created: String? = null,
    val tracks: List<Track> = emptyList(),
) {
    val subtitle: String
        get() = listOfNotNull(
            artist.takeIf { it.isNotBlank() },
            year?.toString(),
        ).joinToString(" · ")

    val durationLabel: String
        get() = formatTotalDuration(durationSeconds)
}

data class Artist(
    val id: String,
    val name: String,
    val albumCount: Int = 0,
    val coverArtId: String? = null,
    val artworkUrl: String? = null,
    val starred: Boolean = false,
    val albums: List<Album> = emptyList(),
)

data class Playlist(
    val id: String,
    val name: String,
    val comment: String? = null,
    val owner: String? = null,
    val songCount: Int = 0,
    val durationSeconds: Int = 0,
    val isPublic: Boolean = false,
    val coverArtId: String? = null,
    val artworkUrl: String? = null,
    val tracks: List<Track> = emptyList(),
) {
    val durationLabel: String
        get() = formatTotalDuration(durationSeconds)
}

data class Genre(
    val name: String,
    val songCount: Int = 0,
    val albumCount: Int = 0,
)

data class LyricLine(
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val text: String,
)

data class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean = false,
    val language: String? = null,
    val displayTitle: String? = null,
    val displayArtist: String? = null,
    val offsetMillis: Long = 0L,
    val structured: Boolean = true,
) {
    val plainText: String
        get() = lines.joinToString("\n") { it.text }
}

data class SearchResult(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

data class HomeFeed(
    val recentlyAdded: List<Album> = emptyList(),
    val frequentlyPlayed: List<Album> = emptyList(),
    val random: List<Album> = emptyList(),
) {
    val isEmpty: Boolean
        get() = recentlyAdded.isEmpty() && frequentlyPlayed.isEmpty() && random.isEmpty()
}

fun formatTotalDuration(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分钟"
        hours > 0 -> "$hours 小时"
        minutes > 0 -> "$minutes 分钟"
        else -> "$safe 秒"
    }
}

fun qualityBadges(tracks: List<Track>): List<String> {
    if (tracks.isEmpty()) return emptyList()
    val formats = tracks.mapNotNull { it.suffix?.trim()?.takeIf(String::isNotBlank)?.uppercase() }.distinct()
    val bitDepth = tracks.mapNotNull { it.bitDepth }.maxOrNull()
    val sampleRate = tracks.mapNotNull { it.sampleRate }.maxOrNull()
    val bitRate = tracks.mapNotNull { it.bitRate }.maxOrNull()
    val channels = tracks.mapNotNull { it.channels }.maxOrNull()
    val lossy = formats.any { it in setOf("MP3", "AAC", "OGG", "OPUS", "WMA") }

    return buildList {
        if (formats.isNotEmpty()) add(formats.take(2).joinToString("/"))
        when {
            bitDepth != null && sampleRate != null -> add("$bitDepth-bit / ${formatSampleRate(sampleRate)}")
            sampleRate != null -> add(formatSampleRate(sampleRate))
            bitDepth != null -> add("$bitDepth-bit")
        }
        if (bitRate != null && (lossy || (bitDepth == null && sampleRate == null))) {
            add("$bitRate kbps")
        }
        if (channels != null) {
            add(
                when (channels) {
                    1 -> "单声道"
                    2 -> "立体声"
                    else -> "$channels 声道"
                },
            )
        }
    }
}

fun formatSampleRate(hertz: Int): String {
    val khz = (hertz / 1000.0).toString().removeSuffix(".0")
    return "$khz kHz"
}
