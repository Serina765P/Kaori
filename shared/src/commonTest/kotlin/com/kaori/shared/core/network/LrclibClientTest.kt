package com.kaori.shared.core.network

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

class LrclibClientTest {
    @Test
    fun getParsesLrcTimestampsAndMergesBilingualSameTimestampLines() = runTest {
        var requestedPath = ""
        var artistParam: String? = null
        var trackParam: String? = null
        var albumParam: String? = null
        var durationParam: String? = null
        val engine = MockEngine { request ->
            requestedPath = request.url.encodedPath
            artistParam = request.url.parameters["artist_name"]
            trackParam = request.url.parameters["track_name"]
            albumParam = request.url.parameters["album_name"]
            durationParam = request.url.parameters["duration"]
            respond(
                content = """
                    {
                      "id": 1,
                      "trackName": "Blue Hour",
                      "artistName": "Lumen Ensemble",
                      "albumName": "After Rain",
                      "duration": 238,
                      "syncedLyrics": "[00:12.34]Hello\n[00:12.34]你好\n[01:02.5]World\n[00:05.00][00:20.00]Chorus"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders(),
            )
        }
        val client = LrclibClient(baseUrl = "https://lrclib.net", httpClient = HttpClient(engine))

        val lyrics = assertNotNull(
            client.fetchLyrics(
                artist = "Lumen Ensemble",
                title = "Blue Hour",
                album = "After Rain",
                durationSeconds = 238,
            ),
        )

        assertEquals("/api/get", requestedPath)
        assertEquals("Lumen Ensemble", artistParam)
        assertEquals("Blue Hour", trackParam)
        assertEquals("After Rain", albumParam)
        assertEquals("238", durationParam)
        assertTrue(lyrics.synced)
        assertEquals(listOf(5_000L, 12_340L, 12_340L, 20_000L, 62_500L), lyrics.lines.map { it.startMillis })
        assertEquals(listOf("Chorus", "Hello", "你好", "Chorus", "World"), lyrics.lines.map { it.text })

        val groups = lyrics.displayGroups()
        assertEquals(4, groups.size)
        assertEquals("Chorus", groups[0].primaryText)
        assertEquals("Hello", groups[1].primaryText)
        assertEquals("你好", groups[1].secondaryText)
        assertEquals(12_340L, groups[1].startMillis)
        assertEquals("World", groups[3].primaryText)
        assertEquals(62_500L, groups[3].startMillis)
    }

    @Test
    fun fallbackSearchFiltersBracketAliasesAndPrefersSynced() = runTest {
        val paths = mutableListOf<String>()
        var searchQuery: String? = null
        val engine = MockEngine { request ->
            paths += request.url.encodedPath
            when (request.url.encodedPath) {
                "/api/get" -> respond(
                    content = """{"message":"not found"}""",
                    status = HttpStatusCode.NotFound,
                    headers = jsonHeaders(),
                )
                "/api/search" -> {
                    searchQuery = request.url.parameters["q"]
                    respond(
                        content = """
                            [
                              {
                                "id": 10,
                                "trackName": "Different Song (Remastered)",
                                "artistName": "Lumen Ensemble",
                                "duration": 210,
                                "plainLyrics": "wrong song"
                              },
                              {
                                "id": 11,
                                "trackName": "Blue Hour (Remastered)",
                                "artistName": "Lumen Ensemble",
                                "duration": 211,
                                "plainLyrics": "plain only"
                              },
                              {
                                "id": 12,
                                "trackName": "Blue Hour [Live]",
                                "artistName": "Lumen Ensemble",
                                "duration": 212,
                                "syncedLyrics": "[00:01.00]Line one"
                              }
                            ]
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                }
                else -> error("unexpected path ${request.url.encodedPath}")
            }
        }
        val client = LrclibClient(baseUrl = "https://lrclib.net", httpClient = HttpClient(engine))

        val lyrics = assertNotNull(
            client.fetchLyrics(
                artist = "Lumen Ensemble",
                title = "Blue Hour",
                album = "After Rain",
                durationSeconds = 210,
            ),
        )

        assertEquals(listOf("/api/get", "/api/search"), paths)
        assertEquals("Lumen Ensemble Blue Hour", searchQuery)
        assertTrue(lyrics.synced)
        assertEquals(listOf("Line one"), lyrics.lines.map { it.text })
        assertEquals(1_000L, lyrics.lines.single().startMillis)
    }

    @Test
    fun plainLyricsAreUsedWhenSyncedIsMissing() = runTest {
        val engine = MockEngine { _ ->
            respond(
                content = """
                    {
                      "id": 2,
                      "trackName": "Glass Garden",
                      "artistName": "Nao & The Quiet",
                      "plainLyrics": "\nFirst line\nSecond line\n"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders(),
            )
        }
        val client = LrclibClient(baseUrl = "https://lrclib.net", httpClient = HttpClient(engine))

        val lyrics = assertNotNull(client.fetchLyrics(artist = "Nao & The Quiet", title = "Glass Garden"))

        assertFalse(lyrics.synced)
        assertEquals(listOf("First line", "Second line"), lyrics.lines.map { it.text })
    }

    @Test
    fun emptySearchResultsReturnNull() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/get" -> respond(
                    content = """{"message":"not found"}""",
                    status = HttpStatusCode.NotFound,
                    headers = jsonHeaders(),
                )
                "/api/search" -> respond(
                    content = "[]",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                else -> error("unexpected path ${request.url.encodedPath}")
            }
        }
        val client = LrclibClient(baseUrl = "https://lrclib.net", httpClient = HttpClient(engine))

        assertNull(client.fetchLyrics(artist = "Nobody", title = "Missing Song"))
    }

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")
}
