package com.kaori.shared.core.security

const val CREDENTIAL_CIPHER_PREFIX: String = "enc:v1:"

interface CredentialCipher {
    val protectionLabel: String

    fun encrypt(plaintext: String): String

    fun decrypt(stored: String): String

    fun isEncrypted(stored: String): Boolean = stored.startsWith(CREDENTIAL_CIPHER_PREFIX)
}

expect fun createPlatformCredentialCipher(): CredentialCipher

object PassThroughCredentialCipher : CredentialCipher {
    override val protectionLabel: String = "明文"

    override fun encrypt(plaintext: String): String = plaintext

    override fun decrypt(stored: String): String = stored

    override fun isEncrypted(stored: String): Boolean = false
}

class FakeCredentialCipher(
    keyTag: String = "kaori-test",
) : CredentialCipher {
    private val payloadPrefix = "${CREDENTIAL_CIPHER_PREFIX}fake:"
    private val keyBytes: ByteArray = keyTag.encodeToByteArray().let { bytes ->
        if (bytes.isEmpty()) byteArrayOf(0x5A) else bytes
    }

    override val protectionLabel: String = "测试加密"

    override fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val source = plaintext.encodeToByteArray()
        val xored = ByteArray(source.size) { index ->
            (source[index].toInt() xor keyBytes[index % keyBytes.size].toInt()).toByte()
        }
        return payloadPrefix + xored.toHexStringLower()
    }

    override fun decrypt(stored: String): String {
        if (stored.isBlank() || !isEncrypted(stored)) return stored
        if (!stored.startsWith(payloadPrefix)) return ""
        val hex = stored.removePrefix(payloadPrefix)
        val decoded = hexToByteArrayOrNull(hex) ?: return ""
        val plain = ByteArray(decoded.size) { index ->
            (decoded[index].toInt() xor keyBytes[index % keyBytes.size].toInt()).toByte()
        }
        return runCatching { plain.decodeToString(throwOnInvalidSequence = true) }.getOrDefault("")
    }

    private fun ByteArray.toHexStringLower(): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val value = this[i].toInt() and 0xFF
            out[i * 2] = hexChars[value ushr 4]
            out[i * 2 + 1] = hexChars[value and 0x0F]
        }
        return out.concatToString()
    }

    private fun hexToByteArrayOrNull(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hexDigitValue(hex[i * 2])
            val lo = hexDigitValue(hex[i * 2 + 1])
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigitValue(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
