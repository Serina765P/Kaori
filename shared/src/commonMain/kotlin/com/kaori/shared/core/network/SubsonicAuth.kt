package com.kaori.shared.core.network

import kotlin.random.Random

sealed interface SubsonicAuth {
    data class Password(val username: String, val password: String) : SubsonicAuth {
        override fun toString(): String = "Password(username=$username, password=***)"
    }

    data class ApiKey(val apiKey: String) : SubsonicAuth {
        override fun toString(): String = "ApiKey(apiKey=***)"
    }

    companion object {
        private const val SALT_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

        fun passwordToken(password: String, salt: String): String =
            Md5.hash(password + salt)

        fun generateSalt(length: Int = 12): String {
            require(length > 0) { "Salt length must be positive" }
            return buildString(length) {
                repeat(length) {
                    append(SALT_ALPHABET[Random.nextInt(SALT_ALPHABET.length)])
                }
            }
        }

        fun queryParameters(
            auth: SubsonicAuth,
            saltProvider: () -> String = { generateSalt() },
        ): List<Pair<String, String>> = when (auth) {
            is Password -> {
                val salt = saltProvider()
                listOf(
                    "u" to auth.username,
                    "s" to salt,
                    "t" to passwordToken(auth.password, salt),
                )
            }
            is ApiKey -> listOf("apiKey" to auth.apiKey)
        }
    }
}
