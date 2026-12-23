package com.kaori.shared.core.data

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private var kaoriApplicationContext: Context? = null

internal fun kaoriAndroidApplicationContext(): Context? = kaoriApplicationContext

private const val PREFERENCES_NAME = "kaori_settings"
private const val KEY_SETTINGS = "kaori_settings_v1"
private const val SCROBBLE_PREFERENCES_NAME = "kaori_scrobble_queue"
private const val KEY_SCROBBLE_QUEUE = "kaori_scrobble_queue_v1"

fun initKaoriAndroidSettingsStorage(context: Context) {
    kaoriApplicationContext = context.applicationContext
}

actual fun createPlatformSettingsStorage(): KaoriSettingsStorage {
    val context = kaoriApplicationContext ?: return InMemorySettingsStorage()
    return AndroidSettingsStorage(
        context = context,
        preferencesName = PREFERENCES_NAME,
        key = KEY_SETTINGS,
    )
}

actual fun createScrobbleQueueStorage(): KaoriSettingsStorage {
    val context = kaoriApplicationContext ?: return InMemorySettingsStorage()
    return AndroidSettingsStorage(
        context = context,
        preferencesName = SCROBBLE_PREFERENCES_NAME,
        key = KEY_SCROBBLE_QUEUE,
    )
}

private class AndroidSettingsStorage(
    context: Context,
    preferencesName: String,
    private val key: String,
) : KaoriSettingsStorage {
    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun read(): String? = preferences.getString(key, null)

    override fun write(value: String) {
        preferences.edit().putString(key, value).apply()
    }
}

internal class AndroidAtomicFileSettingsStorage(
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
    }
}
