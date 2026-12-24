package com.kaori.shared.core.security

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CredentialCipherTest {
    @Test
    fun fakeCipherRoundTripPreservesAsciiAndUnicodeCredentials() {
        val cipher = FakeCredentialCipher()
        val samples = listOf(
            "secret-password",
            "nds_1234567890_abcdef",
            "密码含特殊符号!@#$%^&*()✨",
        )
        for (sample in samples) {
            val encrypted = cipher.encrypt(sample)
            assertTrue(cipher.isEncrypted(encrypted))
            assertTrue(encrypted.startsWith(CREDENTIAL_CIPHER_PREFIX))
            assertFalse(encrypted.contains(sample))
            assertEquals(sample, cipher.decrypt(encrypted))
        }
    }

    @Test
    fun emptyStringAndPlaintextValuesStaySafe() {
        val cipher = FakeCredentialCipher()
        assertEquals("", cipher.encrypt(""))
        assertEquals("", cipher.decrypt(""))
        assertEquals("legacy-plaintext-password", cipher.decrypt("legacy-plaintext-password"))
        assertFalse(cipher.isEncrypted("legacy-plaintext-password"))
    }

    @Test
    fun corruptEncryptedPayloadReturnsEmptyWithoutCrashing() {
        val cipher = FakeCredentialCipher()
        assertEquals("", cipher.decrypt("enc:v1:broken"))
        assertEquals("", cipher.decrypt("enc:v1:fake:not-hex!"))
        assertEquals("", cipher.decrypt("enc:v1:fake:abc"))
        assertEquals("", cipher.decrypt("enc:v1:dpapi:AAAA"))
        assertEquals("", cipher.decrypt("enc:v1:aes:AAAA"))
    }

    @Test
    fun repositoryEncryptsOnSaveAndDecryptsOnLoad() {
        val storage = InMemorySettingsStorage()
        val cipher = FakeCredentialCipher()
        val repository = KaoriSettingsRepository(storage, credentialCipher = cipher)
        val passwordServer = ServerConfig(
            id = "srv-1",
            name = "Home",
            baseUrl = "https://music.example.com",
            authMode = AuthMode.Password,
            username = "demo",
            password = "super-secret-password",
        )
        val apiKeyServer = ServerConfig(
            id = "srv-2",
            name = "Key",
            baseUrl = "https://api.example.com",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_super_secret_key",
        )

        assertTrue(repository.save(PersistedSettings(servers = listOf(passwordServer, apiKeyServer))))
        val raw = storage.read().orEmpty()
        assertFalse(raw.contains("super-secret-password"))
        assertFalse(raw.contains("nds_super_secret_key"))
        assertTrue(raw.contains(CREDENTIAL_CIPHER_PREFIX))

        val loaded = repository.load()
        assertEquals(listOf(passwordServer, apiKeyServer), loaded.servers)
        assertFalse(loaded.servers[0].toString().contains("super-secret-password"))
        assertFalse(loaded.servers[1].toString().contains("nds_super_secret_key"))
        assertFalse(loaded.servers[0].toString().contains(CREDENTIAL_CIPHER_PREFIX))
        assertFalse(loaded.servers[1].toString().contains(CREDENTIAL_CIPHER_PREFIX))
    }

    @Test
    fun repositoryMigratesPlaintextCredentialsOnLoad() {
        val plaintextJson = """
            {
              "servers": [
                {
                  "id": "srv-1",
                  "name": "Legacy",
                  "baseUrl": "https://music.example.com",
                  "authMode": "Password",
                  "username": "demo",
                  "password": "legacy-password",
                  "apiKey": ""
                },
                {
                  "id": "srv-2",
                  "name": "Legacy Key",
                  "baseUrl": "https://api.example.com",
                  "authMode": "ApiKey",
                  "username": "",
                  "password": "",
                  "apiKey": "nds_legacy_key"
                }
              ],
              "activeServerId": "srv-1"
            }
        """.trimIndent()
        val storage = InMemorySettingsStorage(plaintextJson)
        val repository = KaoriSettingsRepository(storage, credentialCipher = FakeCredentialCipher())

        val loaded = repository.load()
        assertEquals("legacy-password", loaded.servers[0].password)
        assertEquals("nds_legacy_key", loaded.servers[1].apiKey)

        val migratedRaw = storage.read().orEmpty()
        assertFalse(migratedRaw.contains("legacy-password"))
        assertFalse(migratedRaw.contains("nds_legacy_key"))
        assertTrue(migratedRaw.contains(CREDENTIAL_CIPHER_PREFIX))

        val reloaded = repository.load()
        assertEquals("legacy-password", reloaded.servers[0].password)
        assertEquals("nds_legacy_key", reloaded.servers[1].apiKey)
    }

    @Test
    fun repositoryWithPassThroughDoesNotRewritePlaintext() {
        val plaintextJson = """
            {"servers":[{"id":"srv-1","name":"Legacy","baseUrl":"https://music.example.com","authMode":"Password","username":"demo","password":"plain-password","apiKey":""}]}
        """.trimIndent()
        val storage = InMemorySettingsStorage(plaintextJson)
        val loaded = KaoriSettingsRepository(storage).load()

        assertEquals("plain-password", loaded.servers.single().password)
        assertEquals(plaintextJson, storage.read())
    }

    @Test
    fun repositoryHandlesCorruptEncryptedFieldWithoutOverwritingStorage() {
        val corruptJson = """
            {"servers":[{"id":"srv-1","name":"Broken","baseUrl":"https://music.example.com","authMode":"Password","username":"demo","password":"enc:v1:broken","apiKey":"enc:v1:fake:invalid"}]}
        """.trimIndent()
        val storage = InMemorySettingsStorage(corruptJson)
        val loaded = KaoriSettingsRepository(storage, credentialCipher = FakeCredentialCipher()).load()

        assertEquals("", loaded.servers.single().password)
        assertEquals("", loaded.servers.single().apiKey)
        assertEquals(corruptJson, storage.read())
    }
}
