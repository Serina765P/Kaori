package com.kaori.shared.core.model

import com.kaori.shared.core.network.SubsonicAuth
import kotlinx.serialization.Serializable

@Serializable
enum class AuthMode(val label: String) {
    Password("密码"),
    ApiKey("API Key"),
}

@Serializable
data class ServerConfig(
    val id: String = "",
    val name: String = "",
    val baseUrl: String = "",
    val authMode: AuthMode = AuthMode.Password,
    val username: String = "",
    val password: String = "",
    val apiKey: String = "",
) {
    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    val displayName: String
        get() = name.trim().ifBlank { normalizedBaseUrl.ifBlank { "未命名服务器" } }

    fun sanitizedCredentials(): ServerConfig = copy(
        password = password.stripLineBreaks(),
        apiKey = apiKey.stripLineBreaks(),
    )

    fun toAuth(): SubsonicAuth = when (authMode) {
        AuthMode.Password -> SubsonicAuth.Password(username.trim(), password.stripLineBreaks())
        AuthMode.ApiKey -> SubsonicAuth.ApiKey(apiKey.stripLineBreaks())
    }

    fun validationError(): String? {
        val url = normalizedBaseUrl
        if (url.isBlank()) return "请填写服务器地址"
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "服务器地址需以 http:// 或 https:// 开头"
        }
        if (url.any { it.isWhitespace() }) return "服务器地址不能包含空格"
        val sanitized = sanitizedCredentials()
        return when (authMode) {
            AuthMode.Password -> when {
                username.isBlank() -> "请填写用户名"
                sanitized.password.isEmpty() -> "请填写密码"
                else -> null
            }
            AuthMode.ApiKey -> if (sanitized.apiKey.isBlank()) "请填写 API Key" else null
        }
    }

    override fun toString(): String =
        "ServerConfig(id=$id, name=$name, baseUrl=$normalizedBaseUrl, authMode=$authMode, username=$username, credentials=***)"
}

private fun String.stripLineBreaks(): String = filterNot { it == '\r' || it == '\n' }
