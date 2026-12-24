package com.kaori.shared.core.network

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.DiscTitle
import com.kaori.shared.core.model.Track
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

    @Test
    fun getSongParsesKoiDamonoArtistsAndSplitsIdolsFromPerformers() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "song":{
                      "id":"t-koi","title":"恋だもん",
                      "artist":"天海春香 • 高槻やよい",
                      "displayArtist":"天海春香 • 高槻やよい",
                      "artistId":"ar-unit","album":"THE IDOLM@STER MILLION LIVE!",
                      "albumId":"al-million","duration":245,"track":1,"discNumber":1,
                      "artists":[
                        {"id":"ar-haruka","name":"天海春香"},
                        {"id":"ar-yayoi","name":"高槻やよい"},
                        {"id":"ar-iguchi","name":"井口裕香"},
                        {"id":"ar-nakamura","name":"中村繪里子"}
                      ],
                      "albumArtists":[{"id":"ar-unit","name":"天海春香 • 高槻やよい"}],
                      "contributors":[
                        {"role":"performer","artist":{"id":"ar-iguchi","name":"井口裕香"}},
                        {"role":"performer","artist":{"id":"ar-nakamura","name":"中村繪里子"}}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val track = server.client.getSong("t-koi")

        val request = server.requests.single()
        assertEquals("/rest/getSong", request.url.encodedPath)
        assertEquals("t-koi", request.url.parameters["id"])

        assertEquals("天海春香 • 高槻やよい", track.outerArtist)
        assertEquals("天海春香 • 高槻やよい", track.displayArtist)
        assertEquals(
            listOf("ar-haruka", "ar-yayoi", "ar-iguchi", "ar-nakamura"),
            track.artists.map { it.id },
        )
        assertEquals(listOf("天海春香 • 高槻やよい"), track.albumArtists.map { it.name })
        assertEquals(2, track.contributors.size)
        assertEquals("ar-iguchi", track.contributors[0].artistId)

        val credits = track.creditGroups()
        assertEquals(listOf("天海春香", "高槻やよい"), credits.idols.map { it.name })
        assertEquals(listOf("ar-haruka", "ar-yayoi"), credits.idols.map { it.id })
        assertEquals(listOf("井口裕香", "中村繪里子"), credits.performers.map { it.name })
        assertEquals(listOf("ar-iguchi", "ar-nakamura"), credits.performers.map { it.artistId })
        assertTrue(credits.composers.isEmpty())
        assertTrue(credits.lyricists.isEmpty())
        assertTrue(credits.arrangers.isEmpty())
        assertTrue(credits.others.isEmpty())
    }

    @Test
    fun getSongParsesRatATatContributorRoles() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "song":{
                      "id":"t-rat","title":"Rat A Tat!!!",
                      "artist":"島村卯月","displayArtist":"島村卯月",
                      "album":"STARLIGHT MASTER","duration":260,
                      "displayComposer":"佐藤貴文",
                      "artists":[
                        {"id":"ar-uzuki","name":"島村卯月"},
                        {"id":"ar-ohashi","name":"大橋彩香"}
                      ],
                      "contributors":[
                        {"role":"performer","artist":{"id":"ar-ohashi","name":"大橋彩香"}},
                        {"role":"composer","artist":{"id":"ar-composer","name":"佐藤貴文"}},
                        {"role":"lyricist","artist":{"id":"ar-lyric","name":"モモキエイジ"}},
                        {"role":"arranger","artist":{"id":"ar-arranger","name":"半田翼"}},
                        {"role":"producer","artist":{"id":"ar-producer","name":"制作P"}}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val track = server.client.getSong("t-rat")
        assertEquals("佐藤貴文", track.displayComposer)

        val credits = track.creditGroups()
        assertEquals(listOf("島村卯月"), credits.idols.map { it.name })
        assertEquals(listOf("大橋彩香"), credits.performers.map { it.name })
        assertEquals(listOf("佐藤貴文"), credits.composers.map { it.name })
        assertEquals(listOf("モモキエイジ"), credits.lyricists.map { it.name })
        assertEquals(listOf("半田翼"), credits.arrangers.map { it.name })
        assertEquals(listOf("制作P"), credits.others.map { it.name })
        assertEquals("ar-composer", credits.composers.single().artistId)
    }

    @Test
    fun albumParsesDiscTitlesWithIndependentCoverArtAndFallbackSections() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "album":{
                      "id":"al-md","name":"Vocal Collection","displayArtist":"Unit",
                      "artist":"Unit","coverArt":"cover-album","songCount":3,"duration":600,
                      "artists":[{"id":"ar-unit","name":"Unit"}],
                      "discTitles":[
                        {"disc":1,"title":"","coverArt":"dc-al-md:1"},
                        {"disc":2,"title":"Instrumental","coverArt":"dc-al-md:2"}
                      ],
                      "song":[
                        {"id":"t-1","title":"One","artist":"Unit","album":"Vocal Collection","discNumber":1,"track":1,"duration":200},
                        {"id":"t-2","title":"Two","artist":"Unit","album":"Vocal Collection","discNumber":1,"track":2,"duration":180},
                        {"id":"t-3","title":"Three","artist":"Unit","album":"Vocal Collection","discNumber":2,"track":1,"duration":220}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val album = server.client.getAlbum("al-md")

        assertEquals("Unit", album.displayArtist)
        assertEquals(listOf("ar-unit"), album.artists.map { it.id })
        assertEquals(2, album.discTitles.size)
        assertEquals(1, album.discTitles[0].disc)
        assertEquals("", album.discTitles[0].title)
        assertEquals("dc-al-md:1", album.discTitles[0].coverArtId)
        assertEquals(server.client.coverArtUrl("dc-al-md:1", 400), album.discTitles[0].artworkUrl)
        assertEquals(server.client.coverArtUrl("dc-al-md:2", 400), album.discTitles[1].artworkUrl)
        assertTrue(album.discTitles[0].artworkUrl != album.discTitles[1].artworkUrl)
        assertTrue(assertNotNull(album.discTitles[0].artworkUrl).contains("/rest/getCoverArt"))

        assertTrue(album.isMultiDisc)
        val sections = album.discSections()
        assertEquals(listOf(1, 2), sections.map { it.discNumber })
        assertEquals("Disc 1", sections[0].title)
        assertEquals("Instrumental", sections[1].title)
        assertEquals(album.discTitles[0].artworkUrl, sections[0].artworkUrl)
        assertEquals(album.discTitles[1].artworkUrl, sections[1].artworkUrl)
        assertEquals(listOf("t-1", "t-2"), sections[0].tracks.map { it.id })
        assertEquals(listOf("t-3"), sections[1].tracks.map { it.id })
    }

    @Test
    fun trackReplayGainParsesFullAndLegacyTrackOnlyShapes() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "album":{
                      "id":"al-rg","name":"Loud Album","songCount":4,"duration":800,
                      "song":[
                        {"id":"t-full","title":"Full","artist":"A","duration":200,
                         "replayGain":{"trackGain":-7.25,"albumGain":-8.5,"trackPeak":1.061983,"albumPeak":0.987654}},
                        {"id":"t-legacy","title":"Legacy","artist":"A","duration":200,
                         "replayGain":{"trackGain":-5.5,"trackPeak":0.95}},
                        {"id":"t-fallback","title":"Fallback","artist":"A","duration":200,
                         "replayGain":{"baseGain":-18.0,"fallbackGain":-6.25}},
                        {"id":"t-none","title":"None","artist":"A","duration":200}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val album = server.client.getAlbum("al-rg")
        val full = assertNotNull(album.tracks[0].replayGain)
        assertEquals(-7.25, full.trackGain)
        assertEquals(-8.5, full.albumGain)
        assertEquals(1.061983, full.trackPeak)
        assertEquals(0.987654, full.albumPeak)
        assertNull(full.baseGain)
        assertNull(full.fallbackGain)

        val legacy = assertNotNull(album.tracks[1].replayGain)
        assertEquals(-5.5, legacy.trackGain)
        assertEquals(0.95, legacy.trackPeak)
        assertNull(legacy.albumGain)
        assertNull(legacy.albumPeak)
        assertNull(legacy.baseGain)
        assertNull(legacy.fallbackGain)

        val fallback = assertNotNull(album.tracks[2].replayGain)
        assertNull(fallback.trackGain)
        assertNull(fallback.albumGain)
        assertEquals(-18.0, fallback.baseGain)
        assertEquals(-6.25, fallback.fallbackGain)

        assertNull(album.tracks[3].replayGain)
    }

    @Test
    fun playlistParsesChangedCreatedAndReadonly() = runTest {
        val server = RecordedClient { request ->
            val payload = when (request.url.encodedPath) {
                "/rest/getPlaylists" -> """
                    "playlists":{"playlist":[
                      {"id":"pl-ro","name":"Imported","owner":"demo","public":false,"songCount":3,"duration":600,
                       "changed":"2026-04-05T12:34:56Z","created":"2025-01-02T03:04:05Z","readonly":true}
                    ]}
                """
                "/rest/getPlaylist" -> """
                    "playlist":{"id":"pl-ro","name":"Imported","owner":"demo","songCount":1,"duration":200,
                      "changed":"2026-04-05T12:34:56Z","created":"2025-01-02T03:04:05Z","readonly":true,
                      "entry":[{"id":"t-1","title":"Blue Hour","artist":"Lumen Ensemble","album":"After Rain","duration":200}]}
                """
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
            HttpStatusCode.OK to envelope(payload = payload.trimIndent())
        }

        val listed = server.client.getPlaylists().single()
        assertEquals("2026-04-05T12:34:56Z", listed.changed)
        assertEquals("2025-01-02T03:04:05Z", listed.created)
        assertTrue(listed.readonly)

        val playlist = server.client.getPlaylist("pl-ro")
        assertEquals("2026-04-05T12:34:56Z", playlist.changed)
        assertEquals("2025-01-02T03:04:05Z", playlist.created)
        assertTrue(playlist.readonly)
        assertEquals("t-1", playlist.tracks.single().id)
    }

    @Test
    fun playlistSyncEndpointsSendExpectedParameters() = runTest {
        val server = RecordedClient { request ->
            when (request.url.encodedPath) {
                "/rest/createPlaylist" -> HttpStatusCode.OK to envelope(
                    payload = """
                        "playlist":{"id":"pl-new","name":"Road Trip","songCount":2,"duration":400,
                          "entry":[{"id":"t-1","title":"One","artist":"A","duration":200},
                                   {"id":"t-2","title":"Two","artist":"A","duration":200}]}
                    """.trimIndent(),
                )
                "/rest/updatePlaylist", "/rest/deletePlaylist" -> HttpStatusCode.OK to envelope()
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        }

        val created = server.client.createPlaylist("Road Trip", songIds = listOf("t-1", "t-2"))
        assertEquals("pl-new", created?.id)
        assertEquals(listOf("t-1", "t-2"), created?.tracks?.map { it.id })

        server.client.updatePlaylist(
            playlistId = "pl-1",
            name = "Renamed",
            comment = "Fresh order",
            isPublic = true,
            songIdsToAdd = listOf("t-3", "t-4"),
            songIndexesToRemove = listOf(0, 2),
        )
        server.client.updatePlaylist("pl-2")
        server.client.deletePlaylist("pl-3")

        assertEquals(4, server.requests.size)
        val create = server.requests[0]
        assertEquals("/rest/createPlaylist", create.url.encodedPath)
        assertEquals("Road Trip", create.url.parameters["name"])
        assertEquals(listOf("t-1", "t-2"), create.url.parameters.getAll("songId"))

        val update = server.requests[1]
        assertEquals("/rest/updatePlaylist", update.url.encodedPath)
        assertEquals("pl-1", update.url.parameters["playlistId"])
        assertEquals("Renamed", update.url.parameters["name"])
        assertEquals("Fresh order", update.url.parameters["comment"])
        assertEquals("true", update.url.parameters["public"])
        assertEquals(listOf("t-3", "t-4"), update.url.parameters.getAll("songIdToAdd"))
        assertEquals(listOf("0", "2"), update.url.parameters.getAll("songIndexToRemove"))

        val minimalUpdate = server.requests[2]
        assertEquals("/rest/updatePlaylist", minimalUpdate.url.encodedPath)
        assertEquals("pl-2", minimalUpdate.url.parameters["playlistId"])
        assertNull(minimalUpdate.url.parameters["name"])
        assertNull(minimalUpdate.url.parameters["comment"])
        assertNull(minimalUpdate.url.parameters["public"])
        assertNull(minimalUpdate.url.parameters["songIdToAdd"])
        assertNull(minimalUpdate.url.parameters["songIndexToRemove"])

        val delete = server.requests[3]
        assertEquals("/rest/deletePlaylist", delete.url.encodedPath)
        assertEquals("pl-3", delete.url.parameters["id"])
    }

    @Test
    fun getTopSongsSendsArtistAndCountAndMapsTracks() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "topSongs":{"song":[
                      {"id":"t-top-1","title":"Star","artist":"天海春香","album":"Best","duration":210},
                      {"id":"t-top-2","title":"Moon","artist":"天海春香","album":"Best","duration":230}
                    ]}
                """.trimIndent(),
            )
        }

        val top = server.client.getTopSongs("天海春香", count = 5)
        assertEquals(2, top.size)
        assertEquals("t-top-1", top[0].id)
        assertEquals("Star", top[0].title)
        assertEquals("天海春香", top[0].artist)
        assertEquals("t-top-2", top[1].id)

        server.client.getTopSongs("天海春香")

        val first = server.requests[0]
        assertEquals("/rest/getTopSongs", first.url.encodedPath)
        assertEquals("天海春香", first.url.parameters["artist"])
        assertEquals("5", first.url.parameters["count"])
        assertEquals("20", server.requests[1].url.parameters["count"])
    }

    @Test
    fun playlistSyncAndSongEndpointsDoNotRetryCredentialErrorsOrExposeAuthUrls() = runTest {
        val server = RecordedClient(auth = SubsonicAuth.ApiKey("nds_secret_key")) { _ ->
            HttpStatusCode.OK to envelope(
                status = "failed",
                error = """{"code":44,"message":"expired"}""",
            )
        }

        val calls: List<suspend () -> Unit> = listOf(
            { server.client.createPlaylist("Mix") },
            { server.client.updatePlaylist("pl-1", name = "Mix") },
            { server.client.deletePlaylist("pl-1") },
            { server.client.getSong("t-1") },
            { server.client.getTopSongs("Artist") },
        )
        calls.forEach { call ->
            val before = server.requests.size
            val error = assertFailsWith<SubsonicApiException> { call() }
            assertEquals(44, error.code)
            assertTrue(error.isCredentialError)
            assertFalse(error.isAutoRetryAllowed)
            assertEquals("API Key 无效或已过期（44）", error.message)
            assertFalse(error.message.orEmpty().contains("nds_secret_key"))
            assertFalse(error.message.orEmpty().contains("http", ignoreCase = true))
            assertEquals(before + 1, server.requests.size)
        }
        assertEquals(5, server.requests.size)
    }

    @Test
    fun trackOuterArtistPrefersDisplayArtistAndFallsBackToArtist() {
        val withDisplay = Track(id = "t-1", title = "Koi", artist = "Standard", displayArtist = "Display")
        assertEquals("Display", withDisplay.outerArtist)

        val blankDisplay = Track(id = "t-2", title = "Koi", artist = "Standard", displayArtist = "  ")
        assertEquals("Standard", blankDisplay.outerArtist)

        val noDisplay = Track(id = "t-3", title = "Koi", artist = "Standard")
        assertEquals("Standard", noDisplay.outerArtist)
    }

    @Test
    fun trackCreditGroupsFiltersPerformersCaseInsensitivelyAndFallsBackToOuterArtistSplit() {
        val track = Track(
            id = "t-1",
            title = "Koi",
            artist = "天海春香 · 高槻やよい",
            displayArtist = "天海春香 • 高槻やよい",
            artists = listOf(
                ArtistRef(id = "a-haruka", name = "天海春香"),
                ArtistRef(id = "a-yayoi", name = "高槻やよい"),
                ArtistRef(id = "a-iguchi", name = "井口裕香"),
            ),
            contributors = listOf(
                Contributor(role = "Performer", name = " 井口裕香 ", artistId = "a-iguchi"),
                Contributor(role = "composer", name = "佐藤貴文", artistId = "c-1"),
                Contributor(role = "lyricist", name = "モモキエイジ", artistId = "l-1"),
                Contributor(role = "arranger", name = "半田翼", artistId = "r-1", subRole = "strings"),
                Contributor(role = "producer", name = "制作P", artistId = "p-1"),
            ),
        )

        val credits = track.creditGroups()
        assertEquals(listOf("天海春香", "高槻やよい"), credits.idols.map { it.name })
        assertEquals(listOf("a-haruka", "a-yayoi"), credits.idols.map { it.id })
        assertEquals(listOf(" 井口裕香 "), credits.performers.map { it.name })
        assertEquals(listOf("佐藤貴文"), credits.composers.map { it.name })
        assertEquals(listOf("モモキエイジ"), credits.lyricists.map { it.name })
        assertEquals("strings", credits.arrangers.single().subRole)
        assertEquals(listOf("制作P"), credits.others.map { it.name })

        val fallback = Track(
            id = "t-2",
            title = "Fallback",
            artist = "天海春香 · 高槻やよい",
            displayArtist = " ",
        )
        assertEquals(
            listOf("天海春香", "高槻やよい"),
            fallback.creditGroups().idols.map { it.name },
        )

        val derivedDisplay = Track(
            id = "t-3",
            title = "Split Display",
            artist = "A",
            displayArtist = "A • B · C",
        )
        assertEquals(
            listOf("A", "B", "C"),
            derivedDisplay.creditGroups().idols.map { it.name },
        )
    }

    @Test
    fun albumMultiDiscDetectionAndDiscSectionsUseTitleAndCoverFallbacks() {
        val albumArt = "http://example.test/album-cover"
        val single = Album(
            id = "al-single",
            name = "Single",
            artworkUrl = albumArt,
            tracks = listOf(Track(id = "t-1", title = "One", artist = "A", discNumber = 1)),
        )
        assertFalse(single.isMultiDisc)
        val singleSection = single.discSections().single()
        assertEquals(1, singleSection.discNumber)
        assertEquals("Disc 1", singleSection.title)
        assertEquals(albumArt, singleSection.artworkUrl)

        val distinctDiscs = Album(
            id = "al-two",
            name = "Two Discs",
            tracks = listOf(
                Track(id = "t-1", title = "One", artist = "A", discNumber = 1),
                Track(id = "t-2", title = "Two", artist = "A", discNumber = 2),
            ),
        )
        assertTrue(distinctDiscs.isMultiDisc)

        val highDiscOnly = Album(
            id = "al-high",
            name = "High Disc",
            tracks = listOf(Track(id = "t-1", title = "One", artist = "A", discNumber = 2)),
        )
        assertTrue(highDiscOnly.isMultiDisc)

        val titledDiscs = Album(
            id = "al-titles",
            name = "Titles",
            discTitles = listOf(DiscTitle(disc = 1, title = "Vocal"), DiscTitle(disc = 2, title = "Off Vocal")),
        )
        assertTrue(titledDiscs.isMultiDisc)

        val multi = Album(
            id = "al-multi",
            name = "Multi",
            artworkUrl = albumArt,
            discTitles = listOf(
                DiscTitle(disc = 1, title = "", artworkUrl = "http://example.test/disc-1"),
                DiscTitle(disc = 2, title = "   ", artworkUrl = null),
            ),
            tracks = listOf(
                Track(id = "t-3", title = "Three", artist = "A", discNumber = 2),
                Track(id = "t-1", title = "One", artist = "A", discNumber = 1),
            ),
        )
        val sections = multi.discSections()
        assertEquals(listOf(1, 2), sections.map { it.discNumber })
        assertEquals("Disc 1", sections[0].title)
        assertEquals("http://example.test/disc-1", sections[0].artworkUrl)
        assertEquals(listOf("t-1"), sections[0].tracks.map { it.id })
        assertEquals("Disc 2", sections[1].title)
        assertEquals(albumArt, sections[1].artworkUrl)
        assertEquals(listOf("t-3"), sections[1].tracks.map { it.id })
    }

    @Test
    fun getAllAlbumsPaginatesPastFiveHundredUntilShortPage() = runTest {
        val totalAlbums = 1_200
        val server = RecordedClient { request ->
            val offset = request.url.parameters["offset"]?.toIntOrNull() ?: 0
            val size = request.url.parameters["size"]?.toIntOrNull() ?: 500
            val end = minOf(offset + size, totalAlbums)
            val page = (offset until end).joinToString(",") { index ->
                """{"id":"al-${index + 1}","name":"Album ${index + 1}","coverArt":"cover-${index + 1}"}"""
            }
            HttpStatusCode.OK to envelope(payload = """"albumList2":{"album":[$page]}""")
        }

        val albums = server.client.getAllAlbums()

        assertEquals(totalAlbums, albums.size)
        assertEquals("al-1", albums.first().id)
        assertEquals("al-1200", albums.last().id)
        assertEquals(
            listOf("0", "500", "1000"),
            server.requests.map { it.url.parameters["offset"].orEmpty() },
        )
        assertTrue(
            server.requests.all { request ->
                request.url.encodedPath == "/rest/getAlbumList2" &&
                    request.url.parameters["type"] == "alphabeticalByName" &&
                    request.url.parameters["size"] == "500"
            },
        )
        assertTrue(assertNotNull(albums.first().artworkUrl).contains("size=400"))
        assertTrue(assertNotNull(albums.first().highResArtworkUrl).contains("size=1000"))
    }

    @Test
    fun getAllAlbumsStopsAtSafetyPageCapWithTinyPages() = runTest {
        val server = RecordedClient { request ->
            val offset = request.url.parameters["offset"]?.toIntOrNull() ?: 0
            val album = """{"id":"al-$offset","name":"Album $offset"}"""
            HttpStatusCode.OK to envelope(payload = """"albumList2":{"album":[$album]}""")
        }

        val albums = server.client.getAllAlbums(pageSize = 1)

        assertEquals(50, server.requests.size)
        assertEquals(50, albums.size)
        assertEquals(
            (0 until 50).map { it.toString() },
            server.requests.map { it.url.parameters["offset"].orEmpty() },
        )
    }

    @Test
    fun mappersAssignHighResArtworkUrlsAndKeepThumbnailListUrls() = runTest {
        val server = RecordedClient { _ ->
            HttpStatusCode.OK to envelope(
                payload = """
                    "album":{
                      "id":"al-hi","name":"High Res","artist":"Artist","coverArt":"cover-hi","songCount":1,
                      "duration":200,
                      "discTitles":[{"disc":1,"title":"Disc 1","coverArt":"disc-cover"}],
                      "song":[
                        {"id":"t-hi","title":"Track","artist":"Artist","album":"High Res",
                         "albumId":"al-hi","coverArt":"cover-hi","duration":200}
                      ]
                    }
                """.trimIndent(),
            )
        }

        val album = server.client.getAlbum("al-hi")
        val track = album.tracks.single()

        val albumArtwork = assertNotNull(album.artworkUrl)
        val albumArtworkHighRes = assertNotNull(album.highResArtworkUrl)
        assertTrue(albumArtwork.contains("size=400"))
        assertTrue(albumArtworkHighRes.contains("size=1000"))
        assertTrue(albumArtwork != albumArtworkHighRes)

        val trackArtwork = assertNotNull(track.artworkUrl)
        val trackArtworkHighRes = assertNotNull(track.highResArtworkUrl)
        assertTrue(trackArtwork.contains("size=200"))
        assertTrue(trackArtworkHighRes.contains("size=1000"))
        assertTrue(trackArtwork != trackArtworkHighRes)

        val discArtwork = assertNotNull(album.discTitles.single().artworkUrl)
        assertTrue(discArtwork.contains("size=400"))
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
