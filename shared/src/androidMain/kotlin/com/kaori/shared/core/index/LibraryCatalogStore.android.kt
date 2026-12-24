package com.kaori.shared.core.index

import com.kaori.shared.core.data.AndroidAtomicFileSettingsStorage
import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.kaoriAndroidApplicationContext
import java.io.File

actual fun createLibraryCatalogStorage(): KaoriSettingsStorage {
    val context = kaoriAndroidApplicationContext() ?: return InMemorySettingsStorage()
    return AndroidAtomicFileSettingsStorage(File(context.filesDir, "library_catalog.json"))
}
