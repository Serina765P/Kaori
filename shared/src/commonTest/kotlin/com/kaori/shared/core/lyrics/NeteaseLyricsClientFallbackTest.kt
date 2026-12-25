package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.LrclibClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NeteaseLyricsClientFallbackTest {
    @Test
    fun matchesArtistAndTitleWithSyntheticWordTimedYrc() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            paths += path
            assertEquals(NeteaseLyricsClient.REFERER, request.headers["Referer"])
            assertNotNull(request.headers["User-Agent"])
            when (path) {
                "/api/search/get/web" -> {
                    assertEquals("Northwind Choir Paper Lanterns", request.url.parameters["s"])
                    assertEquals("1", request.url.parameters["type"])
                    respond(
                        content = """{"code":200,"result":{"songs":[{"id":7001,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/song/lyric/v1" -> {
                    assertEquals("7001", request.url.parameters["id"])
                    assertEquals("false", request.url.parameters["cp"])
                    assertEquals("0", request.url.parameters["yv"])
                    assertEquals("0", request.url.parameters["ytv"])
                    assertEquals("0", request.url.parameters["yrv"])
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: $path")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val rich = assertNotNull(
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden",
                durationSeconds = 200,
            ),
        )

        assertEquals(listOf("/api/search/get/web", "/api/song/lyric/v1"), paths)
        assertTrue(rich.synced)
        assertTrue(rich.wordSynced)
        assertEquals(listOf("Synthetic line", "Next row"), rich.lines.map { it.text })
        assertEquals(listOf(1_000L, 3_000L), rich.lines.map { it.startMillis })
        assertEquals(listOf(2_600L, 4_200L), rich.lines.map { it.endMillis })
        assertEquals(
            listOf(
                LyricWord(1_000L, 1_400L, "Syn"),
                LyricWord(1_400L, 1_700L, "thetic "),
                LyricWord(1_700L, 2_100L, "line"),
            ),
            rich.lines[0].words,
        )
        assertEquals(listOf("Fake translation one", "Fake translation two"), rich.lines.map { it.translation })
        assertEquals(listOf("syn thetic line", "next row"), rich.lines.map { it.romaji })
    }

    @Test
    fun fallsBackToContributorPerformersAndDeduplicatesNames() = runTest {
        val searchQueries = mutableListOf<String>()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/search/get/web" -> {
                    val query = request.url.parameters["s"].orEmpty()
                    searchQueries += query
                    if (query == "Voice K Paper Lanterns") {
                        respond(
                            content = """{"code":200,"result":{"songs":[{"id":7010,"name":"Paper Lanterns","duration":200000,"artists":[{"id":2,"name":"Voice K"}]}]}}""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/song/lyric/v1" -> {
                    assertEquals("7010", request.url.parameters["id"])
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }
        val track = Track(
            id = "synthetic-track-2",
            title = "Paper Lanterns",
            artist = "Idol Unit",
            album = "Glass Garden",
            durationSeconds = 200,
            contributors = listOf(
                Contributor(role = "performer", name = " Voice K "),
                Contributor(role = "performer", name = "voice  k"),
                Contributor(role = "performer", name = "Voice K"),
                Contributor(role = "performer", name = "Voice L"),
                Contributor(role = "composer", name = "Composer Z"),
            ),
        )
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val rich = assertNotNull(client.fetchLyrics(track))

        assertEquals(listOf("Idol Unit Paper Lanterns", "Voice K Paper Lanterns"), searchQueries)
        assertTrue(rich.wordSynced)
        assertEquals("Synthetic line", rich.lines.first().text)
    }

    @Test
    fun performerFallbackRequestsAreBounded() = runTest {
        val searchQueries = mutableListOf<String>()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/search/get/web" -> {
                    searchQueries += request.url.parameters["s"].orEmpty()
                    respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val result = client.fetchLyrics(
            artist = "Idol Unit",
            title = "Paper Lanterns",
            performers = listOf(
                "Idol Unit",
                "Voice K",
                " voice k ",
                "Voice L",
                "Voice M",
                "Voice N",
            ),
        )

        assertNull(result)
        assertEquals(
            listOf(
                "Idol Unit Paper Lanterns",
                "Voice K Paper Lanterns",
                "Voice L Paper Lanterns",
                "Voice M Paper Lanterns",
            ),
            searchQueries,
        )
    }

    @Test
    fun fallsBackToExactAlbumAndRejectsVersionMismatches() = runTest {
        val requestedAlbumIds = mutableListOf<String>()
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath) {
                "/api/search/get/web" -> {
                    if (request.url.parameters["type"] == "10") {
                        assertEquals("Glass Garden", request.url.parameters["s"])
                        respond(
                            content = """
                                {
                                  "code": 200,
                                  "result": {
                                    "albums": [
                                      {"id": 9000, "name": "Glass Garden Live", "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                      {"id": 9001, "name": "Glass Garden", "artists": [{"id": 1, "name": "Northwind Choir"}]}
                                    ]
                                  }
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/album/9001" -> {
                    requestedAlbumIds += "9001"
                    respond(
                        content = """
                            {
                              "code": 200,
                              "album": {
                                "id": 9001,
                                "name": "Glass Garden",
                                "songs": [
                                  {"id": 7101, "name": "Paper Lanterns (Instrumental)", "duration": 200000, "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                  {"id": 7102, "name": "Paper Lanterns (Live)", "duration": 200000, "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                  {"id": 7103, "name": "Paper Lanterns (Remix)", "duration": 200000, "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                  {"id": 7105, "name": "Paper Lanterns", "duration": 260000, "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                  {"id": 7104, "name": "Paper Lanterns", "duration": 202000, "artists": [{"id": 1, "name": "Northwind Choir"}]}
                                ]
                              }
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/song/lyric/v1" -> {
                    assertEquals("7104", request.url.parameters["id"])
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: $path")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val rich = assertNotNull(
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden",
                durationSeconds = 200,
            ),
        )

        assertEquals(listOf("9001"), requestedAlbumIds)
        assertTrue(rich.wordSynced)
    }

    @Test
    fun rejectsCandidatesWithMismatchedVersionMarkers() {
        val songs = listOf(
            NeteaseSong(
                id = 1L,
                name = "Paper Lanterns (Instrumental)",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = "Northwind Choir")),
            ),
            NeteaseSong(
                id = 2L,
                name = "Paper Lanterns (Live)",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = "Northwind Choir")),
            ),
            NeteaseSong(
                id = 3L,
                name = "Paper Lanterns (Remix)",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = "Northwind Choir")),
            ),
        )

        assertNull(
            pickBestNeteaseSong(
                songs = songs,
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                durationSeconds = 200,
            ),
        )
    }

    @Test
    fun rejectsBareTrailingVersionCandidatesWithoutMisreadingAlive() {
        val artist = "Northwind Choir"
        val songs = listOf(
            NeteaseSong(
                id = 1L,
                name = "Paper Lanterns Instrumental",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = artist)),
            ),
            NeteaseSong(
                id = 2L,
                name = "Paper Lanterns Live",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = artist)),
            ),
            NeteaseSong(
                id = 3L,
                name = "Paper Lanterns Remix",
                duration = 200_000L,
                artists = listOf(NeteaseArtist(name = artist)),
            ),
        )
        assertNull(
            pickBestNeteaseSong(
                songs = songs,
                artist = artist,
                title = "Paper Lanterns",
                durationSeconds = 200,
            ),
        )

        val aliveLive = NeteaseSong(
            id = 4L,
            name = "Alive (Live)",
            duration = 200_000L,
            artists = listOf(NeteaseArtist(name = artist)),
        )
        assertNull(
            pickBestNeteaseSong(
                songs = listOf(aliveLive),
                artist = artist,
                title = "Alive",
                durationSeconds = 200,
            ),
        )
    }

    @Test
    fun keepsDeluxeAndStandardAlbumsDistinctForExactMatching() = runTest {
        val detailPaths = mutableListOf<String>()
        val lyricSongIds = mutableListOf<String>()
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath) {
                "/api/search/get/web" -> {
                    if (request.url.parameters["type"] == "10") {
                        respond(
                            content = """
                                {
                                  "code": 200,
                                  "result": {
                                    "albums": [
                                      {"id": 9301, "name": "Glass Garden", "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                      {"id": 9302, "name": "Glass Garden（Deluxe）", "artists": [{"id": 1, "name": "Northwind Choir"}]}
                                    ]
                                  }
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/album/9301" -> {
                    detailPaths += path
                    respond(
                        content = """{"code":200,"album":{"id":9301,"name":"Glass Garden","songs":[{"id":7301,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/album/9302" -> {
                    detailPaths += path
                    respond(
                        content = """{"code":200,"album":{"id":9302,"name":"Glass Garden（Deluxe）","songs":[{"id":7302,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/song/lyric/v1" -> {
                    lyricSongIds += request.url.parameters["id"].orEmpty()
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: $path")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val deluxe = assertNotNull(
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden (Deluxe)",
                durationSeconds = 200,
            ),
        )
        assertEquals(listOf("/api/v1/album/9302"), detailPaths)
        assertEquals(listOf("7302"), lyricSongIds)
        assertTrue(deluxe.wordSynced)

        detailPaths.clear()
        lyricSongIds.clear()
        val standard = assertNotNull(
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden",
                durationSeconds = 200,
            ),
        )
        assertEquals(listOf("/api/v1/album/9301"), detailPaths)
        assertEquals(listOf("7301"), lyricSongIds)
        assertTrue(standard.wordSynced)
    }

    @Test
    fun picksMatchingArtistAmongSameNameAlbums() = runTest {
        val albumDetailRequests = mutableListOf<String>()
        var lyricSongId: String? = null
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath) {
                "/api/search/get/web" -> {
                    if (request.url.parameters["type"] == "10") {
                        respond(
                            content = """
                                {
                                  "code": 200,
                                  "result": {
                                    "albums": [
                                      {"id": 9101, "name": "Shared Name", "artists": [{"id": 8, "name": "Other Choir"}]},
                                      {"id": 9102, "name": "Shared Name", "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                      {"id": 9103, "name": "Shared Name Live", "artists": [{"id": 1, "name": "Northwind Choir"}]}
                                    ]
                                  }
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/album/9101" -> {
                    albumDetailRequests += "9101"
                    respond(
                        content = """{"code":200,"album":{"id":9101,"name":"Shared Name","songs":[{"id":7201,"name":"Paper Lanterns","duration":200000,"artists":[{"id":8,"name":"Other Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/album/9102" -> {
                    albumDetailRequests += "9102"
                    respond(
                        content = """{"code":200,"album":{"id":9102,"name":"Shared Name","songs":[{"id":7202,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/song/lyric/v1" -> {
                    lyricSongId = request.url.parameters["id"]
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: $path")
            }
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val rich = assertNotNull(
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Shared Name",
                durationSeconds = 200,
            ),
        )

        assertEquals(listOf("9102"), albumDetailRequests)
        assertEquals("7202", lyricSongId)
        assertTrue(rich.wordSynced)
    }

    @Test
    fun fallsBackToTimedLrcWhenYrcIsMissing() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/search/get/web" -> respond(
                    content = """{"code":200,"result":{"songs":[{"id":7301,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/song/lyric/v1" -> respond(syntheticLrcResponse(), HttpStatusCode.OK, jsonHeaders)
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }
        val rich = assertNotNull(
            NeteaseLyricsClient(httpClient = HttpClient(engine)).fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                durationSeconds = 200,
            ),
        )

        assertTrue(rich.synced)
        assertFalse(rich.wordSynced)
        assertEquals(listOf("Synthetic first line", "Synthetic second line"), rich.lines.map { it.text })
        assertEquals(listOf(1_000L, 3_500L), rich.lines.map { it.startMillis })
        assertEquals(listOf("Translated first line", null), rich.lines.map { it.translation })
        assertTrue(rich.lines.all { it.words.isEmpty() })
    }

    @Test
    fun fallsBackToLegacyLyricsWhenV1PayloadHasNoLyrics() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            paths += path
            when (path) {
                "/api/search/get/web" -> respond(
                    content = """{"code":200,"result":{"songs":[{"id":7401,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/song/lyric/v1" -> respond(
                    content = """{"code":200,"lrc":{"lyric":""},"yrc":{"lyric":""}}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                "/api/song/lyric" -> {
                    assertEquals("7401", request.url.parameters["id"])
                    respond(
                        content = """{"code":200,"lrc":{"lyric":"[00:01.000]Legacy fallback line"}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                else -> error("Unexpected path: $path")
            }
        }

        val rich = assertNotNull(
            NeteaseLyricsClient(httpClient = HttpClient(engine)).fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                durationSeconds = 200,
            ),
        )

        assertEquals(listOf("/api/search/get/web", "/api/song/lyric/v1", "/api/song/lyric"), paths)
        assertTrue(rich.synced)
        assertFalse(rich.wordSynced)
        assertEquals("Legacy fallback line", rich.lines.single().text)
    }

    @Test
    fun skipsAlbumDetailWhoseNameNoLongerMatchesExactSearchName() = runTest {
        val detailPaths = mutableListOf<String>()
        var lyricSongId: String? = null
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath) {
                "/api/search/get/web" -> {
                    if (request.url.parameters["type"] == "10") {
                        respond(
                            content = """
                                {
                                  "code": 200,
                                  "result": {
                                    "albums": [
                                      {"id": 9201, "name": "Glass Garden", "artists": [{"id": 1, "name": "Northwind Choir"}]},
                                      {"id": 9202, "name": "Glass Garden", "artists": [{"id": 1, "name": "Northwind Choir"}]}
                                    ]
                                  }
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    } else {
                        respond("""{"code":200,"result":{"songs":[]}}""", HttpStatusCode.OK, jsonHeaders)
                    }
                }
                "/api/v1/album/9201" -> {
                    detailPaths += path
                    respond(
                        content = """{"code":200,"album":{"id":9201,"name":"Different Album","songs":[{"id":7210,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/v1/album/9202" -> {
                    detailPaths += path
                    respond(
                        content = """{"code":200,"album":{"id":9202,"name":"Glass Garden","songs":[{"id":7211,"name":"Paper Lanterns","duration":200000,"artists":[{"id":1,"name":"Northwind Choir"}]}]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
                "/api/song/lyric/v1" -> {
                    lyricSongId = request.url.parameters["id"]
                    respond(syntheticYrcResponse(), HttpStatusCode.OK, jsonHeaders)
                }
                else -> error("Unexpected path: $path")
            }
        }

        val rich = assertNotNull(
            NeteaseLyricsClient(httpClient = HttpClient(engine)).fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden",
                durationSeconds = 200,
            ),
        )

        assertEquals(listOf("/api/v1/album/9201", "/api/v1/album/9202"), detailPaths)
        assertEquals("7211", lyricSongId)
        assertTrue(rich.wordSynced)
    }

    @Test
    fun cancellationStopsFallbackRequests() = runTest {
        val requestPaths = mutableListOf<String>()
        val firstRequestStarted = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            requestPaths += request.url.encodedPath
            firstRequestStarted.complete(Unit)
            awaitCancellation()
        }
        val client = NeteaseLyricsClient(httpClient = HttpClient(engine))

        val job = launch {
            client.fetchLyrics(
                artist = "Northwind Choir",
                title = "Paper Lanterns",
                album = "Glass Garden",
                performers = listOf("Voice K"),
            )
        }
        firstRequestStarted.await()
        job.cancelAndJoin()

        assertEquals(listOf("/api/search/get/web"), requestPaths)
        assertTrue(job.isCancelled)
    }

    @Test
    fun neteaseFailureDoesNotBlockNextLyricsSource() = runTest {
        val neteaseEngine = MockEngine {
            respond("""{"code":500}""", HttpStatusCode.InternalServerError, jsonHeaders)
        }
        val lrclibEngine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/get" -> respond(
                    content = """{"id":1,"trackName":"Paper Lanterns","artistName":"Northwind Choir","albumName":"Glass Garden","duration":200,"syncedLyrics":"[00:01.000]Fallback line"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
                else -> respond("""[]""", HttpStatusCode.OK, jsonHeaders)
            }
        }
        val resolver = MultiSourceLyricsResolver(
            serverLyricsLoader = { null },
            neteaseClient = NeteaseLyricsClient(httpClient = HttpClient(neteaseEngine)),
            lrclibClient = LrclibClient(httpClient = HttpClient(lrclibEngine)),
        )
        val track = Track(
            id = "synthetic-track-9",
            title = "Paper Lanterns",
            artist = "Northwind Choir",
            album = "Glass Garden",
            durationSeconds = 200,
        )

        val rich = assertNotNull(
            resolver.resolve(track, listOf(LyricsSourceKind.Netease, LyricsSourceKind.Lrclib)),
        )

        assertEquals(LyricsSourceKind.Lrclib, rich.source)
        assertEquals("Fallback line", rich.lines.single().text)
    }
}

private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

private fun syntheticYrcResponse(): String = """
    {
      "code": 200,
      "yrc": {
        "lyric": "[1000,1600](1000,400,0)Syn(1400,300,0)thetic (1700,400,0)line\n[3000,1200](3000,500,0)Next (3500,700,0)row"
      },
      "tlyric": { "lyric": "[00:01.100]Fake translation one\n[00:03.200]Fake translation two" },
      "romalrc": { "lyric": "[00:00.900]syn thetic line\n[00:02.900]next row" }
    }
""".trimIndent()

private fun syntheticLrcResponse(): String = """
    {
      "code": 200,
      "lrc": { "lyric": "[00:01.000]Synthetic first line\n[00:03.500]Synthetic second line" },
      "tlyric": { "lyric": "[00:01.200]Translated first line" },
      "yrc": { "lyric": "" }
    }
""".trimIndent()
