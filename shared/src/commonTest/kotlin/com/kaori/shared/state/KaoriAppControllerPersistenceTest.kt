package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
