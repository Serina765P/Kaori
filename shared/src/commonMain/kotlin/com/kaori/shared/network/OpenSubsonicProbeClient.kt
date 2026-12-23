package com.kaori.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val KaoriJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

fun createKaoriHttpClient(): HttpClient = HttpClient {
    install(ContentNegotiation) {
        json(KaoriJson)
    }
}

@Serializable
data class OpenSubsonicExtensionDto(
    val name: String,
    val versions: List<Int> = emptyList(),
)

@Serializable
data class OpenSubsonicPayload(
    val status: String = "unknown",
    val version: String = "",
    val type: String = "",
    val serverVersion: String = "",
    val openSubsonic: Boolean = false,
    @SerialName("openSubsonicExtensions")
    val extensions: List<OpenSubsonicExtensionDto> = emptyList(),
)

@Serializable
data class SubsonicEnvelope(
    @SerialName("subsonic-response")
    val response: OpenSubsonicPayload,
)

/**
 * 按 OpenSubsonic 约定，连接探测先无鉴权调用 getOpenSubsonicExtensions。
 * Phase 0 只提供最小客户端骨架，不发起自动重试，也不会在日志中输出凭据。
 */
class OpenSubsonicProbeClient(
    private val httpClient: HttpClient = createKaoriHttpClient(),
) {
    suspend fun fetchExtensions(baseUrl: String): List<OpenSubsonicExtensionDto> {
        val endpoint = baseUrl.trimEnd('/') + "/rest/getOpenSubsonicExtensions"
        return httpClient.get(endpoint) {
            parameter("f", "json")
        }.body<SubsonicEnvelope>().response.extensions
    }
}
