package com.kaori.shared.core.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission

actual fun createPlatformSettingsStorage(): KaoriSettingsStorage = DesktopSettingsStorage(defaultSettingsFile())

actual fun createScrobbleQueueStorage(): KaoriSettingsStorage = DesktopSettingsStorage(defaultScrobbleQueueFile())

internal fun kaoriDataDir(): File {
    val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() } ?: "."
    return File(home, ".kaori")
}

private fun defaultSettingsFile(): File = File(kaoriDataDir(), "settings.json")

private fun defaultScrobbleQueueFile(): File = File(kaoriDataDir(), "scrobble_queue.json")

internal fun restrictFilePermissionsToOwner(file: File) {
    runCatching {
        Files.setPosixFilePermissions(
            file.toPath(),
            setOf(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
            ),
        )
    }
}

internal class DesktopSettingsStorage(
    private val file: File,
) : KaoriSettingsStorage {
    override fun read(): String? {
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    override fun write(value: String) {
        val parent = file.parentFile ?: error("Settings file has no parent directory")
        if (!parent.exists()) parent.mkdirs()
        val tempFile = File(parent, "${file.name}.tmp")
        tempFile.writeText(value, Charsets.UTF_8)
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
    }
}
