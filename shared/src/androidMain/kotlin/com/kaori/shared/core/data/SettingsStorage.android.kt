package com.kaori.shared.core.data

import android.content.Context

private var kaoriApplicationContext: Context? = null

fun initKaoriAndroidSettingsStorage(context: Context) {
    kaoriApplicationContext = context.applicationContext
}

actual fun createPlatformSettingsStorage(): KaoriSettingsStorage {
    val context = kaoriApplicationContext ?: return InMemorySettingsStorage()
    return AndroidSettingsStorage(context)
}

private class AndroidSettingsStorage(
    context: Context,
) : KaoriSettingsStorage {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun read(): String? = preferences.getString(KEY_SETTINGS, null)

    override fun write(value: String) {
        preferences.edit().putString(KEY_SETTINGS, value).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "kaori_settings"
        const val KEY_SETTINGS = "kaori_settings_v1"
    }
}
