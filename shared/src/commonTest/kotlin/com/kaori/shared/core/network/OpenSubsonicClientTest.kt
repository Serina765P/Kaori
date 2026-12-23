package com.kaori.shared.core.network

import com.kaori.shared.core.model.formatSampleRate
import com.kaori.shared.core.model.qualityBadges
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenSubsonicClientTest {
    @Test
    fun passwordAuthInjectsProtocolDefaultsAndTokenParameters() = runTest {
        val server = RecordedClient(auth = SubsonicAuth.Password("demo", "sesame"), salt = "c19b2d") { _ ->
            HttpStatusCode.OK to envelope()
        }

        val info = server.client.ping()

        assertEquals("1.16.1", info.version)
        assertEquals("navidrome", info.type)
        assertEquals("0.55.0", info.serverVersion)
        assertTrue(info.openSubsonic)

        val request = server.requests.single()
        assertEquals("/rest/ping", request.url.encodedPath)
        assertEquals("1.16.1", request.url.parameters["v"])
        assertEquals("Kaori", request.url.parameters["c"])
        assertEquals("json", request.url.parameters["f"])
        assertEquals("demo", request.url.parameters["u"])
        assertEquals("c19b2d", request.url.parameters["s"])
        assertEquals("26719a1196d2a940705a59634eb18eab", request.url.parameters["t"])
        assertNull(request.url.parameters["p"])
    }

    @Test
    fun apiKeyAuthSendsOnlyApiKeyAndCoverArtUrlIsFullyAuthenticated() = runTest {
        val server = RecordedClient(auth = SubsonicAuth.ApiKey("nds_test_key")) { _ ->
            HttpStatusCode.OK to envelope()
        }

        server.client.ping()

        val request = server.requests.single()
        assertEquals("nds_test_key", request.url.parameters["apiKey"])
        assertNull(request.url.parameters["u"])
        assertNull(request.url.parameters["s"])
        assertNull(request.url.parameters["t"])
        assertNull(request.url.parameters["p"])

        val coverUrl = assertNotNull(server.client.coverArtUrl("cover-1", 300))
        assertTrue(coverUrl.startsWith("http://localhost:4533/rest/getCoverArt?"))
        assertTrue(coverUrl.contains("id=cover-1"))
        assertTrue(coverUrl.contains("size=300"))
        assertTrue(coverUrl.contains("apiKey=nds_test_key"))
        assertTrue(coverUrl.contains("v=1.16.1"))
        assertTrue(coverUrl.contains("c=Kaori"))
        assertTrue(coverUrl.contains("f=json"))
        assertNull(server.client.coverArtUrl("  "))
    }

    @Test
    fun clientNameIsKaori() {
        assertEquals("Kaori", OpenSubsonicClient.CLIENT_NAME)
    }

    @Test
    fun coverArtUrlReusesStableSessionSaltAcrossCalls() = runTest {
        var generated = 0
        val server = RecordedClient(
            auth = SubsonicAuth.Password("demo", "sesame"),
            saltProvider = { "session-salt-${generated++}" },
        ) { _ ->
            HttpStatusCode.OK to envelope()
        }

        val first = assertNotNull(server.client.coverArtUrl("cover-1", 300))
        val second = assertNotNull(server.client.coverArtUrl("cover-1", 300))

        assertEquals(first, second)
        assertTrue(first.contains("s=session-salt-0"))
        assertEquals(1, generated)
    }

    @Test
    fun albumList2ParsesAlbumsAndPaginationParameters() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "albumList2":{"album":[{
                      "id":"al-1","name":"After Rain","artist":"Lumen Ensemble",
                      "artistId":"ar-1","coverArt":"cover-1","songCount":8,
                      "duration":1954,"year":2024,"genre":"Dream Pop",
                      "starred":"2026-01-01T00:00:00Z","playCount":97
                    }]}
                """.trimIndent(),
            )
        }

        val albums = server.client.getAlbumList2(
            type = AlbumListType.Frequent,
            size = 10,
            offset = 5,
        )

        val request = server.requests.single()
        assertEquals("/rest/getAlbumList2", request.url.encodedPath)
        assertEquals("frequent", request.url.parameters["type"])
        assertEquals("10", request.url.parameters["size"])
        assertEquals("5", request.url.parameters["offset"])

        val album = albums.single()
        assertEquals("al-1", album.id)
        assertEquals("After Rain", album.name)
        assertEquals("Lumen Ensemble", album.artist)
        assertEquals("ar-1", album.artistId)
        assertEquals(8, album.songCount)
        assertEquals(1954, album.durationSeconds)
        assertEquals(2024, album.year)
        assertEquals("Dream Pop", album.genre)
        assertEquals(97L, album.playCount)
        assertTrue(album.starred)
        assertTrue(assertNotNull(album.artworkUrl).contains("/rest/getCoverArt"))
    }

    @Test
    fun getAlbumMapsId3QualityFieldsAndTracks() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "album":{
                      "id":"al-1","name":"After Rain","artist":"Lumen Ensemble",
                      "artistId":"ar-1","coverArt":"cover-1","songCount":2,
                      "duration":430,"year":2026,"genre":"Indie","starred":"2026-02-02T00:00:00Z",
                      "song":[
                        {"id":"t-1","title":"Blue Hour","artist":"Lumen Ensemble","artistId":"ar-1",
                         "album":"After Rain","albumId":"al-1","duration":238,"track":1,"discNumber":1,
                         "year":2026,"genre":"Indie","coverArt":"cover-1","suffix":"flac","contentType":"audio/flac",
                         "bitRate":880,"bitDepth":24,"samplingRate":96000,"channelCount":2,
                         "starred":"2026-03-03T00:00:00Z"},
                        {"id":"t-2","title":"Low Tide","artist":"Lumen Ensemble","album":"After Rain",
                         "duration":192,"track":2,"suffix":"mp3","bitRate":320}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val album = server.client.getAlbum("al-1")

        assertEquals("/rest/getAlbum", server.requests.single().url.encodedPath)
        assertEquals("al-1", server.requests.single().url.parameters["id"])
        assertEquals(2, album.tracks.size)
        assertTrue(album.starred)

        val first = album.tracks[0]
        assertEquals("t-1", first.id)
        assertEquals("Blue Hour", first.title)
        assertEquals("Lumen Ensemble", first.artist)
        assertEquals("After Rain", first.album)
        assertEquals(238, first.durationSeconds)
        assertEquals("flac", first.suffix)
        assertEquals("audio/flac", first.contentType)
        assertEquals(880, first.bitRate)
        assertEquals(24, first.bitDepth)
        assertEquals(96000, first.sampleRate)
        assertEquals(2, first.channels)
        assertEquals(1, first.trackNumber)
        assertEquals(1, first.discNumber)
        assertTrue(first.starred)
        assertTrue(assertNotNull(first.artworkUrl).contains("/rest/getCoverArt"))

        val second = album.tracks[1]
        assertFalse(second.starred)
        assertEquals(320, second.bitRate)
        assertNull(second.bitDepth)

        val badges = qualityBadges(album.tracks)
        assertTrue(badges.any { it.contains("FLAC") })
        assertTrue(badges.any { it.contains("24-bit / 96 kHz") })
        assertTrue(badges.any { it == "立体声" })
        assertEquals("96 kHz", formatSampleRate(96000))
        assertEquals("44.1 kHz", formatSampleRate(44100))
    }

    @Test
    fun artistsGenresPlaylistsPlaylistAndSearchParse() = runTest {
        val server = RecordedClient { request ->
            val payload = when (request.url.encodedPath) {
                "/rest/getArtists" -> """
                    "artists":{"ignoredArticles":"The","index":[{"name":"L","artist":[
                      {"id":"ar-1","name":"Lumen Ensemble","coverArt":"artist-1","albumCount":3,"starred":"2026-01-01"}
                    ]}]}
                """
                "/rest/getArtist" -> """
                    "artist":{"id":"ar-1","name":"Lumen Ensemble","albumCount":1,"album":[
                      {"id":"al-1","name":"After Rain","songCount":8,"duration":1954}
                    ]}
                """
                "/rest/getGenres" -> """
                    "genres":{"genre":[{"value":"Indie","songCount":12,"albumCount":3}]}
                """
                "/rest/getPlaylists" -> """
                    "playlists":{"playlist":[
                      {"id":"pl-1","name":"Night Drive","owner":"demo","public":true,"songCount":5,"duration":900,"coverArt":"pl-1"}
                    ]}
                """
                "/rest/getPlaylist" -> """
                    "playlist":{"id":"pl-1","name":"Night Drive","owner":"demo","songCount":1,"duration":200,
                      "entry":[{"id":"t-1","title":"Blue Hour","artist":"Lumen Ensemble","album":"After Rain","duration":200}]
                    }
                """
                "/rest/search3" -> """
                    "searchResult3":{
                      "artist":[{"id":"ar-1","name":"Lumen Ensemble","albumCount":3}],
                      "album":[{"id":"al-1","name":"After Rain","songCount":8,"duration":1954}],
                      "song":[{"id":"t-1","title":"Blue Hour","artist":"Lumen Ensemble","album":"After Rain","duration":238}]
                    }
                """
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
            HttpStatusCode.OK to envelope(payload = payload.trimIndent())
        }

        val artists = server.client.getArtists()
        assertEquals("ar-1", artists.single().id)
        assertEquals("Lumen Ensemble", artists.single().name)
        assertEquals(3, artists.single().albumCount)
        assertTrue(artists.single().starred)

        val artist = server.client.getArtist("ar-1")
        assertEquals("al-1", artist.albums.single().id)
        assertEquals("After Rain", artist.albums.single().name)

        val genres = server.client.getGenres()
        assertEquals("Indie", genres.single().name)
        assertEquals(12, genres.single().songCount)
        assertEquals(3, genres.single().albumCount)

        val playlists = server.client.getPlaylists()
        assertEquals("Night Drive", playlists.single().name)
        assertTrue(playlists.single().isPublic)
        assertEquals(5, playlists.single().songCount)

        val playlist = server.client.getPlaylist("pl-1")
        assertEquals("t-1", playlist.tracks.single().id)

        val search = server.client.search3("Blue", artistCount = 3, albumCount = 4, songCount = 5)
        assertEquals("ar-1", search.artists.single().id)
        assertEquals("al-1", search.albums.single().id)
        assertEquals("Blue Hour", search.tracks.single().title)

        val searchRequest = server.requests.last()
        assertEquals("Blue", searchRequest.url.parameters["query"])
        assertEquals("3", searchRequest.url.parameters["artistCount"])
        assertEquals("4", searchRequest.url.parameters["albumCount"])
        assertEquals("5", searchRequest.url.parameters["songCount"])
        assertEquals("0", searchRequest.url.parameters["songOffset"])
    }

    @Test
    fun structuredLyricsPreferSyncedMainTrack() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "lyricsList":{"structuredLyrics":[
                      {"displayArtist":"Muse","displayTitle":"Hysteria","lang":"und","synced":false,
                       "line":[{"value":"plain fallback"}]},
                      {"displayArtist":"Muse","displayTitle":"Hysteria","lang":"eng","offset":-100,"synced":true,
                       "line":[{"start":0,"value":"It's bugging me"},{"start":2000,"value":"Grating me"}]}
                    ]}
                """.trimIndent(),
            )
        }

        val lyrics = assertNotNull(server.client.getLyricsBySongId("t-1"))

        assertTrue(lyrics.synced)
        assertTrue(lyrics.structured)
        assertEquals("eng", lyrics.language)
        assertEquals(-100L, lyrics.offsetMillis)
        assertEquals(2, lyrics.lines.size)
        assertEquals(0L, lyrics.lines[0].startMillis)
        assertEquals("It's bugging me", lyrics.lines[0].text)
        assertEquals("It's bugging me\nGrating me", lyrics.plainText)

        val request = server.requests.single()
        assertEquals("/rest/getLyricsBySongId", request.url.encodedPath)
        assertEquals("t-1", request.url.parameters["id"])
    }

    @Test
    fun lyricsFallBackToLegacyEndpointWhenStructuredUnavailable() = runTest {
        val server = RecordedClient { request ->
            when (request.url.encodedPath) {
                "/rest/getLyricsBySongId" -> HttpStatusCode.OK to envelope(
                    status = "failed",
                    error = """{"code":70,"message":"Not found"}""",
                )
                "/rest/getLyrics" -> HttpStatusCode.OK to envelope(
                    payload = """
                        "lyrics":{"artist":"Muse","title":"Hysteria","value":"Line one\nLine two"}
                    """.trimIndent(),
                )
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        }

        val lyrics = assertNotNull(
            server.client.getLyricsBySongId(songId = "t-1", artist = "Muse", title = "Hysteria"),
        )

        assertFalse(lyrics.synced)
        assertFalse(lyrics.structured)
        assertEquals("Line one\nLine two", lyrics.plainText)
        assertEquals(listOf("/rest/getLyricsBySongId", "/rest/getLyrics"), server.requests.map { it.url.encodedPath })
        val legacyRequest = server.requests[1]
        assertEquals("Muse", legacyRequest.url.parameters["artist"])
        assertEquals("Hysteria", legacyRequest.url.parameters["title"])
    }

    @Test
    fun lyricsDoesNotFallbackOnCredentialError() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                status = "failed",
                error = """{"code":40,"message":"Wrong username or password"}""",
            )
        }

        val error = assertFailsWith<SubsonicApiException> {
            server.client.getLyricsBySongId("t-1", artist = "Muse", title = "Hysteria")
        }

        assertEquals(40, error.code)
        assertEquals(1, server.requests.size)
        assertEquals("/rest/getLyricsBySongId", server.requests.single().url.encodedPath)
    }

    @Test
    fun credentialErrorsAreNotRetriedAndExposeFriendlyMessages() = runTest {
        val cases = listOf(
            Triple(40, "用户名或密码错误（40）", null),
            Triple(44, "API Key 无效或已过期（44）", "https://example.org/users/apiKey"),
        )
        cases.forEach { (code, expected, helpUrl) ->
            val helpUrlField = helpUrl?.let { ""","helpUrl":"$it"""" } ?: ""
            val server = RecordedClient { _ ->
                HttpStatusCode.OK to envelope(
                    status = "failed",
                    error = """{"code":$code,"message":"server says no"$helpUrlField}""",
                )
            }

            val error = assertFailsWith<SubsonicApiException> { server.client.ping() }

            assertEquals(code, error.code)
            assertEquals(expected, error.message)
            assertTrue(error.isCredentialError)
            assertFalse(error.isAutoRetryAllowed)
            assertEquals(helpUrl, error.helpUrl)
            assertEquals(1, server.requests.size)
            assertEquals("/rest/ping", server.requests.single().url.encodedPath)
        }
    }

    @Test
    fun nonCredentialApiErrorUsesFriendlyMessageAndSingleAttempt() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                status = "failed",
                error = """{"code":70,"message":"missing"}""",
            )
        }

        val error = assertFailsWith<SubsonicApiException> { server.client.getAlbum("al-404") }

        assertEquals(70, error.code)
        assertEquals("未找到内容（70）", error.message)
        assertFalse(error.isCredentialError)
        assertTrue(error.isAutoRetryAllowed)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun connectionTestProbesExtensionsBeforeAuthPing() = runTest {
        val server = RecordedClient(auth = SubsonicAuth.ApiKey("nds_test_key")) { request ->
            when (request.url.encodedPath) {
                "/rest/getOpenSubsonicExtensions" -> HttpStatusCode.OK to envelope(
                    extensions = """[
                      {"name":"songLyrics","versions":[1]},
                      {"name":"apiKeyAuthentication","versions":[1]}
                    ]""".trimIndent(),
                )
                "/rest/ping" -> HttpStatusCode.OK to envelope()
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        }

        val result = server.client.testConnection()

        val success = result as ConnectionTestResult.Success
        assertEquals("navidrome", success.info.serverType)
        assertEquals("0.55.0", success.info.serverVersion)
        assertEquals("1.16.1", success.info.apiVersion)
        assertTrue(success.info.openSubsonic)
        assertEquals(2, success.info.extensions.size)
        assertTrue(success.info.supportsSongLyrics)
        assertTrue(success.info.supportsApiKeyAuth)

        assertEquals(2, server.requests.size)
        val probe = server.requests[0]
        val ping = server.requests[1]
        assertEquals("/rest/getOpenSubsonicExtensions", probe.url.encodedPath)
        assertEquals("/rest/ping", ping.url.encodedPath)
        assertEquals("1.16.1", probe.url.parameters["v"])
        assertEquals("Kaori", probe.url.parameters["c"])
        assertEquals("json", probe.url.parameters["f"])
        assertNull(probe.url.parameters["apiKey"])
        assertNull(probe.url.parameters["u"])
        assertEquals("nds_test_key", ping.url.parameters["apiKey"])
    }

    @Test
    fun httpAndMalformedJsonFailuresAreClassified() = runTest {
        val httpServer = RecordedClient { _ -> HttpStatusCode.InternalServerError to "oops" }
        val httpError = assertFailsWith<SubsonicHttpException> { httpServer.client.ping() }
        assertEquals(500, httpError.statusCode)
        assertEquals(1, httpServer.requests.size)

        val badJsonServer = RecordedClient { _ -> HttpStatusCode.OK to "{not-valid-json" }
        assertFailsWith<SubsonicProtocolException> { badJsonServer.client.ping() }
        assertEquals(1, badJsonServer.requests.size)
    }

    @Test
    fun starAndUnstarSendIdentifierParameters() = runTest {
        val server = RecordedClient { _ -> HttpStatusCode.OK to envelope() }

        server.client.star(
            songIds = listOf("t-1"),
            albumIds = listOf("al-1"),
            artistIds = listOf("ar-1"),
        )
        server.client.unstar(albumIds = listOf("al-2"))

        assertEquals(2, server.requests.size)
        val star = server.requests[0]
        assertEquals("/rest/star", star.url.encodedPath)
        assertEquals(listOf("t-1"), star.url.parameters.getAll("id"))
        assertEquals(listOf("al-1"), star.url.parameters.getAll("albumId"))
        assertEquals(listOf("ar-1"), star.url.parameters.getAll("artistId"))
        val unstar = server.requests[1]
        assertEquals("/rest/unstar", unstar.url.encodedPath)
        assertEquals(listOf("al-2"), unstar.url.parameters.getAll("albumId"))
    }

    @Test
    fun streamUrlUsesStableSessionSaltAndOptionalParameters() {
        var generated = 0
        val server = StreamRecordedClient(saltProvider = { "stream-salt-${generated++}" }) { _ ->
            StreamReply(status = HttpStatusCode.OK)
        }

        val url = server.client.streamUrl(
            id = "t-1",
            timeOffsetSeconds = 12,
            maxBitRate = 320,
            format = "mp3",
            estimateContentLength = true,
        )
        val minimal = server.client.streamUrl(id = "t-1")

        assertTrue(url.startsWith("http://localhost:4533/rest/stream?"))
        assertTrue(url.contains("id=t-1"))
        assertTrue(url.contains("timeOffset=12"))
        assertTrue(url.contains("maxBitRate=320"))
        assertTrue(url.contains("format=mp3"))
        assertTrue(url.contains("estimateContentLength=true"))
        assertTrue(url.contains("s=stream-salt-0"))
        assertTrue(minimal.contains("s=stream-salt-0"))
        assertFalse(minimal.contains("timeOffset="))
        assertFalse(minimal.contains("maxBitRate="))
        assertFalse(minimal.contains("format="))
        assertFalse(minimal.contains("estimateContentLength="))
        assertEquals(1, generated)
    }

    @Test
    fun probeStreamReadsRangeSupportAndContentLengthFromHead() = runTest {
        val server = StreamRecordedClient { _ ->
            StreamReply(
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("audio/flac"),
                    HttpHeaders.AcceptRanges to listOf("Bytes"),
                    HttpHeaders.ContentLength to listOf("12345"),
                ),
            )
        }

        val info = server.client.probeStream("t-1")

        assertEquals("audio/flac", info.contentType)
        assertTrue(info.acceptRanges)
        assertEquals(12345L, info.contentLength)
        assertTrue(info.url.startsWith("http://localhost:4533/rest/stream?"))
        assertEquals(1, server.requests.size)
        assertEquals(HttpMethod.Head, server.requests.single().method)
    }

    @Test
    fun probeStreamReportsNoRangeSupport() = runTest {
        val server = StreamRecordedClient { _ ->
            StreamReply(
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("audio/mpeg"),
                    HttpHeaders.AcceptRanges to listOf("none"),
                    HttpHeaders.ContentLength to listOf("999"),
                ),
            )
        }

        val info = server.client.probeStream("t-2")

        assertEquals("audio/mpeg", info.contentType)
        assertFalse(info.acceptRanges)
        assertEquals(999L, info.contentLength)
    }

    @Test
    fun probeStreamFallsBackToRangeGetOnHead405Or501() = runTest {
        listOf(HttpStatusCode.MethodNotAllowed, HttpStatusCode.NotImplemented).forEach { headStatus ->
            val server = StreamRecordedClient { request ->
                if (request.method == HttpMethod.Head) {
                    StreamReply(status = headStatus)
                } else {
                    StreamReply(
                        status = HttpStatusCode.PartialContent,
                        headers = headersOf(
                            HttpHeaders.ContentType to listOf("audio/mpeg"),
                            HttpHeaders.AcceptRanges to listOf("none"),
                            HttpHeaders.ContentLength to listOf("1"),
                            HttpHeaders.ContentRange to listOf("bytes 0-0/54321"),
                        ),
                    )
                }
            }

            val info = server.client.probeStream("t-2")

            assertEquals(2, server.requests.size)
            assertEquals(HttpMethod.Head, server.requests[0].method)
            val get = server.requests[1]
            assertEquals(HttpMethod.Get, get.method)
            assertEquals("bytes=0-0", get.headers[HttpHeaders.Range])
            assertEquals("audio/mpeg", info.contentType)
            assertFalse(info.acceptRanges)
            assertEquals(54321L, info.contentLength)
        }
    }

    @Test
    fun probeStreamRejectsHttpAuthAndJsonCredentialErrorsWithoutRetry() = runTest {
        val unauthorized = StreamRecordedClient { _ -> StreamReply(status = HttpStatusCode.Unauthorized) }
        val error = assertFailsWith<SubsonicHttpException> { unauthorized.client.probeStream("t-1") }
        assertEquals(401, error.statusCode)
        assertEquals(1, unauthorized.requests.size)

        val forbidden = StreamRecordedClient { _ -> StreamReply(status = HttpStatusCode.Forbidden) }
        val forbiddenError = assertFailsWith<SubsonicHttpException> { forbidden.client.probeStream("t-1") }
        assertEquals(403, forbiddenError.statusCode)
        assertEquals(1, forbidden.requests.size)

        val jsonError = StreamRecordedClient { request ->
            if (request.method == HttpMethod.Head) {
                StreamReply(status = HttpStatusCode.MethodNotAllowed)
            } else {
                StreamReply(
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType to listOf("application/json")),
                    body = envelope(status = "failed", error = """{"code":40,"message":"denied"}"""),
                )
            }
        }
        val apiError = assertFailsWith<SubsonicApiException> { jsonError.client.probeStream("t-1") }
        assertEquals(40, apiError.code)
        assertTrue(apiError.isCredentialError)
        assertEquals(2, jsonError.requests.size)

        val headJsonError = StreamRecordedClient { _ ->
            StreamReply(
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType to listOf("application/json; charset=utf-8")),
                body = envelope(status = "failed", error = """{"code":44,"message":"expired"}"""),
            )
        }
        val headApiError = assertFailsWith<SubsonicApiException> { headJsonError.client.probeStream("t-1") }
        assertEquals(44, headApiError.code)
        assertTrue(headApiError.isCredentialError)
        assertEquals(1, headJsonError.requests.size)
    }

    @Test
    fun scrobbleAndReportPlaybackSendExpectedParameters() = runTest {
        val server = RecordedClient { _ -> HttpStatusCode.OK to envelope() }

        server.client.scrobble("t-1", submission = false, timeMillis = 1700000000000L)
        server.client.scrobble("t-2")
        server.client.reportPlayback(
            id = "t-3",
            positionMillis = 45000L,
            state = "playing",
        )

        val first = server.requests[0]
        assertEquals("/rest/scrobble", first.url.encodedPath)
        assertEquals("t-1", first.url.parameters["id"])
        assertEquals("false", first.url.parameters["submission"])
        assertEquals("1700000000000", first.url.parameters["time"])

        val second = server.requests[1]
        assertEquals("/rest/scrobble", second.url.encodedPath)
        assertEquals("t-2", second.url.parameters["id"])
        assertEquals("true", second.url.parameters["submission"])
        assertNull(second.url.parameters["time"])

        val report = server.requests[2]
        assertEquals("/rest/reportPlayback", report.url.encodedPath)
        assertEquals("t-3", report.url.parameters["id"])
        assertEquals("45000", report.url.parameters["position"])
        assertEquals("playing", report.url.parameters["state"])
        assertEquals("true", report.url.parameters["ignoreScrobble"])
    }

    @Test
    fun playbackReportExtensionIsDetectedByEitherName() {
        val base = ServerConnectionInfo(
            apiVersion = "1.16.1",
            serverType = "navidrome",
            serverVersion = "0.55.0",
            openSubsonic = true,
            extensions = listOf(OpenSubsonicExtensionDto(name = "playbackReport", versions = listOf(1))),
        )
        assertTrue(base.supportsPlaybackReport)
        assertTrue(
            base.copy(
                extensions = listOf(OpenSubsonicExtensionDto(name = "reportPlayback", versions = listOf(1))),
            ).supportsPlaybackReport,
        )
        assertFalse(base.copy(extensions = emptyList()).supportsPlaybackReport)
    }
}

private class RecordedClient(
    auth: SubsonicAuth = SubsonicAuth.Password("demo", "secret"),
    salt: String = "test-salt",
    saltProvider: (() -> String)? = null,
    private val handler: (HttpRequestData) -> Pair<HttpStatusCode, String>,
) {
    val requests = mutableListOf<HttpRequestData>()

    private val engine = MockEngine { request ->
        requests += request
        val (status, body) = handler(request)
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

    val client = OpenSubsonicClient(
        baseUrl = "http://localhost:4533",
        auth = auth,
        httpClient = HttpClient(engine),
        saltProvider = saltProvider ?: { salt },
    )
}

private data class StreamReply(
    val status: HttpStatusCode,
    val headers: Headers = headersOf(HttpHeaders.ContentType, "application/json"),
    val body: String = "",
)

private class StreamRecordedClient(
    auth: SubsonicAuth = SubsonicAuth.Password("demo", "secret"),
    salt: String = "test-salt",
    saltProvider: (() -> String)? = null,
    private val handler: (HttpRequestData) -> StreamReply,
) {
    val requests = mutableListOf<HttpRequestData>()

    private val engine = MockEngine { request ->
        requests += request
        val reply = handler(request)
        respond(
            content = reply.body,
            status = reply.status,
            headers = reply.headers,
        )
    }

    val client = OpenSubsonicClient(
        baseUrl = "http://localhost:4533",
        auth = auth,
        httpClient = HttpClient(engine),
        saltProvider = saltProvider ?: { salt },
    )
}

private fun envelope(
    status: String = "ok",
    error: String? = null,
    payload: String = "",
    extensions: String? = null,
): String {
    val fields = buildList {
        add("\"status\":\"$status\"")
        add("\"version\":\"1.16.1\"")
        add("\"type\":\"navidrome\"")
        add("\"serverVersion\":\"0.55.0\"")
        add("\"openSubsonic\":true")
        if (error != null) add("\"error\":$error")
        if (extensions != null) add("\"openSubsonicExtensions\":$extensions")
        if (payload.isNotBlank()) add(payload)
    }
    return """{"subsonic-response":{${fields.joinToString(",")}}}"""
}
