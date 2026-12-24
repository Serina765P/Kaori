package com.kaori.shared.core.data

import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.core.security.CredentialCipher
import com.kaori.shared.core.security.PassThroughCredentialCipher
import com.kaori.shared.core.security.createPlatformCredentialCipher
import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import com.kaori.shared.theme.resolvedGlassBottomBarWidthFraction
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

interface KaoriSettingsStorage {
    fun read(): String?
    fun write(value: String)
}

class InMemorySettingsStorage(initial: String? = null) : KaoriSettingsStorage {
    private var value: String? = initial

    override fun read(): String? = value

    override fun write(value: String) {
        this.value = value
    }
}

expect fun createPlatformSettingsStorage(): KaoriSettingsStorage

expect fun createScrobbleQueueStorage(): KaoriSettingsStorage

@Serializable
data class PersistedAppearance(
    val themeMode: String = ThemeMode.System.name,
    val paletteId: String = KaoriPaletteId.Periwinkle.name,
    val dynamicColorEnabled: Boolean = false,
    val amoledPureBlack: Boolean = false,
    val glassBottomBarEnabled: Boolean = true,
    val glassPanelsEnabled: Boolean = true,
    val glassBottomBarWidthFraction: Float = 0.8f,
) {
    fun toAppearance(): AppearanceSettings = AppearanceSettings(
        themeMode = runCatching { ThemeMode.valueOf(themeMode) }.getOrDefault(ThemeMode.System),
        paletteId = runCatching { KaoriPaletteId.valueOf(paletteId) }.getOrDefault(KaoriPaletteId.Periwinkle),
        dynamicColorEnabled = dynamicColorEnabled,
        amoledPureBlack = amoledPureBlack,
        glassBottomBarEnabled = glassBottomBarEnabled,
        glassPanelsEnabled = glassPanelsEnabled,
        glassBottomBarWidthFraction = resolvedGlassBottomBarWidthFraction(glassBottomBarWidthFraction),
    )
}

fun AppearanceSettings.toPersisted(): PersistedAppearance = PersistedAppearance(
    themeMode = themeMode.name,
    paletteId = paletteId.name,
    dynamicColorEnabled = dynamicColorEnabled,
    amoledPureBlack = amoledPureBlack,
    glassBottomBarEnabled = glassBottomBarEnabled,
    glassPanelsEnabled = glassPanelsEnabled,
    glassBottomBarWidthFraction = resolvedGlassBottomBarWidthFraction(glassBottomBarWidthFraction),
)

@Serializable
data class PersistedSettings(
    val appearance: PersistedAppearance = PersistedAppearance(),
    val servers: List<ServerConfig> = emptyList(),
    val activeServerId: String? = null,
    val libraryGridView: Boolean = false,
    val replayGainMode: String = ReplayGainMode.Smart.name,
    val replayGainPreAmpDb: Double = 0.0,
    val replayGainFallbackPreAmpDb: Double = 0.0,
    val replayGainPreventClipping: Boolean = true,
    val audioCacheLimitBytes: Long = 0L,
    val artworkDynamicColorEnabled: Boolean = true,
    val transcodeMaxBitRate: Int = 0,
    val transcodeFormat: String = "",
    val scrobbleEnabled: Boolean = true,
    val showLyricsTranslation: Boolean = true,
    val lyricsFontScale: String = "Standard",
    val lyricsAlignment: String = "Start",
    val lyricsOffsetMillis: Long = 0L,
    val lrclibFallbackEnabled: Boolean = true,
    val japaneseFuriganaEnabled: Boolean = true,
    val repeatJapaneseFurigana: Boolean = true,
    val lyricsPlusEnabled: Boolean = false,
    val preferredLyricsSources: List<String> = listOf("Server", "Netease", "Lrclib"),
    val coverCacheLimitBytes: Long = 256L * 1024 * 1024,
    val autoSyncLibraryOnStart: Boolean = false,
)

class KaoriSettingsRepository(
    private val storage: KaoriSettingsStorage,
    private val credentialCipher: CredentialCipher = PassThroughCredentialCipher,
) {
    val credentialProtectionLabel: String
        get() = credentialCipher.protectionLabel

    fun load(): PersistedSettings {
        val raw = storage.read()?.takeIf { it.isNotBlank() } ?: return PersistedSettings()
        val decoded = runCatching {
            KaoriJson.decodeFromString<PersistedSettings>(raw)
        }.getOrDefault(PersistedSettings())

        var hasPlaintextCredentials = false
        val decryptedServers = decoded.servers.map { server ->
            if (hasPlaintextValue(server.password) || hasPlaintextValue(server.apiKey)) {
                hasPlaintextCredentials = true
            }
            server.copy(
                password = credentialCipher.decrypt(server.password),
                apiKey = credentialCipher.decrypt(server.apiKey),
            )
        }
        val decrypted = decoded.copy(servers = decryptedServers)

        if (hasPlaintextCredentials && credentialCipher !== PassThroughCredentialCipher) {
            val migrated = encryptSettings(decrypted)
            val didEncryptAny = migrated.servers.zip(decoded.servers).any { (enc, orig) ->
                (hasPlaintextValue(orig.password) && credentialCipher.isEncrypted(enc.password)) ||
                    (hasPlaintextValue(orig.apiKey) && credentialCipher.isEncrypted(enc.apiKey))
            }
            if (didEncryptAny) {
                runCatching { storage.write(KaoriJson.encodeToString(migrated)) }
            }
        }
        return decrypted
    }

    fun save(settings: PersistedSettings): Boolean {
        val encoded = KaoriJson.encodeToString(encryptSettings(settings))
        return runCatching { storage.write(encoded) }.isSuccess
    }

    private fun encryptSettings(settings: PersistedSettings): PersistedSettings {
        if (credentialCipher === PassThroughCredentialCipher || settings.servers.isEmpty()) return settings
        return settings.copy(
            servers = settings.servers.map { server ->
                server.copy(
                    password = encryptField(server.password),
                    apiKey = encryptField(server.apiKey),
                )
            },
        )
    }

    private fun encryptField(value: String): String {
        if (value.isEmpty() || credentialCipher.isEncrypted(value)) return value
        return credentialCipher.encrypt(value)
    }

    private fun hasPlaintextValue(stored: String): Boolean =
        stored.isNotEmpty() && !credentialCipher.isEncrypted(stored)
}

fun createPlatformSettingsRepository(): KaoriSettingsRepository = KaoriSettingsRepository(
    storage = createPlatformSettingsStorage(),
    credentialCipher = createPlatformCredentialCipher(),
)
