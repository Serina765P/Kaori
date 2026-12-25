package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.LyricLine
import com.kaori.shared.core.model.Lyrics
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NeteaseLyricsParserTest {
    @Test
    fun parsesYrcWordByWordLinesAndIgnoresMetadataLines() {
        val raw = """
            {"t":0,"c":[{"tx":"作词: "},{"tx":"Tester"}]}
            [12340,2660](12340,500,0)Hel(12840,600,0)lo (13440,800,0)(yeah)!
            [16000,1200](16000,400,0)言(16400,800,0)葉
            [18000,500](18000,500,0)   
        """.trimIndent()

        val lines = parseYrcLines(raw)

        assertEquals(2, lines.size)
        assertEquals(12_340L, lines[0].startMillis)
        assertEquals(15_000L, lines[0].endMillis)
        assertEquals("Hello (yeah)!", lines[0].text)
        assertEquals(
            listOf(
                LyricWord(12_340L, 12_840L, "Hel"),
                LyricWord(12_840L, 13_440L, "lo "),
                LyricWord(13_440L, 14_240L, "(yeah)!"),
            ),
            lines[0].words,
        )
        assertEquals("言葉", lines[1].text)
        assertEquals(2, lines[1].words.size)
    }

    @Test
    fun alignsTlyricAndRomalrcWithinTolerance() {
        val payload = NeteaseLyricResponse(
            code = 200,
            lrc = NeteaseLyricBody(
                lyric = """
                    [00:10.000]言葉にならない
                    [00:14.000]願いを
                    [00:20.000]Unmatched line
                """.trimIndent(),
            ),
            tlyric = NeteaseLyricBody(
                lyric = """
                    [00:10.220]无法言喻
                    [00:13.700]的心愿
                    [00:20.600]Too far translation
                """.trimIndent(),
            ),
            romalrc = NeteaseLyricBody(
                lyric = """
                    [00:09.850]kotoba ni naranai
                    [00:14.400]negai wo
                    [00:20.000]//
                """.trimIndent(),
            ),
        )

        val rich = assertNotNull(parseNeteaseLyricsPayload(payload))
        assertEquals(LyricsSourceKind.Netease, rich.source)
        assertTrue(rich.synced)
        assertFalse(rich.wordSynced)
        assertEquals(3, rich.lines.size)

        assertEquals("言葉にならない", rich.lines[0].text)
        assertEquals("无法言喻", rich.lines[0].translation)
        assertEquals("kotoba ni naranai", rich.lines[0].romaji)

        assertEquals("願いを", rich.lines[1].text)
        assertEquals("的心愿", rich.lines[1].translation)
        assertEquals("negai wo", rich.lines[1].romaji)

        assertEquals("Unmatched line", rich.lines[2].text)
        assertNull(rich.lines[2].translation)
        assertNull(rich.lines[2].romaji)
    }

    @Test
    fun prefersCloserOverlayWhenAdjacentLinesOverlapTolerance() {
        val base = listOf(
            RichLyricLine(startMillis = 1_000L, endMillis = null, text = "A"),
            RichLyricLine(startMillis = 1_350L, endMillis = null, text = "B"),
        )
        val overlays = listOf(
            LyricLine(startMillis = 1_060L, text = "transA"),
            LyricLine(startMillis = 1_340L, text = "transB"),
        )

        assertEquals(listOf("transA", "transB"), alignTimedOverlays(base, overlays))
    }

    @Test
    fun picksBestSongByNormalizedTitleArtistAndDurationWithinEightSeconds() {
        val songs = listOf(
            NeteaseSong(
                id = 1L,
                name = "Blue Hour",
                duration = 250_000L,
                artists = listOf(NeteaseArtist(name = "Lumen Ensemble")),
            ),
            NeteaseSong(
                id = 2L,
                name = "Blue Hour (Remastered)",
                duration = 242_000L,
                artists = listOf(NeteaseArtist(name = "Lumen Ensemble")),
            ),
            NeteaseSong(
                id = 3L,
                name = "Blue Hour",
                duration = 239_000L,
                artists = listOf(NeteaseArtist(name = "Lumen Ensemble")),
            ),
            NeteaseSong(
                id = 4L,
                name = "Blue Hour",
                duration = 240_000L,
                artists = listOf(NeteaseArtist(name = "Other Band")),
            ),
        )

        val picked = assertNotNull(
            pickBestNeteaseSong(
                songs = songs,
                artist = "Lumen Ensemble",
                title = "Blue Hour",
                durationSeconds = 240,
            ),
        )
        assertEquals(3L, picked.id)

        val outOfRange = pickBestNeteaseSong(
            songs = listOf(
                NeteaseSong(
                    id = 99L,
                    name = "Blue Hour",
                    duration = 249_000L,
                    artists = listOf(NeteaseArtist(name = "Lumen Ensemble")),
                ),
            ),
            artist = "Lumen Ensemble",
            title = "Blue Hour",
            durationSeconds = 240,
        )
        assertNull(outOfRange)
    }

    @Test
    fun clientSendsRefererHeaderAndPrefersYrcWithTranslations() = runTest {
        var refererHeader: String? = null
        var userAgentHeader: String? = null
        val engine = MockEngine { request ->
            refererHeader = request.headers["Referer"]
            userAgentHeader = request.headers["User-Agent"]
            when (request.url.encodedPath) {
                "/api/search/get/web" -> respond(
                    content = """
                        {
                          "code": 200,
                          "result": {
                            "songs": [
                              {
                                "id": 42,
                                "name": "Blue Hour",
                                "duration": 200000,
                                "artists": [{ "id": 1, "name": "Lumen" }]
                              }
                            ]
                          }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                "/api/song/lyric/v1" -> respond(
                    content = """
                        {
                          "code": 200,
                          "yrc": { "lyric": "[1000,2000](1000,1000,0)言(2000,1000,0)葉" },
                          "tlyric": { "lyric": "[00:01.100]言语" },
                          "romalrc": { "lyric": "[00:00.900]kotoba" }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val rich = assertNotNull(client.fetchLyrics(artist = "Lumen", title = "Blue Hour", durationSeconds = 200))

        assertEquals(NeteaseLyricsClient.REFERER, refererHeader)
        assertNotNull(userAgentHeader)
        assertTrue(rich.synced)
        assertTrue(rich.wordSynced)
        assertEquals("言葉", rich.lines.single().text)
        assertEquals("言语", rich.lines.single().translation)
        assertEquals("kotoba", rich.lines.single().romaji)
        assertEquals(2, rich.lines.single().words.size)
    }

    @Test
    fun lyricsToRichLyricsPreservesBilingualPairs() {
        val lyrics = Lyrics(
            synced = true,
            language = "ja",
            lines = listOf(
                LyricLine(startMillis = 5_000L, endMillis = 8_000L, text = "夜空"),
                LyricLine(startMillis = 5_000L, endMillis = 8_000L, text = "夜空（译）"),
            ),
        )

        val rich = lyrics.toRichLyrics()
        assertEquals(LyricsSourceKind.Server, rich.source)
        assertEquals("ja", rich.language)
        assertTrue(rich.synced)
        assertFalse(rich.wordSynced)
        assertEquals("夜空", rich.lines.single().text)
        assertEquals("夜空（译）", rich.lines.single().translation)
    }

    @Test
    fun furiganaHelpersConvertKatakanaAndTrimOkurigana() {
        assertEquals("ことば", katakanaToHiragana("コトバ"))
        assertEquals("たべる", katakanaToHiragana("タベル"))
        assertEquals("けーき", katakanaToHiragana("ケーキ"))
        assertTrue(containsKanji("言葉"))
        assertTrue(containsKanji("人々"))
        assertFalse(containsKanji("ありがとう"))

        assertEquals(
            listOf(RubySegment("食", "た"), RubySegment("べる", null)),
            alignKanjiFurigana("食べる", "たべる"),
        )
        assertEquals(
            listOf(RubySegment("言葉", "ことば")),
            alignKanjiFurigana("言葉", "ことば"),
        )
        assertEquals(
            listOf(RubySegment("お", null), RubySegment("届", "とど"), RubySegment("け", null)),
            alignKanjiFurigana("お届け", "おとどけ"),
        )
        assertEquals(
            listOf(RubySegment("カタカナ", null), RubySegment("漢字", "かんじ")),
            alignKanjiFurigana("カタカナ漢字", "かたかなかんじ"),
        )
        assertEquals(
            listOf(RubySegment("人々", "ひとびと")),
            alignKanjiFurigana("人々", "ひとびと"),
        )
        assertEquals(
            listOf(RubySegment("願", "ねが"), RubySegment("い", null)),
            alignKanjiFurigana("願い", "ネガイ"),
        )
        assertEquals(
            listOf(RubySegment("ありがとう", null)),
            alignKanjiFurigana("ありがとう", "ありがとう"),
        )
        assertEquals(
            listOf(RubySegment("食あ", null)),
            alignKanjiFurigana("食あ", "あ"),
        )
    }
}
