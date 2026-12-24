package com.kaori.shared.core.security

import com.kaori.shared.core.data.kaoriDataDir
import com.kaori.shared.core.data.restrictFilePermissionsToOwner
import com.sun.jna.platform.win32.Crypt32Util
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual fun createPlatformCredentialCipher(): CredentialCipher {
    val osName = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
    return if (osName.contains("win")) {
        WindowsDpapiCredentialCipher
    } else {
        DesktopAesGcmCredentialCipher
    }
}

internal object WindowsDpapiCredentialCipher : CredentialCipher {
    private const val DPAPI_PREFIX = "${CREDENTIAL_CIPHER_PREFIX}dpapi:"

    override val protectionLabel: String = "Windows DPAPI"

    override fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        return runCatching {
            val protectedBytes = Crypt32Util.cryptProtectData(plaintext.toByteArray(Charsets.UTF_8))
            DPAPI_PREFIX + Base64.getEncoder().encodeToString(protectedBytes)
        }.getOrElse { plaintext }
    }

    override fun decrypt(stored: String): String {
        if (stored.isBlank() || !isEncrypted(stored)) return stored
        if (!stored.startsWith(DPAPI_PREFIX)) return ""
        return runCatching {
            val encoded = stored.removePrefix(DPAPI_PREFIX)
            val protectedBytes = Base64.getDecoder().decode(encoded)
            if (protectedBytes.isEmpty()) return ""
            val plainBytes = Crypt32Util.cryptUnprotectData(protectedBytes)
            String(plainBytes, Charsets.UTF_8)
        }.getOrDefault("")
    }
}

internal object DesktopAesGcmCredentialCipher : CredentialCipher {
    private const val AES_PREFIX = "${CREDENTIAL_CIPHER_PREFIX}aes:"
    private const val KEY_FILE_NAME = ".key"
    private const val KEY_LENGTH_BYTES = 32
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8

    private val keyLock = Any()
    private val secureRandom = SecureRandom()

    override val protectionLabel: String = "本地密钥加密"

    override fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        return runCatching {
            val key = getOrCreateKey()
            val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            iv.copyInto(combined, destinationOffset = 0)
            ciphertext.copyInto(combined, destinationOffset = iv.size)
            AES_PREFIX + Base64.getEncoder().encodeToString(combined)
        }.getOrElse { plaintext }
    }

    override fun decrypt(stored: String): String {
        if (stored.isBlank() || !isEncrypted(stored)) return stored
        if (!stored.startsWith(AES_PREFIX)) return ""
        return runCatching {
            val key = readExistingKeyOrNull() ?: return ""
            val encoded = stored.removePrefix(AES_PREFIX)
            val combined = Base64.getDecoder().decode(encoded)
            if (combined.size <= GCM_IV_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES) return ""
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun keyFile(): File = File(kaoriDataDir(), KEY_FILE_NAME)

    private fun readExistingKeyOrNull(): SecretKey? = synchronized(keyLock) {
        val file = keyFile()
        if (!file.exists()) return null
        val bytes = file.readBytes()
        if (bytes.size != KEY_LENGTH_BYTES) return null
        restrictFilePermissionsToOwner(file)
        SecretKeySpec(bytes, "AES")
    }

    private fun getOrCreateKey(): SecretKey = synchronized(keyLock) {
        val file = keyFile()
        if (file.exists()) {
            val existingBytes = file.readBytes()
            if (existingBytes.size == KEY_LENGTH_BYTES) {
                restrictFilePermissionsToOwner(file)
                return SecretKeySpec(existingBytes, "AES")
            }
        }
        val parent = file.parentFile ?: error("Key file has no parent directory")
        if (!parent.exists()) parent.mkdirs()
        val keyBytes = ByteArray(KEY_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val tempFile = File(parent, "${file.name}.tmp")
        tempFile.writeBytes(keyBytes)
        restrictFilePermissionsToOwner(tempFile)
        try {
            Files.move(
                tempFile.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            Files.move(
                tempFile.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
        restrictFilePermissionsToOwner(file)
        SecretKeySpec(keyBytes, "AES")
    }
}
