package com.kaori.shared.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class ArtistRef(
    val id: String = "",
    val name: String,
)

@Serializable
data class Contributor(
    val role: String,
    val name: String,
    val artistId: String? = null,
    val subRole: String? = null,
)

@Serializable
data class ReplayGainInfo(
    val trackGain: Double? = null,
    val albumGain: Double? = null,
    val trackPeak: Double? = null,
    val albumPeak: Double? = null,
    val baseGain: Double? = null,
    val fallbackGain: Double? = null,
)

data class DiscTitle(
    val disc: Int,
    val title: String = "",
    val coverArtId: String? = null,
    val artworkUrl: String? = null,
)

data class CreditGroup(
    val idols: List<ArtistRef> = emptyList(),
    val performers: List<Contributor> = emptyList(),
    val composers: List<Contributor> = emptyList(),
    val lyricists: List<Contributor> = emptyList(),
    val arrangers: List<Contributor> = emptyList(),
    val others: List<Contributor> = emptyList(),
)

data class AlbumDiscSection(
    val discNumber: Int,
    val title: String,
    val artworkUrl: String?,
    val tracks: List<Track>,
)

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
    val displayArtist: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val albumArtists: List<ArtistRef> = emptyList(),
    val contributors: List<Contributor> = emptyList(),
    val displayComposer: String? = null,
    val replayGain: ReplayGainInfo? = null,
    val highResArtworkUrl: String? = null,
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

    val outerArtist: String
        get() = displayArtist?.takeIf { it.isNotBlank() } ?: artist

    fun creditGroups(): CreditGroup {
        val performers = contributors.filter { it.role.equals("performer", ignoreCase = true) }
        val composers = contributors.filter { it.role.equals("composer", ignoreCase = true) }
        val lyricists = contributors.filter { it.role.equals("lyricist", ignoreCase = true) }
        val arrangers = contributors.filter { it.role.equals("arranger", ignoreCase = true) }
        val others = contributors.filter { contributor ->
            !contributor.role.equals("performer", ignoreCase = true) &&
                !contributor.role.equals("composer", ignoreCase = true) &&
                !contributor.role.equals("lyricist", ignoreCase = true) &&
                !contributor.role.equals("arranger", ignoreCase = true)
        }
        val performerNames = performers
            .map { it.name.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val idols = if (artists.isNotEmpty()) {
            artists.filter { it.name.trim().lowercase() !in performerNames }
        } else {
            outerArtist
                .split('•', '·')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { ArtistRef(name = it) }
        }
        return CreditGroup(
            idols = idols,
            performers = performers,
            composers = composers,
            lyricists = lyricists,
            arrangers = arrangers,
            others = others,
        )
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
    val discTitles: List<DiscTitle> = emptyList(),
    val artists: List<ArtistRef> = emptyList(),
    val displayArtist: String? = null,
    val highResArtworkUrl: String? = null,
) {
    val subtitle: String
        get() = listOfNotNull(
            artist.takeIf { it.isNotBlank() },
            year?.toString(),
        ).joinToString(" · ")

    val durationLabel: String
        get() = formatTotalDuration(durationSeconds)

    val isMultiDisc: Boolean
        get() {
            val discs = tracks
                .map { it.discNumber?.takeIf { disc -> disc > 0 } ?: 1 }
                .distinct()
            return discs.size > 1 ||
                tracks.any { (it.discNumber ?: 0) > 1 } ||
                discTitles.size > 1
        }

    fun discSections(): List<AlbumDiscSection> {
        val grouped = tracks.groupBy { it.discNumber?.takeIf { disc -> disc > 0 } ?: 1 }
        return grouped.keys.sorted().map { disc ->
            val discTitle = discTitles.firstOrNull { it.disc == disc }
            AlbumDiscSection(
                discNumber = disc,
                title = discTitle?.title?.takeIf { it.isNotBlank() } ?: "Disc $disc",
                artworkUrl = discTitle?.artworkUrl?.takeIf { it.isNotBlank() } ?: artworkUrl,
                tracks = grouped[disc].orEmpty(),
            )
        }
    }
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
    val changed: String? = null,
    val created: String? = null,
    val readonly: Boolean = false,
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

data class LyricDisplayGroup(
    val startMillis: Long?,
    val endMillis: Long?,
    val primaryText: String,
    val secondaryText: String? = null,
    val lineIndexes: List<Int> = emptyList(),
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

    fun displayGroups(sameTimeToleranceMillis: Long = 250L): List<LyricDisplayGroup> {
        if (lines.isEmpty()) return emptyList()
        if (!synced) {
            return lines.mapIndexed { index, line ->
                LyricDisplayGroup(
                    startMillis = line.startMillis,
                    endMillis = line.endMillis,
                    primaryText = line.text,
                    lineIndexes = listOf(index),
                )
            }
        }
        val tolerance = sameTimeToleranceMillis.coerceAtLeast(0L)
        val groups = ArrayList<LyricDisplayGroup>()
        var index = 0
        while (index < lines.size) {
            val first = lines[index]
            val firstStart = first.startMillis
            val indexes = ArrayList<Int>()
            indexes += index
            var cursor = index + 1
            if (firstStart != null) {
                while (cursor < lines.size) {
                    val nextStart = lines[cursor].startMillis ?: break
                    if (abs(nextStart - firstStart) <= tolerance) {
                        indexes += cursor
                        cursor++
                    } else {
                        break
                    }
                }
            }
            val groupLines = indexes.map { lines[it] }
            val secondary = if (groupLines.size > 1) {
                groupLines.drop(1).joinToString("\n") { it.text }
            } else {
                null
            }
            groups += LyricDisplayGroup(
                startMillis = firstStart,
                endMillis = groupLines.mapNotNull { it.endMillis }.maxOrNull(),
                primaryText = first.text,
                secondaryText = secondary,
                lineIndexes = indexes.toList(),
            )
            index = cursor
        }
        return groups
    }
}

fun List<LyricDisplayGroup>.activeGroupIndexAt(
    positionMillis: Long,
    offsetMillis: Long = 0L,
): Int {
    if (isEmpty()) return -1
    val effective = positionMillis + offsetMillis
    var active = -1
    for (index in indices) {
        val start = this[index].startMillis ?: continue
        if (start <= effective) {
            active = index
        } else if (active >= 0) {
            break
        }
    }
    return active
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
