package com.kaori.shared.core.cache

import android.os.StatFs
import com.kaori.shared.core.data.kaoriAndroidApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

actual fun getAvailableStorageBytes(): Long {
    val context = kaoriAndroidApplicationContext() ?: return 0L
    val filesDir = context.filesDir ?: return 0L
    return runCatching {
        StatFs(filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)
}

actual fun createPlatformAudioCacheFileSystem(): AudioCacheFileSystem {
    val context = kaoriAndroidApplicationContext()
    val cacheDir = context?.cacheDir
    if (cacheDir == null) return InMemoryAudioCacheFileSystem()
    return AndroidAudioCacheFileSystem(File(cacheDir, "kaori_audio"))
}

private class AndroidAudioCacheFileSystem(
    private val directory: File,
) : AudioCacheFileSystem {
    override fun directoryPath(): String = directory.absolutePath

    override fun readIndexText(): String? {
        val file = File(directory, AudioCacheManager.INDEX_FILE_NAME)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    override fun writeIndexText(text: String) {
        if (!directory.exists()) directory.mkdirs()
        val target = File(directory, AudioCacheManager.INDEX_FILE_NAME)
        val temp = File(directory, "${AudioCacheManager.INDEX_FILE_NAME}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        atomicMove(temp, target)
    }

    override fun exists(fileName: String): Boolean = resolve(fileName).isFile

    override fun sizeOf(fileName: String): Long {
        val file = resolve(fileName)
        return if (file.isFile) file.length() else 0L
    }

    override fun delete(fileName: String): Boolean = resolve(fileName).delete()

    override fun listFileNames(): List<String> =
        directory.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()

    override fun moveFile(sourcePath: String, targetFileName: String): Boolean {
        val source = File(sourcePath)
        if (!source.isFile) return false
        return runCatching {
            if (!directory.exists()) directory.mkdirs()
            atomicMove(source, resolve(targetFileName))
            true
        }.getOrDefault(false)
    }

    override fun pathOf(fileName: String): String = resolve(fileName).absolutePath

    private fun resolve(fileName: String): File = File(directory, fileName)

    private fun atomicMove(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
