package com.kaori.shared.core.network

import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubsonicAuthTest {
    @Test
    fun md5MatchesStandardVectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Md5.hash(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Md5.hash("abc"))
        assertEquals("9e107d9d372bb6826bd81d3542a419d6", Md5.hash("The quick brown fox jumps over the lazy dog"))
    }

    @Test
    fun passwordTokenMatchesSubsonicReferenceExample() {
        assertEquals(
            "26719a1196d2a940705a59634eb18eab",
            SubsonicAuth.passwordToken(password = "sesame", salt = "c19b2d"),
        )
    }

    @Test
    fun generatedSaltIsAlphanumericAndRandom() {
        val first = SubsonicAuth.generateSalt()
        val second = SubsonicAuth.generateSalt()
        assertEquals(12, first.length)
        assertTrue(first.all { it.isLetterOrDigit() })
        assertFalse(first == second)
    }

    @Test
    fun passwordAuthParametersUseTokenInsteadOfPlaintextPassword() {
        val params = SubsonicAuth.queryParameters(
            auth = SubsonicAuth.Password(username = "demo", password = "sesame"),
        ) { "c19b2d" }
        assertEquals(
            listOf(
                "u" to "demo",
                "s" to "c19b2d",
                "t" to "26719a1196d2a940705a59634eb18eab",
            ),
            params,
        )
        assertTrue(params.none { it.first == "p" })
    }

    @Test
    fun apiKeyAuthParametersOnlyContainApiKey() {
        val params = SubsonicAuth.queryParameters(
            auth = SubsonicAuth.ApiKey("nds_test_key"),
        ) { "unused" }
        assertEquals(listOf("apiKey" to "nds_test_key"), params)
    }

    @Test
    fun authAndServerConfigToStringNeverLeakCredentials() {
        val passwordAuth = SubsonicAuth.Password("demo", "hunter2")
        val apiKeyAuth = SubsonicAuth.ApiKey("nds_super_secret")
        assertFalse(passwordAuth.toString().contains("hunter2"))
        assertFalse(apiKeyAuth.toString().contains("nds_super_secret"))

        val passwordConfig = ServerConfig(
            id = "srv-1",
            name = "Home",
            baseUrl = "http://localhost:4533/",
            authMode = AuthMode.Password,
            username = "demo",
            password = "hunter2",
        )
        val apiKeyConfig = passwordConfig.copy(
            authMode = AuthMode.ApiKey,
            apiKey = "nds_super_secret",
        )
        assertFalse(passwordConfig.toString().contains("hunter2"))
        assertFalse(apiKeyConfig.toString().contains("nds_super_secret"))
        assertEquals("http://localhost:4533", passwordConfig.normalizedBaseUrl)
    }

    @Test
    fun serverConfigValidationRejectsIncompleteCredentialsAndBadUrls() {
        assertNull(
            ServerConfig(
                baseUrl = "https://music.example.com/",
                authMode = AuthMode.Password,
                username = "demo",
                password = "secret",
            ).validationError(),
        )
        assertEquals("请填写服务器地址", ServerConfig().validationError())
        assertEquals(
            "服务器地址需以 http:// 或 https:// 开头",
            ServerConfig(baseUrl = "music.example.com", username = "demo", password = "secret").validationError(),
        )
        assertEquals(
            "请填写用户名",
            ServerConfig(baseUrl = "http://localhost:4533", password = "secret").validationError(),
        )
        assertEquals(
            "请填写密码",
            ServerConfig(baseUrl = "http://localhost:4533", username = "demo").validationError(),
        )
        assertEquals(
            "请填写 API Key",
            ServerConfig(baseUrl = "http://localhost:4533", authMode = AuthMode.ApiKey).validationError(),
        )
        assertEquals(
            "请填写密码",
            ServerConfig(
                baseUrl = "http://localhost:4533",
                username = "demo",
                password = "\r\n",
            ).validationError(),
        )
        assertEquals(
            "请填写 API Key",
            ServerConfig(
                baseUrl = "http://localhost:4533",
                authMode = AuthMode.ApiKey,
                apiKey = "\r\n",
            ).validationError(),
        )
    }
}
