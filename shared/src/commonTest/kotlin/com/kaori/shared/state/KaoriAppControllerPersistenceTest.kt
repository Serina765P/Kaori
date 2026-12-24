package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerPersistenceTest {
    @Test
    fun appearanceAndServersAreRestoredFromRepository() {
        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)
        val controller = KaoriAppController(settingsRepository = repository)

        controller.setThemeMode(ThemeMode.Dark)
        controller.selectPalette(KaoriPaletteId.Coral)
        controller.setAmoledPureBlack(true)
        controller.setGlassPanelsEnabled(false)
        assertTrue(
            controller.saveServer(
                ServerConfig(
                    name = "Home",
                    baseUrl = "http://192.168.1.10:4533/",
                    authMode = AuthMode.Password,
                    username = "demo",
                    password = "secret",
                ),
                activate = false,
            ),
        )

        val restored = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(storage),
            clientFactory = emptyClientFactory(),
        )
        val state = restored.state.value
        assertEquals(ThemeMode.Dark, state.appearance.themeMode)
        assertEquals(KaoriPaletteId.Coral, state.appearance.paletteId)
        assertTrue(state.appearance.amoledPureBlack)
        assertFalse(state.appearance.glassPanelsEnabled)
        val server = state.servers.single()
        assertEquals("Home", server.displayName)
        assertEquals("http://192.168.1.10:4533", server.normalizedBaseUrl)
        assertEquals("demo", server.username)
        assertEquals("secret", server.password)
        assertEquals(server.id, state.activeServerId)
    }

    @Test
    fun deletingActiveServerClearsSelectionAndClientState() {
        val storage = InMemorySettingsStorage()
        val repository = KaoriSettingsRepository(storage)
        val controller = KaoriAppController(
            settingsRepository = repository,
            clientFactory = emptyClientFactory(),
        )
        assertTrue(
            controller.saveServer(
                ServerConfig(
                    name = "Home",
                    baseUrl = "http://192.168.1.10:4533",
                    authMode = AuthMode.ApiKey,
                    apiKey = "nds_test",
                ),
                activate = false,
            ),
        )
        val serverId = controller.state.value.servers.single().id
        assertTrue(controller.selectServer(serverId))
        assertEquals(serverId, controller.state.value.activeServerId)

        controller.deleteServer(serverId)

        assertEquals(null, controller.state.value.activeServerId)
        assertTrue(controller.state.value.servers.isEmpty())
        assertTrue(KaoriSettingsRepository(storage).load().servers.isEmpty())
    }

    @Test
    fun saveServerStripsLineBreaksFromSecretsButKeepsOrdinarySpaces() {
        val controller = KaoriAppController()
        assertTrue(
            controller.saveServer(
                ServerConfig(
                    id = "srv-password",
                    name = "Password Server",
                    baseUrl = "http://localhost:4533",
                    authMode = AuthMode.Password,
                    username = "demo",
                    password = " pa ss \r\n",
                ),
                activate = false,
            ),
        )
        assertTrue(
            controller.saveServer(
                ServerConfig(
                    id = "srv-key",
                    name = "API Key Server",
                    baseUrl = "http://localhost:4533",
                    authMode = AuthMode.ApiKey,
                    apiKey = " nds key \r\n",
                ),
                activate = false,
            ),
        )

        val servers = controller.state.value.servers.associateBy { it.id }
        assertEquals(" pa ss ", servers.getValue("srv-password").password)
        assertEquals(" nds key ", servers.getValue("srv-key").apiKey)
        controller.close()
    }

    @Test
    fun bindingRealServerClearsDemoQueue() {
        val controller = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(InMemorySettingsStorage()),
            clientFactory = emptyClientFactory(),
        )
        assertTrue(controller.state.value.queue.isNotEmpty())
        assertNotNull(controller.state.value.currentTrack)
        controller.toggleQueue()
        assertTrue(controller.state.value.queueOpen)

        assertTrue(
            controller.saveServer(
                ServerConfig(
                    name = "Home",
                    baseUrl = "http://192.168.1.10:4533",
                    authMode = AuthMode.Password,
                    username = "demo",
                    password = "secret",
                ),
            ),
        )

        val state = controller.state.value
        assertTrue(state.hasActiveServer)
        assertTrue(state.queue.isEmpty())
        assertEquals(-1, state.currentTrackIndex)
        assertNull(state.currentTrack)
        assertFalse(state.isPlaying)
        assertFalse(state.queueOpen)
        controller.close()
    }

    @Test
    fun bindingServerCachesDetectedCapabilities() = runTest {
        val controller = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(InMemorySettingsStorage()),
            clientFactory = emptyClientFactory(),
        )
        try {
            assertNull(controller.state.value.serverCapabilities)
            assertTrue(
                controller.saveServer(
                    ServerConfig(
                        name = "Home",
                        baseUrl = "http://192.168.1.10:4533",
                        authMode = AuthMode.ApiKey,
                        apiKey = "nds_test",
                    ),
                ),
            )

            val capabilities = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { it.serverCapabilities != null }.serverCapabilities
                }
            }
            assertNotNull(capabilities)
            assertEquals("navidrome", capabilities.serverType)
            assertEquals("0.55.0", capabilities.serverVersion)
        } finally {
            controller.close()
        }
    }

    @Test
    fun homeErrorCredentialFlagDistinguishes40And44From70() = runTest {
        val cases = listOf(40 to true, 44 to true, 70 to false)
        cases.forEach { (code, expected) ->
            val engine = MockEngine {
                respond(
                    content = """{"subsonic-response":{"status":"failed","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true,"error":{"code":$code,"message":"denied"}}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
            val controller = KaoriAppController(
                clientFactory = OpenSubsonicClientFactory(
                    httpClient = HttpClient(engine),
                    saltProvider = { "test-salt" },
                ),
            )
            assertTrue(
                controller.saveServer(
                    ServerConfig(
                        name = "Home",
                        baseUrl = "http://192.168.1.10:4533",
                        authMode = AuthMode.Password,
                        username = "demo",
                        password = "secret",
                    ),
                ),
            )

            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { it.homeError != null && !it.homeLoading }
                }
            }
            assertNotNull(state.homeError, "code=$code")
            assertEquals(expected, state.homeErrorIsCredential, "code=$code")
            controller.close()
        }
    }

    @Test
    fun albumCredentialErrorFlagDistinguishes40And44From70AndClearsOnClose() = runTest {
        val cases = listOf(40 to true, 44 to true, 70 to false)
        cases.forEach { (code, expected) ->
            val controller = errorController(code)
            assertTrue(
                controller.saveServer(
                    ServerConfig(
                        name = "Home",
                        baseUrl = "http://192.168.1.10:4533",
                        authMode = AuthMode.Password,
                        username = "demo",
                        password = "secret",
                    ),
                ),
            )

            controller.openAlbum("al-1")
            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { it.albumDetailError != null && !it.albumDetailLoading }
                }
            }
            assertNotNull(state.albumDetailError, "code=$code")
            assertEquals(expected, state.albumDetailErrorIsCredential, "code=$code")

            controller.closeAlbum()
            assertNull(controller.state.value.albumDetailError)
            assertFalse(controller.state.value.albumDetailErrorIsCredential)
            controller.close()
        }
    }

    @Test
    fun credentialStarErrorsSetAlbumDetailCredentialFlag() = runTest {
        val controller = errorController(40)
        assertTrue(
            controller.saveServer(
                ServerConfig(
                    name = "Home",
                    baseUrl = "http://192.168.1.10:4533",
                    authMode = AuthMode.Password,
                    username = "demo",
                    password = "secret",
                ),
            ),
        )

        controller.toggleAlbumStar(Album(id = "al-1", name = "After Rain"))
        val starState = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                controller.state.first { it.albumDetailError != null && it.albumDetailErrorIsCredential }
            }
        }
        assertTrue(starState.albumDetailErrorIsCredential)

        controller.closeAlbum()
        controller.toggleTrackStar(Track(id = "t-1", title = "Blue Hour", artist = "Lumen Ensemble"))
        val trackState = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                controller.state.first { it.albumDetailError != null && it.albumDetailErrorIsCredential }
            }
        }
        assertTrue(trackState.albumDetailErrorIsCredential)
        controller.close()
    }
}

private fun errorController(code: Int): KaoriAppController {
    val engine = MockEngine {
        respond(
            content = """{"subsonic-response":{"status":"failed","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true,"error":{"code":$code,"message":"denied"}}}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
    return KaoriAppController(
        clientFactory = OpenSubsonicClientFactory(
            httpClient = HttpClient(engine),
            saltProvider = { "test-salt" },
        ),
    )
}

private fun emptyClientFactory(): OpenSubsonicClientFactory {
    val engine = MockEngine {
        respond(
            content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true,"albumList2":{"album":[]}}}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
    return OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    )
}
