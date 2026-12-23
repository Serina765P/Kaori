package com.kaori.shared.core.data

import android.content.Context

private var kaoriApplicationContext: Context? = null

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
